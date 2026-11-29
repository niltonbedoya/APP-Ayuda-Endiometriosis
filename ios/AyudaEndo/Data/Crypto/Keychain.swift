import Foundation
import Security

/// A failed Keychain call, with its `OSStatus` (for example `errSecInteractionNotAllowed` before the first unlock).
struct KeychainError: Error, Equatable, Sendable {
    let status: OSStatus
}

/// The few generic-password operations the passphrase needs. Tests use an in-memory fake.
protocol KeychainStore: Sendable {
    /// The stored bytes, or `nil` when there is no item (`errSecItemNotFound`). Any other failure throws.
    func read(account: String) throws -> Data?

    /// Adds a new item; fails (`errSecDuplicateItem`) if one exists.
    func add(_ data: Data, account: String) throws

    /// Deletes the item. A missing item is not a failure.
    func delete(account: String) throws
}

/// The system Keychain. Items are `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` and never synchronizable, so
/// they never reach iCloud Keychain, a backup or another device (ADR-0007).
struct SystemKeychain: KeychainStore {
    let service: String

    init(service: String = "com.servicesnba.marea.database") {
        self.service = service
    }

    func read(account: String) throws -> Data? {
        var query = baseQuery(account: account)
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: CFTypeRef?
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        switch status {
        case errSecSuccess:
            guard let data = result as? Data else { throw KeychainError(status: errSecDecode) }
            return data
        case errSecItemNotFound:
            return nil
        default:
            throw KeychainError(status: status)
        }
    }

    func add(_ data: Data, account: String) throws {
        var attributes = baseQuery(account: account)
        attributes[kSecValueData as String] = data
        attributes[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        let status = SecItemAdd(attributes as CFDictionary, nil)
        guard status == errSecSuccess else { throw KeychainError(status: status) }
    }

    func delete(account: String) throws {
        let status = SecItemDelete(baseQuery(account: account) as CFDictionary)
        guard status == errSecSuccess || status == errSecItemNotFound else { throw KeychainError(status: status) }
    }

    private func baseQuery(account: String) -> [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecAttrSynchronizable as String: false,
        ]
    }
}
