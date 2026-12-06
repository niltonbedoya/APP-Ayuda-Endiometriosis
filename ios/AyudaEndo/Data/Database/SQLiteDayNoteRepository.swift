import Foundation

// The day notes (S4) over `EncryptedDatabase` (PRIV-1), schema step 9: one row per ISO local date, like `check_ins`.
// A note is user content: rows are never logged.

struct SQLiteDayNoteRepository: DayNoteRepository {
    static let table = "day_notes"

    let database: EncryptedDatabase
    /// The epoch milliseconds written as `updated_at`; tests pass a fixed one.
    let nowMilliseconds: @Sendable () -> Int64

    init(
        database: EncryptedDatabase,
        nowMilliseconds: @escaping @Sendable () -> Int64 = { Int64(Date().timeIntervalSince1970 * 1000) }
    ) {
        self.database = database
        self.nowMilliseconds = nowMilliseconds
    }

    func get(date: LocalDate) async throws -> String? {
        let iso = date.iso
        return try await database.read { connection in
            let rows: [String] = try connection.query("SELECT text FROM day_notes WHERE date = ?", [.text(iso)], row: Self.decode)
            return rows.first
        }
    }

    func observe(date: LocalDate) -> AsyncThrowingStream<String?, any Error> {
        observeTable(database, table: Self.table) { try await self.get(date: date) }
    }

    func save(date: LocalDate, text: String) async throws {
        let bindings: [SQLiteValue] = [.text(date.iso), .text(text), .integer(nowMilliseconds())]
        try await database.write(tables: [Self.table]) { connection in
            try connection.run("INSERT OR REPLACE INTO day_notes (date, text, updated_at) VALUES (?, ?, ?)", bindings)
        }
    }

    func delete(date: LocalDate) async throws {
        let iso = date.iso
        try await database.write(tables: [Self.table]) { connection in
            try connection.run("DELETE FROM day_notes WHERE date = ?", [.text(iso)])
        }
    }

    private static func decode(_ row: SQLiteRow) throws -> String {
        guard let text = row.text(0) else { throw CorruptRowError(table: table) }
        return text
    }
}
