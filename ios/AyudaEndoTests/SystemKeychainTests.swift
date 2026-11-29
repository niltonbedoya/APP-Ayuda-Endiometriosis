@testable import AyudaEndo
import Security
import XCTest

/// P8-S4 / ADR-0007: the real Keychain on the simulator, under a service of its own so the app's item is untouched.
final class SystemKeychainTests: XCTestCase {
    private var keychain: SystemKeychain!
    private let account = "test"
    private var available = false

    override func setUpWithError() throws {
        keychain = SystemKeychain(service: "com.servicesnba.marea.tests.\(UUID().uuidString)")
        // Hosted tests of an unsigned simulator build may have no keychain access group at all.
        do {
            try keychain.add(Data([1]), account: "probe")
            try keychain.delete(account: "probe")
            available = true
        } catch let error as KeychainError where error.status == errSecMissingEntitlement {
            throw XCTSkip("the simulator test host has no keychain entitlement (errSecMissingEntitlement)")
        }
    }

    override func tearDownWithError() throws {
        // XCTest runs teardown after a skip too; there is nothing to clean without keychain access.
        guard available else { return }
        try keychain.delete(account: account)
    }

    func testAMissingItemReadsAsNilAndDeletingItIsNotAFailure() throws {
        XCTAssertNil(try keychain.read(account: account))
        XCTAssertNoThrow(try keychain.delete(account: account))
    }

    func testAnItemRoundTripsAndASecondAddIsADuplicate() throws {
        let bytes = Data((0..<32).map { UInt8($0) })
        try keychain.add(bytes, account: account)
        XCTAssertEqual(try keychain.read(account: account), bytes)
        XCTAssertThrowsError(try keychain.add(bytes, account: account)) { error in
            XCTAssertEqual(error as? KeychainError, KeychainError(status: errSecDuplicateItem))
        }
        try keychain.delete(account: account)
        XCTAssertNil(try keychain.read(account: account))
    }

    func testTheItemStaysOnThisDeviceAndIsNeverSynchronized() throws {
        try keychain.add(Data([7]), account: account)
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: keychain.service,
            kSecAttrAccount as String: account,
            kSecReturnAttributes as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var result: CFTypeRef?
        XCTAssertEqual(SecItemCopyMatching(query as CFDictionary, &result), errSecSuccess)
        let attributes = try XCTUnwrap(result as? [String: Any])
        XCTAssertEqual(attributes[kSecAttrAccessible as String] as? String, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly as String)
        XCTAssertNotEqual(attributes[kSecAttrSynchronizable as String] as? Bool, true)
    }
}
