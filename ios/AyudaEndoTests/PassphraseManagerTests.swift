@testable import AyudaEndo
import Security
import XCTest

/// P8-S4: LOCKED vs TEMPORARY classification (ADR-0007, same rules as ADR-0004), with an in-memory Keychain.
final class PassphraseManagerTests: XCTestCase {
    /// `@unchecked Sendable`: test-only flag, set before the manager runs and only read by it.
    private final class Flag: @unchecked Sendable {
        var value: Bool
        init(_ value: Bool) { self.value = value }
    }

    private let keychain = InMemoryKeychain()
    private let databaseExists = Flag(false)

    private func manager(random: @escaping @Sendable (Int) throws -> Data = { Data(repeating: 7, count: $0) }) -> PassphraseManager {
        let flag = databaseExists
        return PassphraseManager(keychain: keychain, databaseExists: { flag.value }, randomBytes: random)
    }

    func testTheFirstRunCreatesAndStores32Bytes() throws {
        let key = try manager().getOrCreate()
        XCTAssertEqual(key.count, 32)
        XCTAssertEqual(keychain.item(), key)
        XCTAssertEqual(try manager().getOrCreate(), key, "a stored passphrase is reused")
    }

    func testTheSystemRandomSourceGives32DistinctBytes() throws {
        let a = try PassphraseManager.secureRandomBytes(32)
        let b = try PassphraseManager.secureRandomBytes(32)
        XCTAssertEqual(a.count, 32)
        XCTAssertNotEqual(a, b)
    }

    func testAnExistingDatabaseWithoutItsItemIsLockedAndNoKeyIsCreated() {
        databaseExists.value = true
        XCTAssertThrowsError(try manager().getOrCreate()) { error in
            XCTAssertEqual(error as? StorageUnavailableError, .locked)
        }
        XCTAssertNil(keychain.item())
    }

    func testAnExistingDatabaseWithACorruptItemIsLockedAndTheItemIsKept() {
        databaseExists.value = true
        keychain.setItem(Data([1, 2, 3]))
        XCTAssertThrowsError(try manager().getOrCreate()) { error in
            XCTAssertEqual(error as? StorageUnavailableError, .locked)
        }
        XCTAssertEqual(keychain.item(), Data([1, 2, 3]))
    }

    func testACorruptItemWithoutADatabaseIsReplaced() throws {
        keychain.setItem(Data([1, 2, 3]))
        let key = try manager().getOrCreate()
        XCTAssertEqual(key.count, 32)
        XCTAssertEqual(keychain.item(), key)
    }

    func testInteractionNotAllowedIsTemporaryAndNothingIsReplaced() {
        databaseExists.value = true
        keychain.setItem(Data(repeating: 1, count: 32))
        keychain.failReads(with: errSecInteractionNotAllowed)
        XCTAssertThrowsError(try manager().getOrCreate()) { error in
            XCTAssertEqual(error as? StorageUnavailableError, .temporarilyUnavailable)
        }
        keychain.failReads(with: nil)
        XCTAssertEqual(keychain.item(), Data(repeating: 1, count: 32))
    }

    func testAnyOtherKeychainReadFailureIsTemporaryEvenWithoutADatabase() {
        keychain.failReads(with: errSecNotAvailable)
        XCTAssertThrowsError(try manager().getOrCreate()) { error in
            XCTAssertEqual(error as? StorageUnavailableError, .temporarilyUnavailable)
        }
        keychain.failReads(with: nil)
        XCTAssertNil(keychain.item(), "no key may be created while the Keychain cannot be read")
    }

    func testAFailedAddOrRandomSourceIsTemporary() {
        keychain.failAdds(with: errSecInteractionNotAllowed)
        XCTAssertThrowsError(try manager().getOrCreate()) { error in
            XCTAssertEqual(error as? StorageUnavailableError, .temporarilyUnavailable)
        }
        keychain.failAdds(with: nil)
        struct NoEntropy: Error {}
        XCTAssertThrowsError(try manager(random: { _ in throw NoEntropy() }).getOrCreate()) { error in
            XCTAssertEqual(error as? StorageUnavailableError, .temporarilyUnavailable)
        }
        XCTAssertThrowsError(try manager(random: { _ in Data(count: 16) }).getOrCreate()) { error in
            XCTAssertEqual(error as? StorageUnavailableError, .temporarilyUnavailable)
        }
        XCTAssertNil(keychain.item())
    }

    func testWipeDeletesTheItemAndReportsAFailedDeletion() throws {
        _ = try manager().getOrCreate()
        try manager().wipe()
        XCTAssertNil(keychain.item())
        try manager().wipe()

        keychain.setItem(Data(repeating: 1, count: 32))
        keychain.failDeletes(with: errSecInteractionNotAllowed)
        XCTAssertThrowsError(try manager().wipe())
    }
}
