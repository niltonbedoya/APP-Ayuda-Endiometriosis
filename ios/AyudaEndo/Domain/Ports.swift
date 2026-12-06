import Foundation

// Domain ports, mirroring `android/.../domain/port/Ports.kt` and `NutritionPorts.kt`.
//
// Observation: every `observe…` method returns an `AsyncThrowingStream` that yields the current value at once and
// again after each committed write to its table, skipping values equal to the previous one (like Android's
// `Flow.distinctUntilChanged()`). Iterate it from a SwiftUI `.task {}` or an `@Observable` model; cancelling the
// task ends the observation. Storage failures end the stream with `StorageUnavailableError` or another error.

/// The encrypted local storage cannot be opened (ADR-0004 and ADR-0007 classification).
enum StorageUnavailableError: Error, Equatable, Sendable {
    /// The storage exists but can never be opened again on this device (its key is gone). The user can only
    /// start over, after a confirmation.
    case locked

    /// Opening failed in a way that may pass (for example `errSecInteractionNotAllowed` before the first unlock).
    /// Never a reason to erase anything.
    case temporarilyUnavailable
}

/// Stored check-ins, at most one per local date.
protocol CheckInRepository: Sendable {
    /// Inserts or replaces the check-in for `record.date`.
    func save(_ record: DailyCheckIn) async throws

    func get(date: LocalDate) async throws -> DailyCheckIn?

    func observe(date: LocalDate) -> AsyncThrowingStream<DailyCheckIn?, any Error>

    /// Check-ins with `from <= date <= to`, ordered by date.
    func range(from: LocalDate, to: LocalDate) async throws -> [DailyCheckIn]

    func observeRange(from: LocalDate, to: LocalDate) -> AsyncThrowingStream<[DailyCheckIn], any Error>
}

protocol ProfileRepository: Sendable {
    func get() async throws -> UserProfile?

    func observe() -> AsyncThrowingStream<UserProfile?, any Error>

    func save(_ profile: UserProfile) async throws
}

protocol ConsentRepository: Sendable {
    func get() async throws -> ConsentRecord?

    func observe() -> AsyncThrowingStream<ConsentRecord?, any Error>

    func save(_ record: ConsentRecord) async throws
}

/// The accepted weekly menu as shared `WeeklyNutritionPlan` JSON. Values of this type always decode (they are
/// checked when read or built), so `decode()` only returns `nil` if the shared rules changed in between.
/// The JSON, not the Kotlin object, travels between actors: Kotlin objects are not `Sendable`.
struct StoredNutritionPlan: Sendable, Equatable {
    let json: String
}

/// The active weekly menu, stored encrypted on the device (PRIV-1). There is at most one; proposals are never
/// stored, only a plan the user accepted (HITL). An unreadable row (unknown schema version, broken JSON, a
/// contract rule that fails) reads as "no plan".
protocol NutritionPlanRepository: Sendable {
    func getActive() async throws -> StoredNutritionPlan?

    func observeActive() -> AsyncThrowingStream<StoredNutritionPlan?, any Error>

    func saveActive(_ plan: StoredNutritionPlan) async throws
}

/// Where the anonymous install token from `/v1/install` is kept (the encrypted database in production).
protocol InstallTokenStore: Sendable {
    func get() async throws -> String?

    func save(_ token: String) async throws

    func clear() async throws
}

/// Non-clinical app preferences, kept outside the encrypted database (UserDefaults).
protocol ReminderSettings: Sendable {
    func isReminderEnabled() -> Bool

    func setReminderEnabled(_ enabled: Bool)

    /// Removes every preference (erase step 4).
    func clear() throws
}

/// Schedules the optional daily check-in reminder (local notification; implemented with the UI in T8c).
protocol ReminderScheduler: Sendable {
    func schedule() async throws

    func cancel() async throws
}

/// The personal reminders (S2), stored encrypted on the device (PRIV-1) and never sent anywhere.
protocol PersonalReminderRepository: Sendable {
    /// Every reminder, in the order they were created.
    func all() async throws -> [ReminderValue]

