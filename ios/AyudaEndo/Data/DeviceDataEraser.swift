import Foundation

/// "Borrar todos mis datos" and "Empezar de nuevo" (ADR-0004 order, ADR-0007). Fail-safe: every step runs even
/// if an earlier one failed.
///
/// 1. The daily check-in reminder is cancelled, then every pending and delivered personal reminder notification
///    is removed (S6).
/// 2. `clearDatabase` opens the database, deletes every row and closes it, so no row survives even if deleting
///    the file fails. Best effort: a database that cannot be opened or cleared (locked, corrupt) holds only
///    unreadable ciphertext once its key is gone, so its failure is never reported and never stops the deletions.
/// 3. The database files are deleted, then the Keychain item.
/// 4. Cached files are deleted: a gynecologist PDF left by an interrupted share (P9-S5), as Android does.
/// 5. The avatar photo and its folder are deleted (S8).
/// 6. The preferences (UserDefaults) are cleared.
///
/// Only a failed removal is reported: the first one is thrown after every step ran. Cancellation always
/// propagates. Errors are never logged: their messages could name files or carry stored content (PRIV-1).
struct DeviceDataEraser: LocalDataEraser {
    let cancelReminder: @Sendable () async throws -> Void
    let cancelReminderAlerts: @Sendable () async throws -> Void
    let clearDatabase: @Sendable () async throws -> Void
    let deleteDatabaseFiles: @Sendable () throws -> Void
    let wipePassphrase: @Sendable () throws -> Void
    let deleteCachedFiles: @Sendable () throws -> Void
    let deleteAvatar: @Sendable () throws -> Void
    let clearPreferences: @Sendable () throws -> Void

    func eraseAll() async throws {
        var failures: [any Error] = []
        try await attempt(&failures) { try await cancelReminder() }
        try await attempt(&failures) { try await cancelReminderAlerts() }
        var ignored: [any Error] = []
        try await attempt(&ignored) { try await clearDatabase() }
        try await attempt(&failures) { try deleteDatabaseFiles() }
        try await attempt(&failures) { try wipePassphrase() }
        try await attempt(&failures) { try deleteCachedFiles() }
        try await attempt(&failures) { try deleteAvatar() }
        try await attempt(&failures) { try clearPreferences() }
        if let first = failures.first { throw first }
    }

    private func attempt(_ failures: inout [any Error], _ step: () async throws -> Void) async throws {
        do {
            try await step()
        } catch is CancellationError {
            throw CancellationError()
        } catch {
            failures.append(error)
        }
    }
}
