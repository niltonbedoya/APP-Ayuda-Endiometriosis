import SwiftUI

// "Cuándo consultar" (WEL-1) and the wellness notice, mirroring Android `HelpScreen.kt` and `WellnessNotice.kt`.

/// The static copy of the help page. It takes no records on purpose: it reads the same whatever the user logged,
/// and it works offline.
@MainActor
enum HelpContent {
    static let paragraphs: [L10nKey] = [.help_intro, .help_concern, .help_emergency]

    /// Every text the page shows, in order (the no-dialer line only appears after a refused call).
    static var texts: [String] {
        [L10n.string(.help_title)] + paragraphs.map { L10n.string($0) } + [L10n.string(.help_call)]
    }

    /// `tel:112`, the shared `WellnessContent.DIAL_URI`. iOS opens the phone app and asks the user before calling.
    static var dialURL: URL? { URL(string: SharedRules.helpDialURI) }
}

/// The calm page: three plain paragraphs and one action that only opens the dialer with 112 prefilled.
struct HelpScreen: View {
    let onBack: () -> Void
    @Environment(\.openURL) private var openURL
    @State private var dialerMissing = false

    var body: some View {
        ScreenScroll {
            ScreenTitle(text: L10n.string(.help_title), onBack: onBack)
            SectionCard {
                ForEach(HelpContent.paragraphs, id: \.self) { BodyText(text: L10n.string($0)) }
            }
            Button(action: call) {
                HStack(spacing: Spacing.sm) {
                    Image(systemName: "phone").accessibilityHidden(true)
                    Text(L10n.string(.help_call))
                        .font(.headline)
                        .multilineTextAlignment(.center)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .padding(.horizontal, Spacing.lg)
                .padding(.vertical, Spacing.md)
                .frame(maxWidth: .infinity, minHeight: Targets.primary)
                .foregroundStyle(Color.mOnPrimary)
                .background(Color.mPrimary, in: Capsule())
                .contentShape(Capsule())
            }
            .buttonStyle(.plain)
            if dialerMissing {
                BodyText(text: L10n.string(.help_no_dialer))
            }
        }
    }

    /// A device that cannot call (an iPad, a simulator) refuses the URL, and the page then says so.
    private func call() {
        guard let url = HelpContent.dialURL else {
            dialerMissing = true
            return
        }
        openURL(url) { accepted in dialerMissing = !accepted }
    }
}

/// WEL-1: the small, calm note shown on the menu, movement and calendar screens. It cannot be dismissed and never
/// depends on what the user recorded.
struct WellnessNotice: View {
    var body: some View {
        SupportingText(text: L10n.string(.wellness_notice))
            .accessibilityIdentifier("wellness_notice")
    }
}
