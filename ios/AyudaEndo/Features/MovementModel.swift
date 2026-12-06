// `@preconcurrency`: the shared timer state is a Kotlin object kept on the main actor.
@preconcurrency import Shared
import Foundation
import Observation
import UIKit

// "Movimiento" (P6, P8-S1), mirroring Android `MovementUseCases.kt`, `SetTimer.kt` and `MovementViewModel.kt`.
// WEL-2: the modality and the default session come only from the shared gate; a personalized session is shown only
// when the shared client gate accepted it for today's exact status.

/// The day as the movement screen sees it. [checkIn] is today's stored traffic light (the same source Home uses),
/// or `nil` without a check-in today.
struct MovementDay: Equatable, Sendable {
    var date: LocalDate
    var checkIn: TrafficLightValue?
    var aiConsent: Bool
}

@MainActor
extension MovementDay {
    /// Without a check-in today the day counts as RED: the conservative gentle session.
    var status: TrafficLightValue { SharedRules.movementStatus(checkIn) }
    /// WEL-2: always the shared rule, never chosen here.
    var modality: ModalityValue { SharedRules.modality(checkIn) }
    /// "Personalizar" sends today's check-in, so it needs one and the current AI-data consent.
    var canPersonalize: Bool { SharedRules.canPersonalize(checkIn, aiConsent: aiConsent) }
}

/// "Personalizar": asks the edge trainer to pick catalog exercises for today. Only today's check-in values and the
/// current phase are sent (PRIV-2). Order: today's check-in, the consent, then the request. A failed read never
/// throws: without the check-in or the consent nothing is sent; without the profile the phase is simply left out.
@MainActor
struct RequestWorkout {
    let checkIns: any CheckInRepository
    let profiles: any ProfileRepository
    let consents: any ConsentRepository
    let gateway: any AgentGateway
    let clock: any AppClock

    func callAsFunction() async throws -> WorkoutResult {
        let today = clock.today()
        let found: DailyCheckIn? = try? await checkIns.get(date: today)
        guard let record = found else { return .unavailable }
        let consent: ConsentRecord? = try? await consents.get()
        guard SharedRules.isCurrentConsent(consent) else { return .unavailable }
        let storedProfile: UserProfile?? = try? await profiles.get()
        let phase = await currentPhase(today: today, profile: storedProfile ?? nil)
        guard let request = SharedRules.workoutRequest(checkIn: record.checkIn, currentPhase: phase) else {
            return .kept(.keptDefault)
        }
        switch try await gateway.send(request) {
        case let .failure(reason):
            return .kept(SharedRules.notice(for: reason))
        case let .success(payload):
            guard let response = payload.decode() else { return .kept(.keptDefault) }
            return SharedRules.workoutOutcome(response, status: record.trafficLight)
        }
    }

    /// The phase only steers the choice; a forecast that cannot be read is simply not sent.
    private func currentPhase(today: LocalDate, profile: UserProfile?) async -> CyclePhase? {
        guard let profile else { return nil }
        let records: [DailyCheckIn]? = try? await checkIns.range(from: today.adding(days: -(SharedRules.lookbackDays - 1)), to: today)
        guard let records else { return nil }
        return SharedRules.currentPhase(SharedRules.forecast(profile: profile, records: records, today: today))
    }
}

/// Drives the shared `SetTimerState` machine. [sleep] waits one second; `nil` means manual ticks ([tick]), for tests.
/// The ticker only runs while a countdown runs, and restarts from a full second after a pause.
@MainActor
@Observable
final class SetTimerController {
    private(set) var snapshot: TimerSnapshot?

    @ObservationIgnored private var state: SetTimerState?
    @ObservationIgnored private var ticker: Task<Void, Never>?
    @ObservationIgnored private let sleep: (@Sendable () async throws -> Void)?

    init(sleep: (@Sendable () async throws -> Void)? = { try await Task.sleep(nanoseconds: 1_000_000_000) }) {
        self.sleep = sleep
    }

    /// `false` when the item's values cannot make a timer (never for catalog sessions).
    @discardableResult
    func start(_ item: SessionItem) -> Bool {
        guard let started = SharedRules.startTimer(item) else { return false }
        set(started)
        return true
    }

