import Foundation
import SQLCipher

// Thin binding over the SQLCipher C API (ADR-0007): open, key, execute, prepared statements with typed binds and
// columns, transactions, close. Not thread-safe on its own: `EncryptedDatabase` (an actor) owns the only instance.
// Error messages come from `sqlite3_errmsg`, which never contains bound values; they are still never logged.

/// A value bound to, or read from, a statement.
enum SQLiteValue: Sendable, Equatable {
    case null
    case integer(Int64)
    case real(Double)
    case text(String)
    case blob(Data)
}

struct SQLiteError: Error, Equatable, Sendable {
    /// The SQLite result code (`SQLITE_NOTADB`, …) or one of the wrapper codes below.
    let code: Int32
    let message: String

    /// Linked against a SQLite without SQLCipher (`PRAGMA cipher_version` is empty): never store data then.
    static let notSQLCipherCode: Int32 = -1
    /// A statement was used after its connection closed.
    static let closedCode: Int32 = -2

    /// The file is not a database under this key: a wrong key, or a corrupt or plaintext file.
    var isNotADatabase: Bool { code == SQLITE_NOTADB }

    /// A failure that can pass by itself (a full disk, an I/O error, a busy or locked file, no memory): storage is
    /// TEMPORARILY unavailable, never a reason to erase. Extended codes are matched by their primary code.
    /// `SQLITE_CANTOPEN` is not transient: it also means a bad path or a read-only volume, which never pass. The one
    /// passing cause on iOS, a file still protected before the first unlock, never reaches the open: the Keychain
    /// passphrase (AfterFirstUnlock, the same window as the file's protection class) is read first and fails then
    /// with `errSecInteractionNotAllowed`, which is already TEMPORARY.
    var isTransient: Bool {
        [SQLITE_FULL, SQLITE_IOERR, SQLITE_BUSY, SQLITE_LOCKED, SQLITE_NOMEM].contains(code & 0xFF)
    }
}

/// `SQLITE_TRANSIENT`: SQLite copies bound text and blobs before the call returns. The C macro is not imported.
private var sqliteTransient: sqlite3_destructor_type {
    unsafeBitCast(-1, to: sqlite3_destructor_type.self)
}

final class SQLiteConnection {
    private var handle: OpaquePointer?

    /// Opens (creating if needed) the database at [path] and keys it with the raw 32-byte [key].
    /// Fails with `SQLiteError.notSQLCipherCode` if SQLCipher is not the linked SQLite, and with `SQLITE_NOTADB`
    /// when the key does not open an existing file.
    init(path: String, key: Data) throws {
        var db: OpaquePointer?
        let flags = SQLITE_OPEN_READWRITE | SQLITE_OPEN_CREATE | SQLITE_OPEN_FULLMUTEX
        let rc = sqlite3_open_v2(path, &db, flags, nil)
        guard rc == SQLITE_OK, let db else {
            let message = db.map { String(cString: sqlite3_errmsg($0)) } ?? "cannot open database"
            sqlite3_close_v2(db)
            throw SQLiteError(code: rc, message: message)
        }
        handle = db
        do {
            try applyKey(key)
            // A build that accidentally links the system SQLite would silently ignore `PRAGMA key`.
            let cipherVersion = try scalar("PRAGMA cipher_version")
            guard case let .text(version) = cipherVersion, !version.isEmpty else {
                throw SQLiteError(code: SQLiteError.notSQLCipherCode, message: "SQLCipher is not linked")
            }
            // Reading the schema is the first access that needs the key: a wrong key fails here with SQLITE_NOTADB.
            _ = try scalar("SELECT count(*) FROM sqlite_master")
        } catch {
            close()
            throw error
        }
    }

    deinit {
        close()
    }

    var isOpen: Bool { handle != nil }

    /// Closes the connection; later calls fail. Safe to call more than once.
    func close() {
        guard let db = handle else { return }
        handle = nil
        sqlite3_close_v2(db)
    }

    /// Runs one or more statements without bindings or results (schema changes, PRAGMAs, transaction control).
    func execute(_ sql: String) throws {
        let db = try openHandle()
        var errorMessage: UnsafeMutablePointer<CChar>?
        let rc = sqlite3_exec(db, sql, nil, nil, &errorMessage)
        let message = errorMessage.map { String(cString: $0) } ?? ""
        sqlite3_free(errorMessage)
        guard rc == SQLITE_OK else { throw SQLiteError(code: rc, message: message) }
    }

    func prepare(_ sql: String) throws -> SQLiteStatement {
        let db = try openHandle()
        var statement: OpaquePointer?
        let rc = sqlite3_prepare_v2(db, sql, -1, &statement, nil)
        guard rc == SQLITE_OK, let statement else {
            sqlite3_finalize(statement)
            throw makeError(rc)
        }
        return SQLiteStatement(connection: self, statement: statement)
    }

    /// Runs a statement that returns no rows (INSERT, UPDATE, DELETE).
    func run(_ sql: String, _ bindings: [SQLiteValue] = []) throws {
        let statement = try prepare(sql)
        try statement.bind(bindings)
        while try statement.step() {}
    }

