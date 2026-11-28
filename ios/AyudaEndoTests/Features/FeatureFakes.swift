@testable import AyudaEndo
import Foundation
import XCTest

// In-memory fakes for the feature models (synthetic data only, CLAUDE.md §6). Nothing here touches the real
// database, the Keychain, the network or the notification center.

/// One observable value: `observe()` yields the current value first and then every change, like a Kotlin StateFlow.
/// With [failure] set, reads and new observations throw it.
/// `@unchecked Sendable`: every mutable property is read and written only inside `lock.withLock`.
final class ValueStore<Value: Sendable>: @unchecked Sendable {
    private let lock = NSLock()
    private var value: Value
    private var failure: (any Error)?
    private var continuations: [UUID: AsyncThrowingStream<Value, any Error>.Continuation] = [:]

    init(_ value: Value) {
        self.value = value
    }

    var current: Value { lock.withLock { value } }

    func set(_ next: Value) {
        let observers = lock.withLock { () -> [AsyncThrowingStream<Value, any Error>.Continuation] in
            value = next
            return Array(continuations.values)
        }
        observers.forEach { $0.yield(next) }
    }

    func fail(with error: (any Error)?) {
        lock.withLock { failure = error }
    }

    func read() throws -> Value {
        try lock.withLock {
            if let failure { throw failure }
            return value
        }
    }

    func observe() -> AsyncThrowingStream<Value, any Error> {
        AsyncThrowingStream { continuation in
            let id = UUID()
            let start = lock.withLock { () -> Result<Value, any Error> in
                if let failure { return .failure(failure) }
                continuations[id] = continuation
                return .success(value)
            }
            switch start {
            case let .failure(error):
                continuation.finish(throwing: error)
            case let .success(first):
                continuation.yield(first)
                continuation.onTermination = { [weak self] _ in
                    self?.remove(id)
                }
            }
        }
    }

    private func remove(_ id: UUID) {
        _ = lock.withLock { continuations.removeValue(forKey: id) }
    }
}

final class FakeCheckIns: CheckInRepository {
    let records = ValueStore<[LocalDate: DailyCheckIn]>([:])
    let saves = ValueStore<Int>(0)

    func save(_ record: DailyCheckIn) async throws {
        var all = try records.read()
        all[record.date] = record
        records.set(all)
        saves.set(saves.current + 1)
    }

    func get(date: LocalDate) async throws -> DailyCheckIn? { try records.read()[date] }

    func observe(date: LocalDate) -> AsyncThrowingStream<DailyCheckIn?, any Error> {
        mapStream(records.observe()) { $0[date] }
    }

    func range(from: LocalDate, to: LocalDate) async throws -> [DailyCheckIn] {
        Self.inRange(try records.read(), from: from, to: to)
    }

    func observeRange(from: LocalDate, to: LocalDate) -> AsyncThrowingStream<[DailyCheckIn], any Error> {
        mapStream(records.observe()) { Self.inRange($0, from: from, to: to) }
    }

    private static func inRange(_ all: [LocalDate: DailyCheckIn], from: LocalDate, to: LocalDate) -> [DailyCheckIn] {
        all.values.filter { $0.date >= from && $0.date <= to }.sorted { $0.date < $1.date }
    }
}

final class FakeProfiles: ProfileRepository {
    let store = ValueStore<UserProfile?>(nil)

    func get() async throws -> UserProfile? { try store.read() }
    func observe() -> AsyncThrowingStream<UserProfile?, any Error> { store.observe() }
    func save(_ profile: UserProfile) async throws {
        _ = try store.read()
        store.set(profile)
    }
}

final class FakeConsents: ConsentRepository {
    let store = ValueStore<ConsentRecord?>(nil)

    func get() async throws -> ConsentRecord? { try store.read() }
    func observe() -> AsyncThrowingStream<ConsentRecord?, any Error> { store.observe() }
    func save(_ record: ConsentRecord) async throws {
        _ = try store.read()
        store.set(record)
    }
}

final class FakeNutritionPlans: NutritionPlanRepository {
    let store = ValueStore<StoredNutritionPlan?>(nil)

    func getActive() async throws -> StoredNutritionPlan? { try store.read() }
    func observeActive() -> AsyncThrowingStream<StoredNutritionPlan?, any Error> { store.observe() }
    func saveActive(_ plan: StoredNutritionPlan) async throws {
        _ = try store.read()
        store.set(plan)
    }
}

/// Records every request and answers with [reply].
final class FakeGateway: AgentGateway {
    let requests = ValueStore<[AgentRequestPayload]>([])
    let reply = ValueStore<GatewayResult>(.failure(.offline))

    func answer(_ kind: AgentRequestKind, json: String) {
        reply.set(.success(AgentResponsePayload(kind: kind, json: json)))
    }

    func send(_ request: AgentRequestPayload) async throws -> GatewayResult {
        requests.set(requests.current + [request])
        return reply.current
    }
}

final class FakeReminderSettings: ReminderSettings {
    let enabled = ValueStore<Bool>(false)

    func isReminderEnabled() -> Bool { enabled.current }
    func setReminderEnabled(_ value: Bool) { enabled.set(value) }
    func clear() throws { enabled.set(false) }
}

final class FakeReminderScheduler: ReminderScheduler {
    let scheduled = ValueStore<Bool>(false)

    func schedule() async throws { scheduled.set(true) }
    func cancel() async throws { scheduled.set(false) }
}

struct FakeReminderPermission: ReminderPermission {
    var granted = true
    func request() async -> Bool { granted }
}

/// A permission prompt that stays open until the test answers it, to order toggles around it.
final class GatedReminderPermission: ReminderPermission, @unchecked Sendable {
    let asked = ValueStore<Int>(0)
    private let answers: AsyncStream<Bool>
    private let answering: AsyncStream<Bool>.Continuation

