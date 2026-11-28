// `@preconcurrency`: the shared timer state is a Kotlin object kept on the main actor.
@preconcurrency import Shared
import Foundation
import Observation

// "Movimiento" (P6, P8-S1), mirroring Android `MovementUseCases.kt`, `SetTimer.kt` and `MovementViewModel.kt`.
// SAF-3: the modality and the default session come only from the shared gate; a personalized session is shown only
// when the shared client gate accepted it for today's exact status and pregnancy flag.

/// The day as the movement screen sees it. [checkIn] is today's stored traffic light (the same source Home uses),
/// or `nil` without a check-in today.
struct MovementDay: Equatable, Sendable {
    var date: LocalDate
    var checkIn: TrafficLightValue?
    var pregnant: Bool
    var aiConsent: Bool
}

@MainActor
extension MovementDay {
    /// Without a check-in today the day counts as RED: the conservative restorative session.
    var status: TrafficLightValue { SharedRules.movementStatus(checkIn) }
    /// SAF-3: always the shared rule, never chosen here.
    var modality: ModalityValue { SharedRules.modality(checkIn) }
    /// "Personalizar" sends today's check-in, so it needs one and the current AI-data consent.
    var canPersonalize: Bool { SharedRules.canPersonalize(checkIn, aiConsent: aiConsent) }
}