    /// Runs a query and maps every row.
    func query<T>(_ sql: String, _ bindings: [SQLiteValue] = [], row map: (SQLiteRow) throws -> T) throws -> [T] {
        let statement = try prepare(sql)
        try statement.bind(bindings)
        var rows: [T] = []
        while try statement.step() {
            rows.append(try map(SQLiteRow(statement: statement)))
        }
        return rows
    }

    /// The first column of the first row, or `.null` when there is no row.
    func scalar(_ sql: String, _ bindings: [SQLiteValue] = []) throws -> SQLiteValue {
        try query(sql, bindings) { $0.value(0) }.first ?? .null
    }

    /// Runs [body] in one immediate transaction: committed if it returns, rolled back if it throws.
    func transaction<T>(_ body: () throws -> T) throws -> T {
        try execute("BEGIN IMMEDIATE")
        do {
            let result = try body()
            try execute("COMMIT")
            return result
        } catch {
            try? execute("ROLLBACK")
            throw error
        }
    }

    /// `PRAGMA user_version`, the schema version the migrations are keyed on.
    func userVersion() throws -> Int {
        guard case let .integer(version) = try scalar("PRAGMA user_version") else { return 0 }
        return Int(version)
    }

    func setUserVersion(_ version: Int) throws {
        // PRAGMA does not accept bindings; the value is an Int, never user text.
        try execute("PRAGMA user_version = \(version)")
    }

    fileprivate func openHandle() throws -> OpaquePointer {
        guard let db = handle else { throw SQLiteError(code: SQLiteError.closedCode, message: "connection is closed") }
        return db
    }

    fileprivate func makeError(_ rc: Int32) -> SQLiteError {
        let message = handle.map { String(cString: sqlite3_errmsg($0)) } ?? ""
        return SQLiteError(code: rc, message: message)
    }

    /// Raw-key form (`x'…'`, 64 hex digits): SQLCipher uses the 32 random bytes as the key without a KDF.
    private func applyKey(_ key: Data) throws {
        guard key.count == 32 else { throw SQLiteError(code: SQLITE_MISUSE, message: "the key must be 32 bytes") }
        let hex = key.map { String(format: "%02x", $0) }.joined()
        try execute("PRAGMA key = \"x'\(hex)'\"")
    }
}

/// A prepared statement, finalized when released.
final class SQLiteStatement {
    private let connection: SQLiteConnection
    fileprivate let statement: OpaquePointer

    fileprivate init(connection: SQLiteConnection, statement: OpaquePointer) {
        self.connection = connection
        self.statement = statement
    }

    deinit {
        sqlite3_finalize(statement)
    }

    /// Binds [values] to parameters 1…n.
    func bind(_ values: [SQLiteValue]) throws {
        for (offset, value) in values.enumerated() {
            try bind(value, at: Int32(offset + 1))
        }
    }

    func bind(_ value: SQLiteValue, at index: Int32) throws {
        let rc: Int32
        switch value {
        case .null:
            rc = sqlite3_bind_null(statement, index)
        case let .integer(number):
            rc = sqlite3_bind_int64(statement, index, number)
        case let .real(number):
            rc = sqlite3_bind_double(statement, index, number)
        case let .text(text):
            rc = sqlite3_bind_text(statement, index, text, -1, sqliteTransient)
        case let .blob(data):
            if data.isEmpty {
                rc = sqlite3_bind_zeroblob(statement, index, 0)
            } else {
                rc = data.withUnsafeBytes { bytes in
                    sqlite3_bind_blob(statement, index, bytes.baseAddress, Int32(bytes.count), sqliteTransient)
                }
            }
        }
        guard rc == SQLITE_OK else { throw connection.makeError(rc) }
    }

    /// Advances to the next row: `true` while a row is available, `false` when done.
    func step() throws -> Bool {
        _ = try connection.openHandle()
        let rc = sqlite3_step(statement)
        switch rc {
        case SQLITE_ROW: return true
        case SQLITE_DONE: return false
        default: throw connection.makeError(rc)
        }
    }
}

/// The current row of a statement; valid only inside the `query` row closure.
struct SQLiteRow {
    fileprivate let statement: SQLiteStatement

    func isNull(_ column: Int32) -> Bool {
        sqlite3_column_type(statement.statement, column) == SQLITE_NULL
    }

    func int(_ column: Int32) -> Int64 {
        sqlite3_column_int64(statement.statement, column)
    }

    func double(_ column: Int32) -> Double {
        sqlite3_column_double(statement.statement, column)
    }

    func text(_ column: Int32) -> String? {
        guard let bytes = sqlite3_column_text(statement.statement, column) else { return nil }
        return String(cString: bytes)
    }

    func blob(_ column: Int32) -> Data? {
        guard let bytes = sqlite3_column_blob(statement.statement, column) else { return isNull(column) ? nil : Data() }
        return Data(bytes: bytes, count: Int(sqlite3_column_bytes(statement.statement, column)))
    }

    func value(_ column: Int32) -> SQLiteValue {
        switch sqlite3_column_type(statement.statement, column) {
        case SQLITE_INTEGER: return .integer(int(column))
        case SQLITE_FLOAT: return .real(double(column))
        case SQLITE_TEXT: return text(column).map(SQLiteValue.text) ?? .null
        case SQLITE_BLOB: return .blob(blob(column) ?? Data())
        default: return .null
        }
    }
}