    func pause() { update { $0.pause() } }
    func resume() { update { $0.resume() } }
    func completeSet() { update { $0.completeSet() } }
    func skipRest() { update { $0.skipRest() } }
    func finish() { update { $0.finish() } }

    /// Closes the timer (back to the session).
    func close() { set(nil) }

    /// One second passed (the ticker calls it; tests call it directly).
    func tick() {
        guard let current = state else { return }
        apply(current.tick())
    }

    /// A transition that changes nothing (e.g. "skip rest" while working) leaves the running ticker untouched.
    private func update(_ transition: (SetTimerState) -> SetTimerState) {
        guard let current = state else { return }
        let next = transition(current)
        if next != current { set(next) }
    }

    private func set(_ next: SetTimerState?) {
        ticker?.cancel()
        ticker = nil
        apply(next)
        guard next?.counting == true, let sleep else { return }
        ticker = Task { [weak self] in
            while !Task.isCancelled {
                do {
                    try await sleep()
                } catch {
                    return
                }
                guard let self, !Task.isCancelled, let current = self.state else { return }
                let ticked = current.tick()
                self.apply(ticked)
                if !ticked.counting { return }
            }
        }
    }

    private func apply(_ next: SetTimerState?) {
        state = next
        snapshot = next.map(SharedRules.snapshot)
    }
}

/// An accepted answer belongs to the day and the status it was checked for; anything else drops it.
private struct PersonalSession: Equatable {
    let date: LocalDate
    let status: TrafficLightValue
    let session: [SessionItem]
}

/// [fromSession]: started from the day's session (it must stay on screen) or from "Explorar por tipo" (only WEL-2
/// decides).
private struct TimerOwner: Equatable {
    let status: TrafficLightValue
    let modality: ModalityValue
    let fromSession: Bool
}

@MainActor
@Observable
final class MovementModel {
    /// True until the day has been read once.
    private(set) var loading = true
    private(set) var day: MovementDay?
    /// The default session for the day, or the accepted personalized one. Catalog data only.
    private(set) var session: [SessionItem] = []
    private(set) var personalized = false
    private(set) var working = false
    private(set) var notice: PersonalizeNoticeValue?
    /// The user's own avatar photo (JPEG data), or `nil` to show the illustrated figure (S8).
    private(set) var avatar: Data?
    /// True when the last picked photo could not be used.
    private(set) var avatarFailed = false
    /// Follows the clock: the screen calls [refreshToday] when it becomes active and when the day changes.
    private(set) var today: LocalDate
    let timer: SetTimerController

    @ObservationIgnored private var personal: PersonalSession?
    @ObservationIgnored private var timerFor: TimerOwner?
    @ObservationIgnored private var record: DailyCheckIn??
    @ObservationIgnored private var consent: ConsentRecord??
    @ObservationIgnored private let checkIns: any CheckInRepository
    @ObservationIgnored private let consents: any ConsentRepository
    @ObservationIgnored private let clock: any AppClock
    @ObservationIgnored private let requestWorkout: RequestWorkout
    @ObservationIgnored private let avatarFile: AvatarFile

    init(dependencies: AppDependencies, timer: SetTimerController = SetTimerController()) {
        avatarFile = dependencies.avatar
        avatar = dependencies.avatar.load()
        checkIns = dependencies.checkIns
        consents = dependencies.consents
        clock = dependencies.clock
        requestWorkout = RequestWorkout(
            checkIns: dependencies.checkIns,
            profiles: dependencies.profiles,
            consents: dependencies.consents,
            gateway: dependencies.gateway,
            clock: dependencies.clock
        )
        self.timer = timer
        today = dependencies.clock.today()
    }

    /// The timer, only while it belongs to the session on screen.
    var shownTimer: TimerSnapshot? {
        guard let snapshot = timer.snapshot, let day, let owner = timerFor,
              owner.status == day.status, owner.modality == day.modality else { return nil }
        // WEL-2: a session timer stays only while its exercise is on screen; an explored one only while the shared
        // rule still lets it start today (no strength exercise once the day turns RED).
        let allowed = owner.fromSession
            ? session.contains(where: { $0.exerciseId == snapshot.exerciseId })
            : SharedRules.canStart(snapshot.exerciseId, checkIn: day.checkIn)
        return allowed ? snapshot : nil
    }

