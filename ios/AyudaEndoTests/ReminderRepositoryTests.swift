@testable import AyudaEndo
import XCTest

/// S2, S3, S6 (PRIV-1): the personal reminders and their log on a real SQLCipher database, schema step 8.
final class ReminderRepositoryTests: XCTestCase {
    private var directory: TemporaryDirectory!

    override func setUpWithError() throws {
        directory = try TemporaryDirectory()
    }

    override func tearDown() {
        directory.remove()
    }

    private func reminder(_ id: String, _ name: String, times: [Int] = [480], days: [Int] = [1, 3], alert: AlertOffsetValue = .min10) -> ReminderValue {
        ReminderValue(id: id, name: name, times: times, days: days, alertOffset: alert)
    }

    private func entry(_ id: String, day: Int, minute: Int, name: String = "Agua", marked: Int = 485) -> ReminderLogValue {
        ReminderLogValue(reminderId: id, name: name, scheduledDay: day, scheduledMinute: minute, markedDay: day, markedMinute: marked, key: "\(id):\(day):\(minute)")
    }

    // MARK: Migration

    func testAVersion7DatabaseGainsEmptyReminderTablesAndKeepsEveryRow() throws {
        let location = directory.location
        try location.prepareDirectory()
        let key = Data(repeating: 4, count: 32)
        do {
            let connection = try SQLiteConnection(path: location.databaseURL.path, key: key)
            for statement in DatabaseSchema.steps.prefix(7).flatMap({ $0 }) {
                try connection.execute(statement)
            }
            try connection.setUserVersion(7)
            try connection.run("INSERT INTO check_ins VALUES ('2026-11-20', 2, 4, 1, 'LIGHT', 'nota', 'GREEN')")
            try connection.run("INSERT INTO profile VALUES (0, '2026-11-06', 29, 6)")
            try connection.run("INSERT INTO consent (id, version, accepted_at_epoch_ms) VALUES (0, 5, 99)")
            try connection.run("INSERT INTO install_token (id, token) VALUES (0, 'token-v7')")
            connection.close()
        }
        let connection = try SQLiteConnection(path: location.databaseURL.path, key: key)
        defer { connection.close() }
        try DatabaseSchema.migrate(connection)

        XCTAssertEqual(try connection.userVersion(), DatabaseSchema.currentVersion)
        func columns(_ table: String) throws -> [String] {
            try connection.query("SELECT name, type, `notnull`, pk FROM pragma_table_info(?) ORDER BY cid", [.text(table)]) { row in
                "\(row.text(0) ?? "") \(row.text(1) ?? "") \(row.int(2)) \(row.int(3))"
            }
        }
        XCTAssertEqual(try columns("reminders"), [
            "id TEXT 1 1", "name TEXT 1 0", "times TEXT 1 0", "days TEXT 1 0", "alert_offset TEXT 1 0", "position INTEGER 1 0",
        ])
        XCTAssertEqual(try columns("reminder_log"), [
            "occurrence_key TEXT 1 1", "reminder_id TEXT 1 0", "name TEXT 1 0", "scheduled_day INTEGER 1 0",
            "scheduled_minute INTEGER 1 0", "marked_day INTEGER 1 0", "marked_minute INTEGER 1 0",
        ])
        XCTAssertEqual(try connection.scalar("SELECT count(*) FROM reminders"), .integer(0))
        XCTAssertEqual(try connection.scalar("SELECT count(*) FROM reminder_log"), .integer(0))
        XCTAssertEqual(try connection.scalar("SELECT note FROM check_ins WHERE date = '2026-11-20'"), .text("nota"))
        XCTAssertEqual(try connection.scalar("SELECT cycle_length FROM profile"), .integer(29))
        XCTAssertEqual(try connection.scalar("SELECT version FROM consent"), .integer(5))
        XCTAssertEqual(try connection.scalar("SELECT token FROM install_token"), .text("token-v7"))
    }

    // MARK: Reminders

    func testRemindersRoundTripInCreationOrderAndAnEditKeepsItsPlace() async throws {
        let repository = SQLiteReminderRepository(database: TestStorage(directory: directory).database)
        try await repository.save(reminder("b", "Paseo", times: [540, 1260], days: [1, 2, 3, 4, 5, 6, 7], alert: .atTime))
        try await repository.save(reminder("a", "Agua con limón 🌿"))
        try await repository.save(reminder("b", "Paseo largo", times: [600], days: [6, 7], alert: .min60))

        let all = try await repository.all()
        XCTAssertEqual(all, [
            reminder("b", "Paseo largo", times: [600], days: [6, 7], alert: .min60),
            reminder("a", "Agua con limón 🌿"),
        ], "the edited reminder keeps its first place")
        let found = try await repository.get(id: "a")
        let missing = try await repository.get(id: "zzz")
        XCTAssertEqual(found, reminder("a", "Agua con limón 🌿"))
        XCTAssertNil(missing)
    }

