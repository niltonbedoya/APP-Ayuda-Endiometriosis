import Foundation
import Observation

// The app-level object graph and the gate in front of every screen, mirroring Android `MareaApplication`,
// `AppContainer` and `MareaApp` (storage → consent → profile → main destinations).

/// The wall clock, injectable so "today" is deterministic in tests (Android passes a `java.time.Clock`).
protocol AppClock: Sendable {
    func now() -> Date
}

struct SystemClock: AppClock {
    func now() -> Date { Date() }
}

extension AppClock {
    /// The local date in the device calendar and time zone.
    func today() -> LocalDate { LocalDate.today(calendar: .current, now: now()) }
}

/// Serializes read-modify-write sequences on the active menu (Android `nutritionPlanLock`, a `Mutex`).
actor SerialLock {
    private var busy = false
    private var waiters: [CheckedContinuation<Void, Never>] = []

    func run<T: Sendable>(_ body: @Sendable () async throws -> T) async rethrows -> T {
        await acquire()
        defer { release() }
        return try await body()
    }

    private func acquire() async {
        if !busy {
            busy = true
            return
        }
        await withCheckedContinuation { waiters.append($0) }
    }

    private func release() {
        if waiters.isEmpty {
            busy = false
        } else {
            waiters.removeFirst().resume()
        }
    }
}

/// Asks for permission to show the daily reminder (only when the user turns it on).
protocol ReminderPermission: Sendable {
    /// True when notifications may be shown, asking the user first if they never answered.
    func request() async -> Bool
}

/// What every feature model depends on: ports only, so tests pass in-memory fakes.
struct AppDependencies {
    let checkIns: any CheckInRepository
    let profiles: any ProfileRepository
    let consents: any ConsentRepository
    let nutritionPlans: any NutritionPlanRepository
    /// The one temporary folder "Exportar mis registros" writes to.
    let exportFiles: ExportFiles
    let gateway: any AgentGateway
    let reminderSettings: any ReminderSettings
    let reminderScheduler: any ReminderScheduler
    let reminderPermission: any ReminderPermission
    /// The personal reminders and their log (S2, S3): local only, never given to the gateway or the records export.
    let reminders: any PersonalReminderRepository
    let reminderLog: any ReminderLogRepository
    /// The quick note of each calendar date (S4): local only, never given to the gateway or the records export.
    let dayNotes: any DayNoteRepository
    /// The user's own avatar photo (S8): local only, never given to the gateway or the records export.
    let avatar: AvatarFile
    /// The pending personal reminder notifications of this data stack.
    let reminderAlerts: ReminderAlertScheduler
    let eraser: any LocalDataEraser
    let clock: any AppClock
    let nutritionPlanLock: SerialLock
    let versionName: String

    /// "Hecho" and its undo, from the notification and from the "Hoy" list.
    @MainActor var reminderActions: ReminderActions {
        ReminderActions(reminders: reminders, log: reminderLog, alerts: reminderAlerts, clock: clock)
    }
}

/// Holds the data stack. "Borrar todos mis datos" and "Empezar de nuevo" shut the database down for good
/// (`DatabaseShutDownError`), so the container is replaced by a fresh one once the eraser finished (Android
/// rebuilds its `AppContainer` in `MareaApplication`), and [generation] changes so every screen model restarts:
/// the gate then opens the new, empty storage and shows the consent again.
@MainActor
@Observable
final class AppModel {
    private(set) var container: DataContainer
    private(set) var dependencies: AppDependencies
    /// Changes after every erase; the root view keys its whole tree on it.
    private(set) var generation = 0
    /// Set when the user taps a reminder notification; the tab view opens "Recordatorios" and clears it.
    private(set) var remindersRequested = false

    @ObservationIgnored private let makeContainer: () -> DataContainer
    @ObservationIgnored private let reminderScheduler: any ReminderScheduler
    @ObservationIgnored private let reminderPermission: any ReminderPermission
    @ObservationIgnored private let reminderCenter: any ReminderNotificationCenter
    @ObservationIgnored private let exportFiles: ExportFiles
    @ObservationIgnored private let clock: any AppClock
    @ObservationIgnored private let versionName: String

    init(
        makeContainer: @escaping () -> DataContainer = { DataContainer() },
        reminderScheduler: any ReminderScheduler = NotificationReminderScheduler(),
        reminderPermission: any ReminderPermission = NotificationReminderPermission(),
        reminderCenter: any ReminderNotificationCenter = SystemReminderNotificationCenter(),
        exportFiles: ExportFiles = .temporary,
        clock: any AppClock = SystemClock(),
        versionName: String = AppModel.bundleVersion
    ) {
        self.makeContainer = makeContainer
        self.reminderScheduler = reminderScheduler
        self.reminderPermission = reminderPermission
        self.reminderCenter = reminderCenter
        self.exportFiles = exportFiles
        self.clock = clock
        self.versionName = versionName
        // R4: an export left by an earlier run (a share the system ended for the app) is deleted at launch.
        exportFiles.removeAll()
        let container = makeContainer()
        self.container = container
        dependencies = Self.dependencies(container, reminderScheduler, reminderPermission, reminderCenter, exportFiles, clock, versionName)
    }

