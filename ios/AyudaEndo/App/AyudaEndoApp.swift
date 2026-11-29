import SwiftUI

@main
struct AyudaEndoApp: App {
    /// The data stack lives in an observable model owned by the app delegate, never in an immutable `let`: an erase
    /// shuts the database down for good, so [AppModel.dataErased] replaces the container with a fresh one and the gate
    /// starts over. The delegate builds it at launch, so a reminder's "Hecho" acted on with no window open reaches it.
    /// Unit tests run inside this app: then nothing is built, so tests never touch the real database or Keychain.
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var delegate

    var body: some Scene {
        WindowGroup {
            // P10-S4: a neutral cover hides every screen from the app-switcher snapshot while the scene is not active.
            PrivacyCovered {
                if let model = delegate.model {
                    RootView(app: model)
                } else {
                    Color.clear
                }
            }
        }
    }

    nonisolated static var runningTests: Bool {
        ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] != nil
    }
}
