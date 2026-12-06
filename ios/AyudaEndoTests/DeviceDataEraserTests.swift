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
            cancelReminderAlerts: { try step("cancelReminderAlerts") },
            clearDatabase: { try step("clearDatabase") },
            deleteDatabaseFiles: { try step("deleteDatabaseFiles") },
            wipePassphrase: { try step("wipePassphrase") },
            deleteCachedFiles: { try step("deleteCachedFiles") },
            deleteAvatar: { try step("deleteAvatar") },
            clearPreferences: { try step("clearPreferences") }
        )
    }

    private let order = ["cancelReminder", "cancelReminderAlerts", "clearDatabase", "deleteDatabaseFiles", "wipePassphrase", "deleteCachedFiles", "deleteAvatar", "clearPreferences"]

    func testStepsRunInAndroidOrder() async throws {
        let log = StepLog()
        try await eraser(log).eraseAll()
        XCTAssertEqual(log.all, order)
    }

    func testEveryStepRunsAndTheFirstRemovalFailureIsThrown() async {
        let log = StepLog()
        do {
            try await eraser(log, failing: ["cancelReminder", "cancelReminderAlerts", "deleteDatabaseFiles", "wipePassphrase", "deleteCachedFiles", "deleteAvatar"]).eraseAll()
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
        XCTAssertEqual(log.all, Array(order.prefix(4)))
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
        // S6: a personal reminder, its log entry and its notifications; the check-in reminder is cancelled on its own.
        try await SQLiteReminderRepository(database: database).save(ReminderValue(id: "r1", name: "Agua", times: [480], days: [1], alertOffset: .atTime))
        _ = try await SQLiteReminderLogRepository(database: database).mark(
            ReminderLogValue(reminderId: "r1", name: "Agua", scheduledDay: 20787, scheduledMinute: 480, markedDay: 20787, markedMinute: 481, key: "r1:20787:480")
        )
        try await SQLiteDayNoteRepository(database: database).save(date: Fixtures.day, text: "nota sintética del día")
        let center = FakeReminderCenter()
        center.pending.set(["reminder.r1:20794:480", NotificationReminderScheduler.identifier])
        center.delivered.set(["reminder.r1:20787:480"])
        let alerts = await ReminderAlertScheduler(reminders: SQLiteReminderRepository(database: database), center: center, clock: FixedClock())
        let oldKey = try XCTUnwrap(storage.keychain.item())
        // An export left by an interrupted share, and a PDF an earlier version left in its old folder.
        let legacyFolder = directory.url.appendingPathComponent("reports", isDirectory: true)
        let exports = ExportFiles(directory: directory.url.appendingPathComponent("exports", isDirectory: true), legacyDirectories: [legacyFolder])
        let leftover = try exports.write(Data("date,discomfort".utf8), name: "leftover.csv")
        try FileManager.default.createDirectory(at: legacyFolder, withIntermediateDirectories: true)
        let legacy = legacyFolder.appendingPathComponent("leftover.pdf", isDirectory: false)
        try Data("%PDF-1.7".utf8).write(to: legacy)

        let avatar = AvatarFile(directory: directory.url.appendingPathComponent("Avatar", isDirectory: true))
        XCTAssertTrue(avatar.save(AvatarTestImage.data(width: 64, height: 48)))
        XCTAssertNotNil(avatar.load())
        let eraser = DeviceDataEraser(
            cancelReminder: {},
            cancelReminderAlerts: { await alerts.cancelAll() },
            clearDatabase: { try await database.clearAndClose() },
            deleteDatabaseFiles: { try location.deleteFiles() },
            wipePassphrase: { try passphrases.wipe() },
            deleteCachedFiles: { try exports.deleteAll() },
            deleteAvatar: { try avatar.delete() },
            clearPreferences: { try settings.clear() }
        )
        try await eraser.eraseAll()

        XCTAssertFalse(FileManager.default.fileExists(atPath: leftover.path), "no export survives the erase")
        XCTAssertFalse(FileManager.default.fileExists(atPath: legacy.path), "nor a file in the old report folder")
        XCTAssertNoThrow(try exports.deleteAll(), "deleting an absent directory is not a failure")
        XCTAssertNil(avatar.load(), "the avatar photo does not survive the erase")
        XCTAssertFalse(FileManager.default.fileExists(atPath: avatar.directory.path))
        XCTAssertNoThrow(try avatar.delete(), "deleting an absent avatar is not a failure")

        XCTAssertFalse(location.allFileURLs.contains { FileManager.default.fileExists(atPath: $0.path) })
        XCTAssertNil(storage.keychain.item())
        XCTAssertFalse(settings.isReminderEnabled())
        XCTAssertEqual(center.pending.current, [NotificationReminderScheduler.identifier], "only the check-in request is left for its own step")
        XCTAssertEqual(center.delivered.current, [])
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
        let reminders = try await SQLiteReminderRepository(database: rebuilt.database).all()
        let entries = try await SQLiteReminderLogRepository(database: rebuilt.database).entries(scheduledFrom: 0, to: 100_000)
        let dayNote = try await SQLiteDayNoteRepository(database: rebuilt.database).get(date: Fixtures.day)
        XCTAssertEqual(reminders, [])
        XCTAssertEqual(entries, [])
        XCTAssertNil(dayNote, "the day notes are erased with everything else (S4)")
        XCTAssertNil(checkIn)
        XCTAssertNil(plan)
        XCTAssertNil(token)
        XCTAssertNotEqual(storage.keychain.item(), oldKey)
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