    /// Call once the eraser finished: a fresh, empty data stack and a restart at the gate.
    func dataErased() {
        let fresh = makeContainer()
        container = fresh
        dependencies = Self.dependencies(fresh, reminderScheduler, reminderPermission, reminderCenter, exportFiles, clock, versionName)
        generation += 1
    }

    // MARK: Personal reminder notifications (S3)

    /// Refills the pending reminder notifications in the background (the app became active, the clock or the time
    /// zone changed, a reminder notification was shown or acted on).
    func refillReminders() {
        let alerts = dependencies.reminderAlerts
        Task { await alerts.refill() }
    }

    /// "Hecho" in a notification: one log entry, written even when the app never opens. A failure is not shown or
    /// logged: the occurrence stays in the "Hoy" list with its button.
    func reminderDone(_ payload: ReminderNotificationPayload) async {
        _ = try? await dependencies.reminderActions.markDone(reminderId: payload.reminderId, day: payload.day, minute: payload.minute)
    }

    /// A tap on a reminder notification.
    func openReminders() {
        remindersRequested = true
    }

    func remindersOpened() {
        remindersRequested = false
    }

    nonisolated static var bundleVersion: String {
        (Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String) ?? "0"
    }

    private static func dependencies(
        _ container: DataContainer,
        _ scheduler: any ReminderScheduler,
        _ permission: any ReminderPermission,
        _ center: any ReminderNotificationCenter,
        _ exportFiles: ExportFiles,
        _ clock: any AppClock,
        _ versionName: String
    ) -> AppDependencies {
        let alerts = ReminderAlertScheduler(reminders: container.reminders, center: center, clock: clock)
        return AppDependencies(
            checkIns: container.checkIns,
            profiles: container.profile,
            consents: container.consent,
            nutritionPlans: container.nutritionPlan,
            exportFiles: exportFiles,
            gateway: container.gateway,
            reminderSettings: container.reminderSettings,
            reminderScheduler: scheduler,
            reminderPermission: permission,
            reminders: container.reminders,
            reminderLog: container.reminderLog,
            dayNotes: container.dayNotes,
            avatar: container.avatar,
            reminderAlerts: alerts,
            eraser: container.makeEraser(checkInReminder: scheduler, cancelReminderAlerts: { await alerts.cancelAll() }),
            clock: clock,
            nutritionPlanLock: SerialLock(),
            versionName: versionName
        )
    }
}

// MARK: - Gate

/// The gate in front of the app (Android `ObserveAppGateUseCase` + `AppGateViewModel`). The repositories are read
/// inside [run], because opening the encrypted storage is what fails: that failure becomes STORAGE_LOCKED or
/// STORAGE_UNAVAILABLE instead of a crash, and [retry] opens the storage again.
@MainActor
@Observable
final class AppGateModel {
    /// `nil` while the gate is being (re)checked.
    private(set) var gate: AppGateValue?
    /// The `.task(id:)` key: a retry restarts the observation.
    private(set) var attempt = 0

    @ObservationIgnored private let consents: any ConsentRepository
    @ObservationIgnored private let profiles: any ProfileRepository
    @ObservationIgnored private var consent: ConsentRecord??
    @ObservationIgnored private var hasProfile: Bool?

    init(consents: any ConsentRepository, profiles: any ProfileRepository) {
        self.consents = consents
        self.profiles = profiles
    }

    func retry() {
        gate = nil
        attempt += 1
    }

    /// Observes consent and profile until cancelled; the gate is computed once both answered.
    func run() async {
        consent = nil
        hasProfile = nil
        let consentStream = consents.observe()
        let profileStream = profiles.observe()
        do {
            try await withThrowingTaskGroup(of: Void.self) { group in
                // Nonisolated children that hop to the main actor per element (Swift 6 rejects a
                // `@MainActor [weak self]` group child).
                group.addTask { [weak self] in
                    for try await record in consentStream {
                        await self?.receive(consent: record)
                    }
                }
                group.addTask { [weak self] in
                    for try await profile in profileStream {
                        await self?.receive(hasProfile: profile != nil)
                    }
                }
                // The first failure ends the gate at once: `waitForAll()` would wait for the other observer, which
                // never ends, so a storage failure would never reach the recovery screen.
                defer { group.cancelAll() }
                while try await group.next() != nil {}
            }
        } catch is CancellationError {
            return
        } catch {
            if Task.isCancelled { return }
            gate = Self.gate(for: error)
        }
    }

    private func receive(consent record: ConsentRecord?) {
        consent = .some(record)
        update()
    }

    private func receive(hasProfile value: Bool) {
        hasProfile = value
        update()
    }

