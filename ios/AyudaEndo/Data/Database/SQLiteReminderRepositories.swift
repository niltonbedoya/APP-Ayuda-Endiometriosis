import Foundation

// The personal reminders and their log (S2, S3) over `EncryptedDatabase` (PRIV-1), schema step 8. Times and days are
// stored as comma-separated integers, the alert as its `AlertOffset` entry name. Rows are never logged: a name is user
// content.

struct SQLiteReminderRepository: PersonalReminderRepository {
    static let table = "reminders"
    private static let columns = "id, name, times, days, alert_offset"

    let database: EncryptedDatabase

    func all() async throws -> [ReminderValue] {
        try await database.read { connection in
            try connection.query("SELECT \(Self.columns) FROM reminders ORDER BY position, id", row: Self.decode)
        }
    }

    func get(id: String) async throws -> ReminderValue? {
        try await database.read { connection in
            try connection.query("SELECT \(Self.columns) FROM reminders WHERE id = ?", [.text(id)], row: Self.decode).first
        }
    }

    func observeAll() -> AsyncThrowingStream<[ReminderValue], any Error> {
        observeTable(database, table: Self.table) { try await self.all() }
    }

    func save(_ reminder: ReminderValue) async throws {
        let bindings: [SQLiteValue] = [
            .text(reminder.id),
            .text(reminder.name),
            .text(Self.joined(reminder.times)),
            .text(Self.joined(reminder.days)),
            .text(reminder.alertOffset.rawValue),
        ]
        try await database.write(tables: [Self.table]) { connection in
            // A new reminder goes last; an edited one keeps its position.
            try connection.run(
                "INSERT INTO reminders (id, name, times, days, alert_offset, position) "
                    + "VALUES (?, ?, ?, ?, ?, (SELECT COALESCE(MAX(position), 0) + 1 FROM reminders)) "
                    + "ON CONFLICT(id) DO UPDATE SET name = excluded.name, times = excluded.times, days = excluded.days, "
                    + "alert_offset = excluded.alert_offset",
                bindings
            )
        }
    }

    func delete(id: String) async throws {
        try await database.write(tables: [Self.table]) { connection in
            try connection.run("DELETE FROM reminders WHERE id = ?", [.text(id)])
        }
    }

    static func joined(_ values: [Int]) -> String {
        values.map(String.init).joined(separator: ",")
    }

    /// Strict: every part must be an integer, so a damaged row fails instead of losing a time or a day.
    static func split(_ text: String) -> [Int]? {
        if text.isEmpty { return [] }
        let parts = text.split(separator: ",", omittingEmptySubsequences: false).map { Int($0) }
        guard parts.allSatisfy({ $0 != nil }) else { return nil }
        return parts.compactMap { $0 }
    }

    private static func decode(_ row: SQLiteRow) throws -> ReminderValue {
        guard let id = row.text(0), let name = row.text(1),
              let times = row.text(2).flatMap(split), let days = row.text(3).flatMap(split),
              let alert = row.text(4).flatMap(AlertOffsetValue.init(rawValue:)) else { throw CorruptRowError(table: table) }
        return ReminderValue(id: id, name: name, times: times, days: days, alertOffset: alert)
    }
}

struct SQLiteReminderLogRepository: ReminderLogRepository {
    static let table = "reminder_log"
    private static let columns = "occurrence_key, reminder_id, name, scheduled_day, scheduled_minute, marked_day, marked_minute"

    let database: EncryptedDatabase

    func mark(_ entry: ReminderLogValue) async throws -> Bool {
        let bindings: [SQLiteValue] = [
            .text(entry.key),
            .text(entry.reminderId),
            .text(entry.name),
            .integer(Int64(entry.scheduledDay)),
            .integer(Int64(entry.scheduledMinute)),
            .integer(Int64(entry.markedDay)),
            .integer(Int64(entry.markedMinute)),
        ]
        return try await database.write(tables: [Self.table]) { connection in
            // The unique occurrence key keeps the first entry: a second "Hecho" changes nothing.
            try connection.run("INSERT OR IGNORE INTO reminder_log (\(Self.columns)) VALUES (?, ?, ?, ?, ?, ?, ?)", bindings)
            guard case let .integer(changes) = try connection.scalar("SELECT changes()") else { return false }
            return changes > 0
        }
    }

    func undo(key: String, today: Int) async throws {
        try await database.write(tables: [Self.table]) { connection in
            try connection.run(
                "DELETE FROM reminder_log WHERE occurrence_key = ? AND scheduled_day = ?",
                [.text(key), .integer(Int64(today))]
            )
        }
    }

    func entries(scheduledFrom from: Int, to: Int) async throws -> [ReminderLogValue] {
        let bounds: [SQLiteValue] = [.integer(Int64(from)), .integer(Int64(to))]
        return try await database.read { connection in
            try connection.query(
                "SELECT \(Self.columns) FROM reminder_log WHERE scheduled_day BETWEEN ? AND ? "
                    + "ORDER BY scheduled_day, scheduled_minute, occurrence_key",
                bounds,
                row: Self.decode
            )
        }
    }

    func observeEntries(scheduledFrom from: Int, to: Int) -> AsyncThrowingStream<[ReminderLogValue], any Error> {
        observeTable(database, table: Self.table) { try await self.entries(scheduledFrom: from, to: to) }
    }

    private static func decode(_ row: SQLiteRow) throws -> ReminderLogValue {
        guard let key = row.text(0), let reminderId = row.text(1), let name = row.text(2) else {
            throw CorruptRowError(table: table)
        }
        return ReminderLogValue(
            reminderId: reminderId,
            name: name,
            scheduledDay: Int(row.int(3)),
            scheduledMinute: Int(row.int(4)),
            markedDay: Int(row.int(5)),
            markedMinute: Int(row.int(6)),
            key: key
        )
    }
}
