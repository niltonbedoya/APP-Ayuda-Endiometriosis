import Shared

/// Single entry point to the Kotlin Multiplatform domain, so Swift code never depends on KMP naming quirks.
enum SharedBridge {
    static var contractsVersion: String { SharedInfo.shared.CONTRACTS_VERSION }
}
