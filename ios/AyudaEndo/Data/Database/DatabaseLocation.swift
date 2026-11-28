import Foundation

/// Where the encrypted database lives (ADR-0007): `Application Support/Database/marea.db`, protected
/// `completeUntilFirstUserAuthentication` and excluded from backups. Tests pass a temporary directory.
struct DatabaseLocation: Sendable {
    static let fileName = "marea.db"

    /// SQLite's companion files (rollback journal, WAL and shared memory); erase deletes them too.
    static let companionSuffixes = ["-journal", "-wal", "-shm"]

    let directory: URL

    var databaseURL: URL { directory.appendingPathComponent(Self.fileName, isDirectory: false) }

    var allFileURLs: [URL] {
        [databaseURL] + Self.companionSuffixes.map { directory.appendingPathComponent(Self.fileName + $0, isDirectory: false) }
    }

    /// The production location inside the app container.
    static func applicationSupport() -> DatabaseLocation {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? URL(fileURLWithPath: NSTemporaryDirectory(), isDirectory: true)
        return DatabaseLocation(directory: base.appendingPathComponent("Database", isDirectory: true))
    }

    var databaseExists: Bool {
        FileManager.default.fileExists(atPath: databaseURL.path)
    }

    /// Creates the directory with its file protection class and backup exclusion. New files inherit the
    /// directory's protection class; `protectFiles()` sets it on the files as well once they exist.
    func prepareDirectory() throws {
        let manager = FileManager.default
        try manager.createDirectory(
            at: directory,
            withIntermediateDirectories: true,
            attributes: [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication]
        )
        try Self.excludeFromBackup(directory)
    }

    /// Best effort: the directory already carries both attributes, this repeats them on the existing files.
    func protectFiles() {
        for url in allFileURLs where FileManager.default.fileExists(atPath: url.path) {
            try? FileManager.default.setAttributes(
                [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication],
                ofItemAtPath: url.path
            )
            try? Self.excludeFromBackup(url)
        }
    }

    /// Erase step 3: removes the database and its companion files. A missing file is not a failure; the first
    /// failed removal is thrown after every file was tried.
    func deleteFiles() throws {
        var firstFailure: (any Error)?
        for url in allFileURLs where FileManager.default.fileExists(atPath: url.path) {
            do {
                try FileManager.default.removeItem(at: url)
            } catch {
                if firstFailure == nil { firstFailure = error }
            }
        }
        if let firstFailure { throw firstFailure }
    }

    private static func excludeFromBackup(_ url: URL) throws {
        var target = url
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try target.setResourceValues(values)
    }
}
