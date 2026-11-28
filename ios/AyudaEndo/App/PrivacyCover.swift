import SwiftUI

// P10-S4 (PRIV-1): the app-switcher snapshot never shows health data. While the scene is not active (the app switcher,
// a system prompt, going to the background) a neutral cover with only the app name sits over every screen; it is
// removed as soon as the scene is active again.

enum PrivacyCover {
    /// The cover shows in every phase except `.active`; an unknown future phase is covered too.
    static func isShown(for phase: ScenePhase) -> Bool {
        switch phase {
        case .active: false
        case .inactive, .background: true
        @unknown default: true
        }
    }
}

/// Puts the cover over [content] while this scene is not active. It reads the scene's own phase, so each window
/// decides for itself.
struct PrivacyCovered<Content: View>: View {
    private let content: Content
    @Environment(\.scenePhase) private var scenePhase

    init(@ViewBuilder content: () -> Content) {
        self.content = content()
    }

    var body: some View {
        content.overlay {
            if PrivacyCover.isShown(for: scenePhase) {
                PrivacyCoverView()
            }
        }
    }
}

/// The app background and the app name, nothing else. Decorative only, so VoiceOver skips it.
struct PrivacyCoverView: View {
    var body: some View {
        ZStack {
            Color.mBackground
                .ignoresSafeArea()
            Text(L10n.string(.app_name))
                .font(.largeTitle.weight(.semibold))
                .foregroundStyle(Color.mOnBackground)
        }
        .accessibilityHidden(true)
    }
}