    private func update() {
        guard let consent, let hasProfile else { return }
        gate = SharedRules.gate(acceptedVersion: consent?.version, hasProfile: hasProfile)
    }

    /// Like Android's StorageRecoveryScreen: a storage that can never open again is LOCKED (start over); anything
    /// that may pass is TEMPORARY (retry first, never a reason to erase). A schema version that is not a valid
    /// version means the file is not ours to trust, so it is LOCKED; a newer schema (a downgrade) is TEMPORARY,
    /// because updating the app would open it.
    nonisolated static func gate(for error: any Error) -> AppGateValue {
        switch error {
        case StorageUnavailableError.locked: return .storageLocked
        case StorageUnavailableError.temporarilyUnavailable: return .storageUnavailable
        case is DatabaseSchema.InvalidSchemaVersionError: return .storageLocked
        default: return .storageUnavailable
        }
    }
}

// MARK: - Erase

/// The one way screens erase local data (Android `EraseRunner`): at most one erase at a time, a failure stays
/// visible and can be retried, and [onErased] runs only after everything was erased. [running] stays true after a
/// complete erase, so nothing can be tapped while the app restarts.
@MainActor
@Observable
final class EraseRunner {
    private(set) var running = false
    private(set) var failed = false

    @ObservationIgnored private let eraser: any LocalDataEraser
    @ObservationIgnored private var task: Task<Void, Never>?

    init(eraser: any LocalDataEraser) {
        self.eraser = eraser
    }

    func start(onErased: @escaping @MainActor @Sendable () -> Void) {
        guard !running else { return }
        running = true
        failed = false
        let eraser = self.eraser
        task = Task { [weak self] in
            do {
                try await eraser.eraseAll()
            } catch {
                // The error is never logged: it could name files or carry stored content (PRIV-1).
                self?.running = false
                self?.failed = !(error is CancellationError)
                return
            }
            onErased()
        }
    }

    /// Waits for the erase in flight (tests).
    func wait() async {
        await task?.value
    }
}

/// Shown when the encrypted data on this device cannot be opened. Nothing ever leaves the phone.
@MainActor
@Observable
final class StorageRecoveryModel {
    let erase: EraseRunner
    @ObservationIgnored private let onRestart: @MainActor @Sendable () -> Void

    init(eraser: any LocalDataEraser, onRestart: @escaping @MainActor @Sendable () -> Void) {
        erase = EraseRunner(eraser: eraser)
        self.onRestart = onRestart
    }

    /// Call only after the user confirmed: this erases everything on the device.
    func startOver() {
        let restart = onRestart
        erase.start { restart() }
    }
}

// MARK: - Consent

@MainActor
@Observable
final class ConsentModel {
    private(set) var record: ConsentRecord?
    private(set) var accepting = false
    private(set) var failed = false
    /// The documents the user ticked (v5: the wellness disclaimer, the terms and the privacy policy).
    private(set) var checked: Set<ConsentDocumentValue> = []

    @ObservationIgnored private let consents: any ConsentRepository
    @ObservationIgnored private let clock: any AppClock
    /// The edge base URL the legal pages are served from (`EdgeConfiguration`, the same as the gateway).
    @ObservationIgnored let legalBaseURL: String?

    init(consents: any ConsentRepository, clock: any AppClock, legalBaseURL: String? = EdgeConfiguration.baseURL()) {
        self.consents = consents
        self.clock = clock
        self.legalBaseURL = legalBaseURL
    }

    var currentVersion: Int { SharedRules.consentVersion }

    /// The shared rule: every one of the three documents is checked.
    var canAccept: Bool { SharedRules.canAcceptConsent(checked) }

    func setChecked(_ document: ConsentDocumentValue, _ value: Bool) {
        if value {
            checked.insert(document)
        } else {
            checked.remove(document)
        }
    }

    /// The public page of [document], or `nil` when no edge base URL is configured (the screen then shows no link).
    func documentURL(_ document: ConsentDocumentValue) -> URL? {
        SharedRules.consentDocumentURL(document, baseURL: legalBaseURL)
    }

    /// True when a previous, older consent is stored (the "updated" notice).
    var showsUpdatedNotice: Bool { record != nil && !SharedRules.isCurrentConsent(record) }

    func observe() async {
        do {
            for try await value in consents.observe() {
                record = value
            }
        } catch {
            // The gate reports storage failures; this screen keeps what it showed.
        }
    }

    /// Ignored until every document is checked and while an accept is in flight; a failure is shown and the user can
    /// try again. The gate moves on by itself once the stored consent is observed.
    func accept() async {
        guard !accepting, canAccept else { return }
        accepting = true
        failed = false
        do {
            try await consents.save(ConsentRecord(version: SharedRules.consentVersion, acceptedAt: clock.now()))
            accepting = false
        } catch {
            accepting = false
            failed = !(error is CancellationError)
        }
    }
}
