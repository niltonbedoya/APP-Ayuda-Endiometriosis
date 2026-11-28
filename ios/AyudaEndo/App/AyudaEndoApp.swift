import SwiftUI

@main
struct AyudaEndoApp: App {
    /// The data stack lives in an observable model, never in an immutable `let`: an erase shuts the database down
    /// for good, so [AppModel.dataErased] replaces the container with a fresh one and the gate starts over.
    /// Unit tests run inside this app: then nothing is built, so tests never touch the real database or Keychain.
    @State private var model: AppModel? = AyudaEndoApp.runningTests ? nil : AppModel()

    var body: some Scene {
        WindowGroup {
            // P10-S4: a neutral cover hides every screen from the app-switcher snapshot while the scene is not active.
            PrivacyCovered {
                if let model {
                    RootView(app: model)
                } else {
                    Color.clear
                }
            }
        }
    }

    private static var runningTests: Bool {
        ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] != nil
    }
}
