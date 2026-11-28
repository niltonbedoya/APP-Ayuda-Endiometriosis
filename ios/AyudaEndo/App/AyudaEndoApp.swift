import Shared
import SwiftUI

@main
struct AyudaEndoApp: App {
    var body: some Scene {
        WindowGroup {
            Text("Marea \(SharedBridge.contractsVersion)")
        }
    }
}
