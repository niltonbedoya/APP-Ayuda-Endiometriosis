@testable import AyudaEndo
import XCTest

final class SharedLinkageTests: XCTestCase {
    func testIosAppSeesSharedDomain() {
        XCTAssertEqual(SharedBridge.contractsVersion, "0.1.0")
    }
}
