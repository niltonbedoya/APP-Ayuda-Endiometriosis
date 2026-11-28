import Foundation
import Security

/// Owns the database key (ADR-0007): 32 random bytes generated once and kept only as a Keychain generic password.
///
/// An existing database is never given a new key silently, because that would orphan its ciphertext:
/// - the database exists but the item is missing, or holds the wrong number of bytes: `.locked` (it can never be
///   opened again; the user may start over after a confirmation);
/// - any Keychain failure (`errSecInteractionNotAllowed`, a busy daemon, …): `.temporarilyUnavailable`, never a
///   reason to erase. Ambiguous failures stay temporary, as on Android (ADR-0004).
///
/// Without a database file there is nothing to orphan: an existing item is reused (Keychain items survive an app
/// reinstall) or a corrupt one is replaced.
///
/// Stateless and `Sendable`; `EncryptedDatabase` (an actor) is its only caller besides the eraser.
struct PassphraseManager: Sendable {
    static let passphraseBytes = 32
    static let defaultAccount = "db_passphrase"

    let keychain: any KeychainStore
    let account: String
    let databaseExists: @Sendable () -> Bool
    let randomBytes: @Sendable (Int) throws -> Data

    init(
        keychain: any KeychainStore,
        account: String = PassphraseManager.defaultAccount,
        databaseExists: @escaping @Sendable () -> Bool,
        randomBytes: @escaping @Sendable (Int) throws -> Data = { try PassphraseManager.secureRandomBytes($0) }
    ) {
        self.keychain = keychain
        self.account = account
        self.databaseExists = databaseExists
        self.randomBytes = randomBytes
    }

    /// Returns the key, creating and storing it first when there is no database yet.
    func getOrCreate() throws -> Data {
        let stored: Data?
        do {
            stored = try keychain.read(account: account)
        } catch {
            throw StorageUnavailableError.temporarilyUnavailable
        }
        let databaseExists = self.databaseExists()
        if let stored {
            if stored.count == Self.passphraseBytes { return stored }
            if databaseExists { throw StorageUnavailableError.locked }
            // No database to orphan: replace the unusable item.
            do {
                try keychain.delete(account: account)
            } catch {
                throw StorageUnavailableError.temporarilyUnavailable
            }
        } else if databaseExists {
            throw StorageUnavailableError.locked
        }
        let fresh: Data
        do {
            fresh = try randomBytes(Self.passphraseBytes)
        } catch {
            throw StorageUnavailableError.temporarilyUnavailable
        }
        guard fresh.count == Self.passphraseBytes else { throw StorageUnavailableError.temporarilyUnavailable }
        do {
            try keychain.add(fresh, account: account)
        } catch {
            // Nothing was created: no database exists yet, so retrying later is safe.
            throw StorageUnavailableError.temporarilyUnavailable
        }
        return fresh
    }

    /// Erase step: removes the Keychain item. Throws if it could not be deleted.
    func wipe() throws {
        try keychain.delete(account: account)
    }

    /// `SecRandomCopyBytes` from the system CSPRNG.
    static func secureRandomBytes(_ count: Int) throws -> Data {
        var bytes = [UInt8](repeating: 0, count: count)
        let status = SecRandomCopyBytes(kSecRandomDefault, count, &bytes)
        guard status == errSecSuccess else { throw KeychainError(status: status) }
        return Data(bytes)
    }
}
