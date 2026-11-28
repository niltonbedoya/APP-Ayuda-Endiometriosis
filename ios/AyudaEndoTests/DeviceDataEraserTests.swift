@testable import AyudaEndo
import Security
import XCTest

/// P8-S4: the erase runs in Android's order and is fail-safe (ADR-0004, ADR-0007).
final class DeviceDataEraserTests: XCTestCase {
    /// Records step names in order. `@unchecked Sendable`: `steps` is only touched inside `lock.withLock`.
    private final class StepLog: @unchecked Sendable {
        private let lock = NSLock()
        private var steps: [String] = []

        func record(_ step: String) { lock.withLock { steps.append(step) } }

        var all: [String] { lock.withLock { steps } }
    }

    private struct StepFailure: Error, Equatable {
        let step: String
    }

    private func eraser(_ log: StepLog, failing: Set<String> = [], cancelling: String? = nil) -> DeviceDataEraser {
        @Sendable func step(_ name: String) throws {
            log.record(name)
            if name == cancelling { throw CancellationError() }
            if failing.contains(name) { throw StepFailure(step: name) }
        }
        return DeviceDataEraser(
            cancelReminder: { try step("cancelReminder") },
            clearDatabase: { try step("clearDatabase") },
            deleteDatabaseFiles: { try step("deleteDatabaseFiles") },
            wipePassphrase: { try step("wipePassphrase") },
            deleteCachedFiles: { try step("deleteCachedFiles") },
            clearPreferences: { try step("clearPreferences") }
        )
    }

    private let order = ["cancelReminder", "clearDatabase", "deleteDatabaseFiles", "wipePassphrase", "deleteCachedFiles", "clearPreferences"]

    func testStepsRunInAndroidOrder() async throws {
        let log = StepLog()
        try await eraser(log).eraseAll()
        XCTAssertEqual(log.all, order)
    }

    func testEveryStepRunsAndTheFirstRemovalFailureIsThrown() async {
        let log = StepLog()
        do {
            try await eraser(log, failing: ["cancelReminder", "deleteDatabaseFiles", "wipePassphrase", "deleteCachedFiles"]).eraseAll()
            XCTFail("a failed removal was not reported")
        } catch {
            XCTAssertEqual(error as? StepFailure, StepFailure(step: "cancelReminder"))
        }
        XCTAssertEqual(log.all, order)
    }

    func testAFailedClearIsBestEffortAndNotReported() async throws {
        let log = StepLog()
        try await eraser(log, failing: ["clearDatabase"]).eraseAll()
        XCTAssertEqual(log.all, order)
    }

    func testCancellationPropagatesAndStopsTheRemainingSteps() async {
        let log = StepLog()
        do {
            try await eraser(log, cancelling: "deleteDatabaseFiles").eraseAll()
            XCTFail("cancellation was swallowed")
        } catch {
            XCTAssertTrue(error is CancellationError)
        }
        XCTAssertEqual(log.all, Array(order.prefix(3)))
    }

    /// The real steps on a real database: nothing survives, and a rebuilt stack starts empty with a new key.
    func testTheRealEraseLeavesNoRowFileKeyOrPreference() async throws {
        let directory = try TemporaryDirectory()
        defer { directory.remove() }
        let suite = "ayudaendo-tests-\(UUID().uuidString)"
        let settings = UserDefaultsReminderSettings(suiteName: suite)
        settings.setReminderEnabled(true)
        let storage = TestStorage(directory: directory)
        let location = directory.location
        let database = storage.database
        let passphrases = storage.passphrases

        try await SQLiteCheckInRepository(database: database).save(Fixtures.checkIn())
        try await SQLiteNutritionPlanRepository(database: database).saveActive(XCTUnwrap(StoredNutritionPlan(validating: Fixtures.planJson)))
        try await SQLiteInstallTokenStore(database: database).save("install-token")
        try await SQLiteMedicalReportRepository(database: database).save(Fixtures.report())
        let oldKey = try XCTUnwrap(storage.keychain.item())
        // A PDF left by an interrupted share.
        let pdfs = ReportPdfFiles(directory: directory.url.appendingPathComponent("reports", isDirectory: true))
        let leftover = try pdfs.write(Data("%PDF-1.7".utf8), name: "leftover.pdf")

        let eraser = DeviceDataEraser(
            cancelReminder: {},
            clearDatabase: { try await database.clearAndClose() },
            deleteDatabaseFiles: { try location.deleteFiles() },
            wipePassphrase: { try passphrases.wipe() },
            deleteCachedFiles: { try pdfs.deleteAll() },
            clearPreferences: { try settings.clear() }
        )
        try await eraser.eraseAll()

        XCTAssertFalse(FileManager.default.fileExists(atPath: leftover.path), "no report PDF survives the erase")
        XCTAssertNoThrow(try pdfs.deleteAll(), "deleting an absent directory is not a failure")

        XCTAssertFalse(location.allFileURLs.contains { FileManager.default.fileExists(atPath: $0.path) })
        XCTAssertNil(storage.keychain.item())
        XCTAssertFalse(settings.isReminderEnabled())
        do {
            _ = try await SQLiteCheckInRepository(database: database).get(date: Fixtures.day)
            XCTFail("the erased database was reopened")
        } catch {
            XCTAssertTrue(error is DatabaseShutDownError)
        }

        let rebuilt = storage.reopened()
        let checkIn = try await SQLiteCheckInRepository(database: rebuilt.database).get(date: Fixtures.day)
        let plan = try await SQLiteNutritionPlanRepository(database: rebuilt.database).getActive()
        let token = try await SQLiteInstallTokenStore(database: rebuilt.database).get()
        let reports = try await SQLiteMedicalReportRepository(database: rebuilt.database).all()
        XCTAssertNil(checkIn)
        XCTAssertNil(plan)
        XCTAssertNil(token)
        XCTAssertEqual(reports, [])
        XCTAssertNotEqual(storage.keychain.item(), oldKey)
    }

    /// P9-S3: erase step 2 deletes the saved reports too, before the files go, so no report row survives even if
    /// deleting the file fails.
    func testClearAndCloseDeletesTheSavedReportsRows() async throws {
        let directory = try TemporaryDirectory()
        defer { directory.remove() }
        let storage = TestStorage(directory: directory)
        try await SQLiteMedicalReportRepository(database: storage.database).save(Fixtures.report())
        try await storage.database.clearAndClose()

        // Same files and key, as if deleting the file had failed: the table is there and empty.
        let reopened = storage.reopened()
        let reports = try await SQLiteMedicalReportRepository(database: reopened.database).all()
        XCTAssertEqual(reports, [])
    }

    func testClearAndCloseClosesEvenWhenTheDatabaseCannotOpen() async throws {
        let directory = try TemporaryDirectory()
        defer { directory.remove() }
        let storage = TestStorage(directory: directory)
        try await SQLiteCheckInRepository(database: storage.database).save(Fixtures.checkIn())
        storage.keychain.setItem(nil)
        let locked = storage.reopened().database
        do {
            try await locked.clearAndClose()
            XCTFail("a locked database was cleared")
        } catch {
            XCTAssertEqual(error as? StorageUnavailableError, .locked)
        }
        do {
            _ = try await locked.cipherVersion()
            XCTFail("the database was used after clearAndClose")
        } catch {
            XCTAssertTrue(error is DatabaseShutDownError)
        }
    }
}