    func get(id: String) async throws -> ReminderValue?

    func observeAll() -> AsyncThrowingStream<[ReminderValue], any Error>

    /// Inserts a new reminder, or replaces the one with the same id; a replaced one keeps its place in the list.
    func save(_ reminder: ReminderValue) async throws

    /// Deletes the reminder. Its log entries stay (S3).
    func delete(id: String) async throws
}

/// The log "Hecho" writes (S3): at most one entry per occurrence key, the first one kept.
protocol ReminderLogRepository: Sendable {
    /// Writes [entry] unless its occurrence already has one. True when it was written.
    func mark(_ entry: ReminderLogValue) async throws -> Bool

    /// Removes the entry of [key] only while [today] is its scheduled day (undo is same-day only).
    func undo(key: String, today: Int) async throws

    /// The entries scheduled on [from]...[to], in no particular order (the shared rules sort them).
    func entries(scheduledFrom from: Int, to: Int) async throws -> [ReminderLogValue]

    func observeEntries(scheduledFrom from: Int, to: Int) -> AsyncThrowingStream<[ReminderLogValue], any Error>
}

/// The quick notes the user writes for a calendar date (S4): one free-text note per date, in the encrypted database
/// only (PRIV-1). Never sent to the edge, never part of an agent request and not part of the records export.
protocol DayNoteRepository: Sendable {
    /// The note of [date], or nil when the day has none.
    func get(date: LocalDate) async throws -> String?

    func observe(date: LocalDate) -> AsyncThrowingStream<String?, any Error>

    /// Inserts the note of [date], or replaces the one it already has. [text] is already trimmed and not empty.
    func save(date: LocalDate, text: String) async throws

    /// Deletes the note of [date]; a day without one is left as it is.
    func delete(date: LocalDate) async throws
}

/// Irreversibly removes every piece of local data: database, its passphrase and preferences.
protocol LocalDataEraser: Sendable {
    func eraseAll() async throws
}

// MARK: - Edge gateway

/// Why the edge gateway gave no usable envelope. It never carries server or model text.
enum GatewayFailure: Sendable, Equatable {
    /// No connection (no network, host unreachable, connection refused).
    case offline
    /// The gateway did not answer in time.
    case timeout
    /// The gateway refused the request (4xx other than 429), even after a fresh install token.
    case rejected
    /// The gateway is busy or failing (429, 5xx), or the app has no gateway configured.
    case unavailable
    /// The body was not a valid `AgentResponse` for the request (also a redirect or an oversized body).
    case malformed
}

/// `AgentRequestType` wire names.
enum AgentRequestKind: String, Sendable, CaseIterable {
    case nutritionPlan = "NUTRITION_PLAN"
    case nutritionReplace = "NUTRITION_REPLACE"
    case workoutPlan = "WORKOUT_PLAN"

    /// Planner requests wait for the 120 s edge deadline.
    var isPlanner: Bool { self == .nutritionPlan || self == .nutritionReplace }
}

/// A serialized shared `AgentRequest` (see `SharedModelBridge`): the exact bytes sent to `/v1/agent`.
struct AgentRequestPayload: Sendable, Equatable {
    let kind: AgentRequestKind
    let body: Data
}

/// A response envelope that already passed the shared contract checks and matches the request type.
struct AgentResponsePayload: Sendable, Equatable {
    let kind: AgentRequestKind
    let json: String
}

enum GatewayResult: Sendable, Equatable {
    case success(AgentResponsePayload)
    case failure(GatewayFailure)
}

/// The edge gateway (`POST /v1/agent`, PRIV-2). It receives only the de-identified request; keys live on the edge.
/// Transport problems never throw: every failure is a `GatewayResult.failure`. Only task cancellation throws
/// (`CancellationError`), as Android lets `CancellationException` propagate.
protocol AgentGateway: Sendable {
    func send(_ request: AgentRequestPayload) async throws -> GatewayResult
}
