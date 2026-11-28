import Shared
import SwiftUI

@main
struct AyudaEndoApp: App {
    private let container = DataContainer()

    var body: some Scene {
        WindowGroup {
            LaunchPlaceholderView(container: container)
        }
    }
}

/// Developer placeholder until the SwiftUI screens land (T8c): it proves the stack opens (Shared framework linked,
/// SQLCipher database keyed and migrated). Not user copy, so it is not localized.
private struct LaunchPlaceholderView: View {
    let container: DataContainer
    @State private var storage = "…"

    var body: some View {
        VStack(spacing: 8) {
            Text(verbatim: "Marea \(SharedBridge.contractsVersion)")
            Text(verbatim: storage)
                .font(.footnote)
        }
        .task {
            storage = await Self.probe(container.database)
        }
    }

    private static func probe(_ database: EncryptedDatabase) async -> String {
        // Unit tests run inside this app: leave the simulator's real database and Keychain alone then.
        if ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] != nil { return "tests" }
        do {
            return "SQLCipher \(try await database.cipherVersion())"
        } catch StorageUnavailableError.locked {
            return "storage locked"
        } catch StorageUnavailableError.temporarilyUnavailable {
            return "storage temporarily unavailable"
        } catch {
            return "storage error"
        }
    }
}
