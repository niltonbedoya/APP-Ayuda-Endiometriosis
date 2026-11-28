import Foundation

/// The database refuses use after `clearAndClose()` (erase). The app rebuilds its object graph after an erase,
/// like Android, so a stale reference can never recreate the database with the old key.
struct DatabaseShutDownError: Error, Equatable, Sendable {}

/// The encrypted database (PRIV-1, ADR-0007). An actor owns the only `SQLiteConnection`, so every statement runs
/// serially off the main thread and the connection never crosses an isolation boundary.
///
/// The database opens lazily on first use: the passphrase is read (or created) from the Keychain, the file is
/// keyed, checked to be SQLCipher, migrated, and kept open. Failures are classified:
/// - `StorageUnavailableError` from the passphrase (`.locked` / `.temporarilyUnavailable`);
/// - a key that does not open the existing file (`SQLITE_NOTADB`) is `.locked`: the data can never be read again;
/// - a transient SQLite failure (full disk, I/O error, busy or locked file, no memory) is `.temporarilyUnavailable`,
///   and so is a full disk while preparing the directory; any other directory failure keeps its own error;
/// - anything else fails loudly with its own error (Android lets the same cases crash the gate).
///
/// Every committed write notifies `changes()` subscribers with the tables it touched; repositories build their
/// `observe…` streams on it.
actor EncryptedDatabase {
    private let location: DatabaseLocation
    private let passphrases: PassphraseManager
    private var connection: SQLiteConnection?
    private var isShutDown = false
    private var observers: [UUID: AsyncStream<Set<String>>.Continuation] = [:]

    init(location: DatabaseLocation, passphrases: PassphraseManager) {
        self.location = location
        self.passphrases = passphrases
    }

    /// Runs [body] on the open connection.
    func read<T: Sendable>(_ body: @Sendable (SQLiteConnection) throws -> T) throws -> T {
        let connection = try open()
        return try body(connection)
    }

    /// Runs [body] in one transaction, then tells observers of [tables] after the commit.
    func write<T: Sendable>(tables: Set<String>, _ body: @Sendable (SQLiteConnection) throws -> T) throws -> T {
        let connection = try open()
        let result = try connection.transaction { try body(connection) }
        notify(tables)
        return result
    }

    /// Opens the database if needed and returns the SQLCipher version (used by the launch placeholder and tests).
    func cipherVersion() throws -> String {
        let connection = try open()
        guard case let .text(version) = try connection.scalar("PRAGMA cipher_version") else { return "" }
        return version
    }

    /// A stream of table-name sets, one element per committed write. Ends when the database shuts down.
    func changes() -> AsyncStream<Set<String>> {
        let (stream, continuation) = AsyncStream.makeStream(of: Set<String>.self)
        if isShutDown {
            continuation.finish()
            return stream
        }
        let id = UUID()
        observers[id] = continuation
        continuation.onTermination = { [weak self] _ in
            Task { await self?.removeObserver(id) }
        }
        return stream
    }

    /// Erase step 2 (ADR-0004 order): opens the database if it can, deletes every row in one transaction, then
    /// closes it and refuses further use, even when opening or clearing failed. The caller treats a failure here as
    /// best effort: once its key is gone, a database that could not be cleared is only unreadable ciphertext.
    func clearAndClose() throws {
        defer { shutDown() }
        let connection = try open()
        try connection.transaction {
            for table in DatabaseSchema.tables {
                try connection.run("DELETE FROM `\(table)`")
            }
        }
        notify(Set(DatabaseSchema.tables))
    }

    private func open() throws -> SQLiteConnection {
        if isShutDown { throw DatabaseShutDownError() }
        if let connection, connection.isOpen { return connection }
        let key = try passphrases.getOrCreate()
        do {
            try location.prepareDirectory()
        } catch let error as CocoaError where error.code == .fileWriteOutOfSpace {
            // A full disk passes; any other failure (a file in the way, a bad container) keeps its own error.
            throw StorageUnavailableError.temporarilyUnavailable
        }
        let opened: SQLiteConnection
        do {
            opened = try SQLiteConnection(path: location.databaseURL.path, key: key)
        } catch let error as SQLiteError where error.isNotADatabase {
            throw StorageUnavailableError.locked
        } catch let error as SQLiteError where error.isTransient {
            throw StorageUnavailableError.temporarilyUnavailable
        }
        location.protectFiles()
        do {
            try DatabaseSchema.migrate(opened)
        } catch {
            opened.close()
            if let sqlite = error as? SQLiteError, sqlite.isTransient { throw StorageUnavailableError.temporarilyUnavailable }
            throw error
        }
        connection = opened
        return opened
    }

    private func shutDown() {
        connection?.close()
        connection = nil
        isShutDown = true
        for continuation in observers.values {
            continuation.finish()
        }
        observers = [:]
    }

    private func notify(_ tables: Set<String>) {
        for continuation in observers.values {
            continuation.yield(tables)
        }
    }

    private func removeObserver(_ id: UUID) {
        observers[id] = nil
    }
}

/// An observation stream for one table: yields `fetch()` at once and after each committed write to [table],
/// skipping values equal to the previous one. Cancelling the consuming task ends it.
func observeTable<T: Sendable & Equatable>(
    _ database: EncryptedDatabase,
    table: String,
    fetch: @escaping @Sendable () async throws -> T
) -> AsyncThrowingStream<T, any Error> {
    AsyncThrowingStream<T, any Error> { continuation in
        let task = Task {
            do {
                // Subscribe before the first read so no write between the two is missed.
                let changes = await database.changes()
                var last = try await fetch()
                continuation.yield(last)
                for await tables in changes where tables.contains(table) {
                    let next = try await fetch()
                    if next != last {
                        continuation.yield(next)
                        last = next
                    }
                }
                continuation.finish()
            } catch {
                continuation.finish(throwing: error)
            }
        }
        continuation.onTermination = { _ in task.cancel() }
    }
}