    /// Re-reads the date; a no-op unless the day changed.
    func refreshToday() {
        let now = clock.today()
        if now != today { today = now }
    }

    /// Today's check-in and the consent. A failed read never blocks the screen and errs on the safe side: no check-in
    /// (gentle), no consent. Restarted by the screen for every [today] (`.task(id: today)`).
    func observe() async {
        let date = today
        record = nil
        consent = nil
        let checkInStream = checkIns.observe(date: date)
        let consentStream = consents.observe()
        await withTaskGroup(of: Void.self) { group in
            // Nonisolated children that hop to the main actor per element (Swift 6 rejects a
            // `@MainActor [weak self]` group child).
            group.addTask { [weak self] in
                do {
                    for try await value in checkInStream { await self?.receive(date, record: value) }
                } catch {
                    await self?.receive(date, record: nil)
                }
            }
            group.addTask { [weak self] in
                do {
                    for try await value in consentStream { await self?.receive(date, consent: value) }
                } catch {
                    await self?.receive(date, consent: nil)
                }
            }
        }
    }

    private func receive(_ date: LocalDate, record value: DailyCheckIn?) {
        receive(date) { $0.record = .some(value) }
    }

    private func receive(_ date: LocalDate, consent value: ConsentRecord?) {
        receive(date) { $0.consent = .some(value) }
    }

    private func receive(_ date: LocalDate, _ change: (MovementModel) -> Void) {
        change(self)
        guard let record, let consent else { return }
        day = MovementDay(date: date, checkIn: record?.trafficLight, aiConsent: SharedRules.isCurrentConsent(consent))
        loading = false
        refreshSession()
    }

    private func refreshSession() {
        guard let day else { return }
        // WEL-2: a personalized session is shown only for the exact day and status the client gate checked.
        let accepted = personal.flatMap { $0.date == day.date && $0.status == day.checkIn ? $0 : nil }
        session = accepted?.session ?? SharedRules.defaultSession(day.checkIn)
        personalized = accepted != nil
        // WEL-2: a timer never outlives the session it was started from. It is closed, not just hidden.
        if timer.snapshot != nil, shownTimer == nil { timer.close() }
    }

    func personalize() async {
        guard !working, let day, day.canPersonalize else { return }
        let date = day.date
        working = true
        notice = nil
        let outcome: WorkoutResult
        do {
            outcome = try await requestWorkout()
        } catch {
            // Any unexpected failure while asking. Not logged (PRIV-1); the default session stays.
            outcome = .kept(.keptDefault)
        }
        working = false
        switch outcome {
        case let .personalized(status, items):
            personal = PersonalSession(date: date, status: status, session: items)
            refreshSession()
        case let .kept(value):
            notice = value
        case .unavailable:
            break
        }
    }

    func useDefault() {
        personal = nil
        refreshSession()
    }

    func dismissNotice() { notice = nil }

    /// An exercise of the session on screen, or any catalog exercise "Explorar por tipo" lists, as long as WEL-2
    /// allows it today: no strength exercise on a RED day or without a check-in (`SharedRules.canStart`).
    func startTimer(_ exerciseId: String) {
        guard let day else { return }
        let fromSession = session.first(where: { $0.exerciseId == exerciseId })
        let explored = SharedRules.canStart(exerciseId, checkIn: day.checkIn) ? SharedRules.catalogItem(exerciseId) : nil
        guard let item = fromSession ?? explored else { return }
        timerFor = TimerOwner(status: day.status, modality: day.modality, fromSession: fromSession != nil)
        timer.start(item)
    }

    /// Saves the picked image as the avatar (downscaled, app-private); an unusable image keeps the previous photo.
    func savePhoto(_ imageData: Data) {
        avatarFailed = false
        if avatarFile.save(imageData) {
            avatar = avatarFile.load()
        } else {
            avatarFailed = true
        }
    }

    /// "Quitar foto": deletes the saved photo; the illustrated figure comes back.
    func removePhoto() {
        avatarFailed = false
        do {
            try avatarFile.delete()
            avatar = nil
        } catch {
            // Not logged (PRIV-1); the photo is still shown, so the user can try again.
        }
    }