    init() {
        (answers, answering) = AsyncStream.makeStream(of: Bool.self)
    }

    func request() async -> Bool {
        asked.set(asked.current + 1)
        for await granted in answers { return granted }
        return false
    }

    func answer(_ granted: Bool) { answering.yield(granted) }
}

final class FakeEraser: LocalDataEraser {
    let erasures = ValueStore<Int>(0)
    func eraseAll() async throws { erasures.set(erasures.current + 1) }
}

/// Noon of [day] in the device calendar, so `today()` is that day in any time zone.
struct FixedClock: AppClock {
    var day: LocalDate = Fixtures.day

    func now() -> Date {
        var components = DateComponents()
        components.year = day.year
        components.month = day.month
        components.day = day.day
        components.hour = 12
        return Calendar.current.date(from: components) ?? Date(timeIntervalSince1970: 0)
    }
}

struct MemoryKnowledge: KnowledgeTextSource {
    let text: String?
    func load() async -> String? { text }
}

/// Saved reports in memory, ordered like the real repository: newest report date first, then newest saved.
final class FakeMedicalReports: MedicalReportRepository {
    let store = ValueStore<[MedicalReport]>([])

    func save(_ report: MedicalReport) async throws {
        let others = try store.read().filter { $0.id != report.id }
        store.set(Self.ordered(others + [report]))
    }

    func all() async throws -> [MedicalReport] { try store.read() }

    func observeAll() -> AsyncThrowingStream<[MedicalReport], any Error> { store.observe() }

    func delete(id: String) async throws {
        store.set(try store.read().filter { $0.id != id })
    }

    private static func ordered(_ reports: [MedicalReport]) -> [MedicalReport] {
        reports.sorted { ($0.reportDate, $0.createdAtEpochMs) > ($1.reportDate, $1.createdAtEpochMs) }
    }
}

/// Answers every image with [lines], or throws [failure]. Records how many images it was given.
final class FakeTextRecognizer: TextRecognizer {
    let lines = ValueStore<[RecognizedTextLine]>([])
    let failure = ValueStore<Bool>(false)
    let calls = ValueStore<Int>(0)

    struct Failure: Error {}

    func recognize(_ image: Data) async throws -> [RecognizedTextLine] {
        calls.set(calls.current + 1)
        if failure.current { throw Failure() }
        return lines.current
    }
}

/// Every port faked, wired like the app wires the real ones.
@MainActor
final class FakeApp {
    let checkIns = FakeCheckIns()
    let profiles = FakeProfiles()
    let consents = FakeConsents()
    let plans = FakeNutritionPlans()
    let gateway = FakeGateway()
    let reminderSettings = FakeReminderSettings()
    let scheduler = FakeReminderScheduler()
    let eraser = FakeEraser()
    let clock = FixedClock()
    let reports = FakeMedicalReports()
    let recognizer = FakeTextRecognizer()
    var reminderPermission: any ReminderPermission = FakeReminderPermission()

    var dependencies: AppDependencies {
        AppDependencies(
            checkIns: checkIns,
            profiles: profiles,
            consents: consents,
            nutritionPlans: plans,
            medicalReports: reports,
            textRecognizer: recognizer,
            gateway: gateway,
            reminderSettings: reminderSettings,
            reminderScheduler: scheduler,
            reminderPermission: reminderPermission,
            eraser: eraser,
            clock: clock,
            guide: GuideLibrary(source: MemoryKnowledge(text: nil)),
            nutritionPlanLock: SerialLock(),
            versionName: "test"
        )
    }

    /// A current consent and a non-pregnant profile whose last period started [daysAgo] days before today.
    func onboard(daysAgo: Int = 3, risk: RiskFlags = RiskFlags()) {
        consents.store.set(ConsentRecord(version: SharedRules.consentVersion, acceptedAt: clock.now()))
        profiles.store.set(UserProfile(lastPeriodStart: clock.today().adding(days: -daysAgo), cycleLength: 28, periodLength: 5, risk: risk))
    }

    func store(_ record: DailyCheckIn) {
        var all = checkIns.records.current
        all[record.date] = record
        checkIns.records.set(all)
    }
}

/// A stored check-in for today with [light] and no red flag.
func safeCheckIn(_ light: TrafficLightValue, on date: LocalDate = Fixtures.day) -> DailyCheckIn {
    DailyCheckIn(
        date: date,
        checkIn: CheckInValues(painScore: light == .red ? 8 : 2, painOnset: light == .red ? .gradual : nil, energy: 3, bloating: 1, bleedingLevel: .light, symptoms: []),
        note: nil,
        trafficLight: light,
        safetyStatus: .safe,
        emergencyReasons: []
    )
}

/// Maps every element of [stream].
func mapStream<T: Sendable, U: Sendable>(_ stream: AsyncThrowingStream<T, any Error>, _ transform: @escaping @Sendable (T) -> U) -> AsyncThrowingStream<U, any Error> {
    AsyncThrowingStream { continuation in
        let task = Task {
            do {
                for try await value in stream { continuation.yield(transform(value)) }
                continuation.finish()
            } catch {
                continuation.finish(throwing: error)
            }
        }
        continuation.onTermination = { _ in task.cancel() }
    }
}

/// Lets the main actor run queued work until [condition] holds, or fails after about two seconds.
@MainActor
func waitUntil(_ message: String = "condition", file: StaticString = #filePath, line: UInt = #line, _ condition: () -> Bool) async {
    for _ in 0..<400 {
        if condition() { return }
        try? await Task.sleep(nanoseconds: 5_000_000)
    }
    XCTFail("timed out waiting for \(message)", file: file, line: line)
}

struct InjectedStorageError: Error {}
