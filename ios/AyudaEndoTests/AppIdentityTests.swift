@testable import AyudaEndo
import XCTest

/// ADR-0010: the store ID is permanent after the first upload and names no condition. The Swift module stays `AyudaEndo`.
final class AppIdentityTests: XCTestCase {
    func testTheBundleIdentifierIsTheStoreId() {
        XCTAssertEqual(Bundle.main.bundleIdentifier, "com.servicesnba.marea")
    }

    func testTheDatabaseKeychainServiceIsKeyedOnTheStoreId() {
        XCTAssertEqual(SystemKeychain().service, "com.servicesnba.marea.database")
    }
}