    func testEveryAlertOffsetRoundTrips() async throws {
        let repository = SQLiteReminderRepository(database: TestStorage(directory: directory).database)
        for (index, alert) in AlertOffsetValue.allCases.enumerated() {
            try await repository.save(reminder("r\(index)", "R\(index)", alert: alert))
        }
        let alerts = try await repository.all().map(\.alertOffset)
        XCTAssertEqual(alerts, AlertOffsetValue.allCases)
    }

    func testDeletingAReminderKeepsItsLogEntries() async throws {
        let database = TestStorage(directory: directory).database
        let reminders = SQLiteReminderRepository(database: database)
        let log = SQLiteReminderLogRepository(database: database)
        try await reminders.save(reminder("a", "Agua"))
        _ = try await log.mark(entry("a", day: 20787, minute: 480))

        try await reminders.delete(id: "a")

        let remaining = try await reminders.all()
        let entries = try await log.entries(scheduledFrom: 20787, to: 20787)
        XCTAssertEqual(remaining, [])
        XCTAssertEqual(entries, [entry("a", day: 20787, minute: 480)], "past entries stay with their name snapshot")
    }

    func testADamagedTimesValueFailsInsteadOfGuessing() async throws {
        let database = TestStorage(directory: directory).database
        try await database.write(tables: [SQLiteReminderRepository.table]) { connection in
            try connection.run("INSERT INTO reminders VALUES ('x', 'Agua', '480,,9', '1', 'AT_TIME', 1)")
        }
        do {
            _ = try await SQLiteReminderRepository(database: database).all()
            XCTFail("a damaged row was read")
        } catch {
            XCTAssertEqual(error as? CorruptRowError, CorruptRowError(table: "reminders"))
        }
    }

    // MARK: Log

    func testMarkingAnOccurrenceTwiceKeepsTheFirstEntry() async throws {
        let log = SQLiteReminderLogRepository(database: TestStorage(directory: directory).database)
        let first = try await log.mark(entry("a", day: 20787, minute: 480, name: "Agua", marked: 481))
        let second = try await log.mark(entry("a", day: 20787, minute: 480, name: "Agua renombrada", marked: 500))

        XCTAssertTrue(first)
        XCTAssertFalse(second)
        let entries = try await log.entries(scheduledFrom: 20787, to: 20787)
        XCTAssertEqual(entries, [entry("a", day: 20787, minute: 480, name: "Agua", marked: 481)])
    }

    func testUndoRemovesAnEntryOnlyOnItsScheduledDay() async throws {
        let log = SQLiteReminderLogRepository(database: TestStorage(directory: directory).database)
        _ = try await log.mark(entry("a", day: 20787, minute: 480))
        _ = try await log.mark(entry("a", day: 20786, minute: 480))

        try await log.undo(key: "a:20786:480", today: 20787)
        try await log.undo(key: "a:20787:480", today: 20787)

        let entries = try await log.entries(scheduledFrom: 20780, to: 20790)
        XCTAssertEqual(entries, [entry("a", day: 20786, minute: 480)], "yesterday's entry cannot be undone today")
    }

    func testEntriesAreTheOnesScheduledInsideTheRange() async throws {
        let log = SQLiteReminderLogRepository(database: TestStorage(directory: directory).database)
        for day in [20785, 20786, 20788, 20789] {
            _ = try await log.mark(entry("a", day: day, minute: 480))
        }
        let days = try await log.entries(scheduledFrom: 20786, to: 20788).map(\.scheduledDay)
        XCTAssertEqual(days, [20786, 20788])
    }

    func testObservingTheLogYieldsAfterAMark() async throws {
        let log = SQLiteReminderLogRepository(database: TestStorage(directory: directory).database)
        var iterator = log.observeEntries(scheduledFrom: 20787, to: 20787).makeAsyncIterator()
        let empty = try await iterator.next()
        XCTAssertEqual(empty, [])
        _ = try await log.mark(entry("a", day: 20787, minute: 480))
        let marked = try await iterator.next()
        XCTAssertEqual(marked, [entry("a", day: 20787, minute: 480)])
    }

    // MARK: Erase (S6)

    func testClearAndCloseEmptiesBothReminderTables() async throws {
        let storage = TestStorage(directory: directory)
        try await SQLiteReminderRepository(database: storage.database).save(reminder("a", "Agua"))
        _ = try await SQLiteReminderLogRepository(database: storage.database).mark(entry("a", day: 20787, minute: 480))

        try await storage.database.clearAndClose()

        let reopened = storage.reopened().database
        let reminders = try await SQLiteReminderRepository(database: reopened).all()
        let entries = try await SQLiteReminderLogRepository(database: reopened).entries(scheduledFrom: 0, to: 100_000)
        XCTAssertEqual(reminders, [])
        XCTAssertEqual(entries, [])
    }
}