/// "Personalizar": asks the edge trainer to pick catalog exercises for today. Only today's check-in values, the risk
/// flags and the current phase are sent (PRIV-2). Order: today's check-in, the on-device red-flag triage (SAF-1,
/// whatever the consent), the consent, then the request. A failed read never throws: without the check-in or the
/// consent nothing is sent, and without the profile nothing is sent either (the pregnancy gate needs it).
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
        let storedProfile: UserProfile??
        do {
            storedProfile = .some(try await profiles.get())
        } catch {
            storedProfile = nil
        }
        let storedRisk: RiskFlags? = storedProfile.map { $0?.risk ?? RiskFlags() }
        let risk = storedRisk ?? RiskFlags()
        let flags = SharedRules.redFlags(checkIn: record.checkIn, risk: risk, note: record.note, stored: record, message: nil)
        if !flags.isEmpty { return .emergency(flags) }
        let consent: ConsentRecord? = try? await consents.get()
        guard SharedRules.isCurrentConsent(consent) else { return .unavailable }
        // Without the pregnancy flag the client gate cannot be applied safely, so nothing is sent.
        guard storedRisk != nil else { return .kept(.keptDefault) }
        let phase = await currentPhase(today: today, profile: storedProfile ?? nil)
        guard let request = SharedRules.workoutRequest(checkIn: record.checkIn, risk: risk, currentPhase: phase) else {
            return .kept(.keptDefault)
        }
        switch try await gateway.send(request) {
        case let .failure(reason):
            return .kept(SharedRules.notice(for: reason))
        case let .success(payload):
            guard let response = payload.decode() else { return .kept(.keptDefault) }
            return SharedRules.workoutOutcome(response, status: record.trafficLight, pregnant: risk.pregnant)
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

private struct TimerOwner: Equatable {
    let status: TrafficLightValue
    let modality: ModalityValue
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
    /// SAF-5: pregnancy, breastfeeding or anticoagulant disclaimers from the local profile.
    private(set) var disclaimers: [DisclaimerValue] = []
    /// Follows the clock: the screen calls [refreshToday] when it becomes active and when the day changes.
    private(set) var today: LocalDate
    let timer: SetTimerController

    /// SAF-1: the emergency screen replaces this one.
    @ObservationIgnored var onEmergency: (@MainActor ([EmergencyReasonValue]) -> Void)?

    @ObservationIgnored private var personal: PersonalSession?
    @ObservationIgnored private var timerFor: TimerOwner?
    @ObservationIgnored private var record: DailyCheckIn??
    @ObservationIgnored private var pregnant: Bool?
    @ObservationIgnored private var consent: ConsentRecord??
    @ObservationIgnored private let checkIns: any CheckInRepository
    @ObservationIgnored private let profiles: any ProfileRepository
    @ObservationIgnored private let consents: any ConsentRepository
    @ObservationIgnored private let clock: any AppClock
    @ObservationIgnored private let requestWorkout: RequestWorkout

    init(dependencies: AppDependencies, timer: SetTimerController = SetTimerController()) {
        checkIns = dependencies.checkIns
        profiles = dependencies.profiles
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
        guard let snapshot = timer.snapshot, let day, timerFor == TimerOwner(status: day.status, modality: day.modality),
              session.contains(where: { $0.exerciseId == snapshot.exerciseId }) else { return nil }
        return snapshot
    }

    /// Re-reads the date; a no-op unless the day changed.
    func refreshToday() {
        let now = clock.today()
        if now != today { today = now }
    }

    /// Today's check-in, the pregnancy flag, the consent and the disclaimers. A failed read never blocks the screen
    /// and errs on the safe side: no check-in (restorative), pregnant (no loaded exercises), no consent. Restarted by
    /// the screen for every [today] (`.task(id: today)`).
    func observe() async {
        let date = today
        record = nil
        pregnant = nil
        consent = nil
        let checkInStream = checkIns.observe(date: date)
        let profileStream = profiles.observe()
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
                    for try await profile in profileStream { await self?.receive(date, profile: profile) }
                } catch {
                    await self?.receiveProfileFailure(date)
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

    private func receive(_ date: LocalDate, profile: UserProfile?) {
        disclaimers = SharedRules.profileDisclaimers(profile?.risk)
        receive(date) { $0.pregnant = profile?.risk.pregnant == true }
    }

    /// A failed profile read errs on the safe side: treated as pregnant, so no loaded exercise is offered.
    private func receiveProfileFailure(_ date: LocalDate) {
        disclaimers = []
        receive(date) { $0.pregnant = true }
    }

    private func receive(_ date: LocalDate, consent value: ConsentRecord?) {
        receive(date) { $0.consent = .some(value) }
    }

    private func receive(_ date: LocalDate, _ change: (MovementModel) -> Void) {
        change(self)
        guard let record, let pregnant, let consent else { return }
        day = MovementDay(date: date, checkIn: record?.trafficLight, pregnant: pregnant, aiConsent: SharedRules.isCurrentConsent(consent))
        loading = false
        refreshSession()
    }

    private func refreshSession() {
        guard let day else { return }
        // SAF-3: a personalized session is shown only for the exact day and status the client gate checked.
        let accepted = personal.flatMap { $0.date == day.date && $0.status == day.checkIn ? $0 : nil }
        session = accepted?.session ?? SharedRules.defaultSession(day.checkIn, pregnant: day.pregnant)
        personalized = accepted != nil
        // SAF-3: a timer never outlives the session it was started from. It is closed, not just hidden.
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
        case let .emergency(reasons):
            onEmergency?(reasons)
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

    /// Only an exercise of the session on screen can be started.
    func startTimer(_ exerciseId: String) {
        guard let day, let item = session.first(where: { $0.exerciseId == exerciseId }) else { return }
        timerFor = TimerOwner(status: day.status, modality: day.modality)
        timer.start(item)
    }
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

    static func dose(_ item: SessionItem) -> String {
        item.doseKind == .time ? L10n.format(.movement_dose_seconds, item.amount) : L10n.plural(.movement_dose_reps, item.amount)
    }

    static func disclaimer(_ disclaimer: DisclaimerValue) -> String? {
        switch disclaimer {
        case .pregnancy: return L10n.string(.movement_disclaimer_pregnancy)
        case .breastfeeding: return L10n.string(.movement_disclaimer_breastfeeding)
        case .anticoagulants: return L10n.string(.movement_disclaimer_anticoagulants)
        case .generalNotMedicalAdvice: return nil
        }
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
