@testable import AyudaEndo
import Foundation
import Security

/// A unique directory under the system temporary directory, removed by `remove()` (call it in `tearDown`).
struct TemporaryDirectory {
    let url: URL

    init() throws {
        url = FileManager.default.temporaryDirectory
            .appendingPathComponent("ayudaendo-tests-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
    }

    var location: DatabaseLocation { DatabaseLocation(directory: url.appendingPathComponent("Database", isDirectory: true)) }

    func remove() {
        try? FileManager.default.removeItem(at: url)
    }
}

/// In-memory `KeychainStore` with failure injection.
/// `@unchecked Sendable`: every mutable property is read and written only inside `lock.withLock`.
final class InMemoryKeychain: KeychainStore, @unchecked Sendable {
    private let lock = NSLock()
    private var items: [String: Data] = [:]
    private var readStatus: OSStatus?
    private var addStatus: OSStatus?
    private var deleteStatus: OSStatus?

    func read(account: String) throws -> Data? {
        try lock.withLock {
            if let readStatus { throw KeychainError(status: readStatus) }
            return items[account]
        }
    }

    func add(_ data: Data, account: String) throws {
        try lock.withLock {
            if let addStatus { throw KeychainError(status: addStatus) }
            if items[account] != nil { throw KeychainError(status: errSecDuplicateItem) }
            items[account] = data
        }
    }

    func delete(account: String) throws {
        try lock.withLock {
            if let deleteStatus { throw KeychainError(status: deleteStatus) }
            items[account] = nil
        }
    }

    func item(_ account: String = PassphraseManager.defaultAccount) -> Data? {
        lock.withLock { items[account] }
    }

    func setItem(_ data: Data?, account: String = PassphraseManager.defaultAccount) {
        lock.withLock { items[account] = data }
    }

    func failReads(with status: OSStatus?) { lock.withLock { readStatus = status } }

    func failAdds(with status: OSStatus?) { lock.withLock { addStatus = status } }

    func failDeletes(with status: OSStatus?) { lock.withLock { deleteStatus = status } }
}

/// In-memory install token store with an optional injected failure.
actor MemoryTokenStore: InstallTokenStore {
    private(set) var token: String?
    private var failing = false

    init(token: String? = nil) {
        self.token = token
    }

    struct Failure: Error {}

    func fail(_ failing: Bool) { self.failing = failing }

    func get() async throws -> String? {
        if failing { throw Failure() }
        return token
    }

    func save(_ token: String) async throws {
        if failing { throw Failure() }
        self.token = token
    }

    func clear() async throws {
        if failing { throw Failure() }
        token = nil
    }
}

/// Builds a `DataContainer`-like stack on a temporary directory and an in-memory Keychain.
struct TestStorage {
    let directory: TemporaryDirectory
    let keychain: InMemoryKeychain
    let passphrases: PassphraseManager
    let database: EncryptedDatabase

    init(directory: TemporaryDirectory, keychain: InMemoryKeychain = InMemoryKeychain()) {
        self.directory = directory
        self.keychain = keychain
        let location = directory.location
        passphrases = PassphraseManager(keychain: keychain, databaseExists: { location.databaseExists })
        database = EncryptedDatabase(location: location, passphrases: passphrases)
    }

    /// A second database object on the same files and Keychain, as after an app relaunch.
    func reopened() -> TestStorage { TestStorage(directory: directory, keychain: keychain) }
}

enum Fixtures {
    static let day = LocalDate(year: 2026, month: 11, day: 28)!

    /// Synthetic check-in (no real health data).
    static func checkIn(
        on date: LocalDate = Fixtures.day,
        pain: Int = 3,
        symptoms: Set<SymptomValue> = [.syncope, .fever],
        reasons: [EmergencyReasonValue] = [.syncope, .fever],
        note: String? = "nota sintética"
    ) -> DailyCheckIn {
        DailyCheckIn(
            date: date,
            checkIn: CheckInValues(
                painScore: pain,
                painOnset: .gradual,
                energy: 4,
                bloating: 1,
                bleedingLevel: .veryHeavy,
                symptoms: symptoms
            ),
            note: note,
            trafficLight: .red,
            safetyStatus: .emergencyRedirect,
            emergencyReasons: reasons
        )
    }

    /// Synthetic saved report (no real report text).
    static func report(
        id: String = "report-1",
        title: String = "Ecografía de control",
        on date: LocalDate = Fixtures.day,
        text: String = "Texto sintético del informe",
        createdAt: Int64 = 1_790_000_000_000
    ) -> MedicalReport {
        MedicalReport(id: id, title: title, reportDate: date, recognizedText: text, createdAtEpochMs: createdAt)
    }

    static let safeEvaluation = #"{"status":"SAFE","alert_level":"INFO","emergency_reasons":[],"warning_reasons":[],"required_disclaimers":["GENERAL_NOT_MEDICAL_ADVICE"]}"#

    static let emergencyEvaluation = #"{"status":"EMERGENCY_REDIRECT","alert_level":"CRITICAL","emergency_reasons":["FEVER"],"warning_reasons":[],"required_disclaimers":["GENERAL_NOT_MEDICAL_ADVICE"]}"#

    /// A valid `EMERGENCY_REDIRECT` envelope for [type] (same shape as `AgentSamples.EMERGENCY_RESPONSE`).
    static func emergencyResponse(_ type: AgentRequestKind) -> String {
        #"{"outcome":"EMERGENCY_REDIRECT","request_type":""# + type.rawValue + #"","safety":"# + emergencyEvaluation
            + #","notice":{"code":"EMERGENCY_REDIRECT","message":"Llama al 112 o acude a urgencias ahora."}}"#
    }

    /// Breaks the contract: COMPLETED without result, audit, provider or model.
    static func completedWithoutResult(_ type: AgentRequestKind) -> String {
        #"{"outcome":"COMPLETED","request_type":""# + type.rawValue + #"","safety":"# + safeEvaluation + "}"
    }

    /// A minimal valid weekly plan JSON (synthetic menu).
    static let planJson = #"{"days":[{"day_index":1,"enabled":true,"meals":[{"name":"Crema de calabaza","ingredients":[{"name":"Calabaza","quantity":500.0,"unit":"g","category":"PRODUCE"}],"microbiota_tags":["fibra"],"digestive_tags":{"gluten":false,"dairy_casein":false,"histamine":"LOW","legumes_lectins":false,"fodmap":"LOW"}}]}],"grocery_list":[],"seasonality_notes":[]}"#
}