    func dismissPhotoFailure() { avatarFailed = false }

    /// The picker could not hand over the image: the same calm message as an unusable photo.
    func photoUnavailable() { avatarFailed = true }
}

// MARK: - Copy (Android `ExerciseCopy`, `MovementScreen`)

enum ExerciseCopy {
    /// The es-ES name per catalog id; the model's own name and notes are never shown.
    static func name(_ exerciseId: String) -> String {
        guard let key = L10nKey(rawValue: "exercise_\(exerciseId)_name") else { return L10n.string(.exercise_fallback_name) }
        return L10n.string(key)
    }

    /// The 2–3 posture cues per catalog id (Android string-array items, numbered keys here).
    static func cues(_ exerciseId: String) -> [String] {
        (1...3).compactMap { L10nKey(rawValue: "exercise_\(exerciseId)_cues_\($0)") }.map(L10n.string)
    }

    /// S1: the asset of the decorative posture drawing for a catalog id (`tools/illustrations/generate.mjs`), or nil
    /// when the app has none, so an unknown id shows no drawing. It never replaces the cues.
    static func illustration(_ exerciseId: String) -> String? {
        let name = "exercise_\(exerciseId)"
        return UIImage(named: name, in: .main, with: nil) == nil ? nil : name
    }

    /// S7: the es-ES name of an "Explorar por tipo" category.
    static func categoryName(_ category: ExerciseCategoryValue) -> String {
        switch category {
        case .relaxation: return L10n.string(.category_relaxation)
        case .breathing: return L10n.string(.category_breathing)
        case .meditation: return L10n.string(.category_meditation)
        case .pelvicFloor: return L10n.string(.category_pelvic_floor)
        case .stretching: return L10n.string(.category_stretching)
        case .strength: return L10n.string(.category_strength)
        }
    }

    static func categoryAbout(_ category: ExerciseCategoryValue) -> String {
        switch category {
        case .relaxation: return L10n.string(.category_relaxation_about)
        case .breathing: return L10n.string(.category_breathing_about)
        case .meditation: return L10n.string(.category_meditation_about)
        case .pelvicFloor: return L10n.string(.category_pelvic_floor_about)
        case .stretching: return L10n.string(.category_stretching_about)
        case .strength: return L10n.string(.category_strength_about)
        }
    }

    static func fit(_ fit: CategoryFitValue) -> String {
        switch fit {
        case .suggested: return L10n.string(.category_fit_suggested)
        case .fine: return L10n.string(.category_fit_fine)
        case .notToday: return L10n.string(.category_fit_not_today)
        }
    }

    /// The short note of the section, tied to today's traffic light (without a check-in the day counts as RED).
    static func exploreNote(_ status: TrafficLightValue) -> String {
        switch status {
        case .red: return L10n.string(.explore_note_red)
        case .yellow: return L10n.string(.explore_note_yellow)
        case .green: return L10n.string(.explore_note_green)
        }
    }

    static func dose(_ item: SessionItem) -> String {
        item.doseKind == .time ? L10n.format(.movement_dose_seconds, item.amount) : L10n.plural(.movement_dose_reps, item.amount)
    }

    static func notice(_ notice: PersonalizeNoticeValue) -> String {
        switch notice {
        case .offline: return L10n.string(.movement_notice_offline)
        case .timeout: return L10n.string(.movement_notice_timeout)
        case .keptDefault: return L10n.string(.movement_notice_kept)
        }
    }

    /// What the timer is doing, in words (never a number alone); a pause is added to the phase.
    static func phase(_ timer: TimerSnapshot) -> String {
        let phase: String
        if timer.phase == .finished {
            phase = L10n.string(.timer_phase_finished)
        } else if timer.phase == .rest {
            phase = L10n.string(.timer_phase_rest)
        } else if timer.doseKind == .reps {
            phase = L10n.string(.timer_phase_reps)
        } else {
            phase = L10n.string(.timer_phase_work)
        }
        return timer.paused ? L10n.format(.timer_announcement, phase, L10n.string(.timer_phase_paused)) : phase
    }
}
