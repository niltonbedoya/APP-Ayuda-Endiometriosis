@testable import AyudaEndo
import XCTest

/// S4 (PRIV-1): the day notes on a real SQLCipher database, schema step 9: one note per ISO local date.
final class DayNoteRepositoryTests: XCTestCase {
    private var directory: TemporaryDirectory!
    private let day = LocalDate(year: 2026, month: 11, day: 28)!

    override func setUpWithError() throws {
        directory = try TemporaryDirectory()
    }

    override func tearDown() {
        directory.remove()
    }

    private func repository(_ storage: TestStorage, now: Int64 = 7000) -> SQLiteDayNoteRepository {
        SQLiteDayNoteRepository(database: storage.database, nowMilliseconds: { now })
    }

    // MARK: Migration

    func testAVersion8DatabaseGainsAnEmptyDayNotesTableAndKeepsEveryRow() throws {
        let location = directory.location
        try location.prepareDirectory()
        let key = Data(repeating: 5, count: 32)
        do {
            let connection = try SQLiteConnection(path: location.databaseURL.path, key: key)
            for statement in DatabaseSchema.steps.prefix(8).flatMap({ $0 }) {
                try connection.execute(statement)
            }
            try connection.setUserVersion(8)
            try connection.run("INSERT INTO check_ins VALUES ('2026-11-20', 2, 4, 1, 'LIGHT', 'nota', 'GREEN')")
            try connection.run("INSERT INTO profile VALUES (0, '2026-11-06', 29, 6)")
            try connection.run("INSERT INTO consent (id, version, accepted_at_epoch_ms) VALUES (0, 5, 99)")
            try connection.run("INSERT INTO install_token (id, token) VALUES (0, 'token-v8')")
            try connection.run("INSERT INTO reminders VALUES ('r1', 'Paseo', '510', '1,3', 'MIN_5', 1)")
            connection.close()
        }
        let connection = try SQLiteConnection(path: location.databaseURL.path, key: key)
        defer { connection.close() }
        try DatabaseSchema.migrate(connection)

        XCTAssertEqual(try connection.userVersion(), 9)
        let columns: [String] = try connection.query("SELECT name, type, `notnull`, pk FROM pragma_table_info('day_notes') ORDER BY cid") { row in
            "\(row.text(0) ?? "") \(row.text(1) ?? "") \(row.int(2)) \(row.int(3))"
        }
        XCTAssertEqual(columns, ["date TEXT 1 1", "text TEXT 1 0", "updated_at INTEGER 1 0"])
        XCTAssertEqual(try connection.scalar("SELECT count(*) FROM day_notes"), .integer(0))
        XCTAssertEqual(try connection.scalar("SELECT note FROM check_ins WHERE date = '2026-11-20'"), .text("nota"))
        XCTAssertEqual(try connection.scalar("SELECT cycle_length FROM profile"), .integer(29))
        XCTAssertEqual(try connection.scalar("SELECT version FROM consent"), .integer(5))
        XCTAssertEqual(try connection.scalar("SELECT token FROM install_token"), .text("token-v8"))
        XCTAssertEqual(try connection.scalar("SELECT name FROM reminders WHERE id = 'r1'"), .text("Paseo"))
    }

    // MARK: Notes

    func testADayWithoutANoteReadsNil() async throws {
        let note = try await repository(TestStorage(directory: directory)).get(date: day)
        XCTAssertNil(note)
    }

    func testANoteRoundTripsItsTextAndTheUpdateTime() async throws {
        let storage = TestStorage(directory: directory)
        let text = "Primera línea\nSegunda 🌿"
        try await repository(storage).save(date: day, text: text)

        let stored = try await repository(storage).get(date: day)
        XCTAssertEqual(stored, text)
        let updated: Int64? = try await storage.database.read { connection in
            if case let .integer(value) = try connection.scalar("SELECT updated_at FROM day_notes") { return value }
            return nil
        }
        XCTAssertEqual(updated, 7000)
    }

    func testSavingAgainEditsTheSameDaysNoteInsteadOfAddingAnother() async throws {
        let storage = TestStorage(directory: directory)
        let notes = repository(storage)
        try await notes.save(date: day, text: "antes")
        try await notes.save(date: day, text: "después")

        let stored = try await notes.get(date: day)
        XCTAssertEqual(stored, "después")
        let count: SQLiteValue = try await storage.database.read { try $0.scalar("SELECT count(*) FROM day_notes") }
        XCTAssertEqual(count, .integer(1))
    }

    func testEachDateKeepsItsOwnNoteAndDeletingRemovesOnlyThatDay() async throws {
        let notes = repository(TestStorage(directory: directory))
        try await notes.save(date: day, text: "hoy")
        try await notes.save(date: day.adding(days: 1), text: "mañana")

        try await notes.delete(date: day)

        let deleted = try await notes.get(date: day)
        let kept = try await notes.get(date: day.adding(days: 1))
        XCTAssertNil(deleted)
        XCTAssertEqual(kept, "mañana")
    }

    func testObservingADayFollowsEveryChange() async throws {
        let notes = repository(TestStorage(directory: directory))
        var iterator = notes.observe(date: day).makeAsyncIterator()

        let empty = try await iterator.next()
        XCTAssertEqual(empty, .some(nil))
        try await notes.save(date: day, text: "uno")
        let first = try await iterator.next()
        XCTAssertEqual(first, "uno")
        try await notes.save(date: day, text: "dos")
        let second = try await iterator.next()
        XCTAssertEqual(second, "dos")
        try await notes.delete(date: day)
        let deleted = try await iterator.next()
        XCTAssertEqual(deleted, .some(nil))
    }

    // MARK: Erase (S4)

    func testClearAndCloseEmptiesTheDayNotes() async throws {
        let storage = TestStorage(directory: directory)
        try await repository(storage).save(date: day, text: "nota sintética")

        try await storage.database.clearAndClose()

        let remaining = try await repository(storage.reopened()).get(date: day)
        XCTAssertNil(remaining)
    }
}
