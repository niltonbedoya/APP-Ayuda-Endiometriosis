import SwiftUI

// "Motivación" (S6), mirroring Android `MotivationScreen.kt`: affirmations in five themed blocks of cards, with
// small decorative stars scattered behind them. The stars are seeded (the same layout on every draw), soft in
// color and drawn under opaque cards, so no text ever sits on one; VoiceOver skips them.

struct MotivationScreen: View {
    let onOpenSettings: () -> Void

    var body: some View {
        ScreenScroll {
            ScreenTitle(text: L10n.string(.motivation_title), onOpenSettings: onOpenSettings)
            VStack(alignment: .leading, spacing: Spacing.lg) {
                ForEach(MotivationContent.sections, id: \.title) { section in
                    sectionBlock(section)
                }
            }
            .padding(.horizontal, Spacing.xs)
            .background {
                StarField()
                    .accessibilityHidden(true)
                    .allowsHitTesting(false)
            }
        }
    }

    private func sectionBlock(_ section: MotivationContent.Section) -> some View {
        VStack(alignment: .leading, spacing: Spacing.sm) {
            Text(L10n.string(section.title))
                .font(.title3.weight(.semibold))
                .foregroundStyle(Color.mOnBackground)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityAddTraits(.isHeader)
            ForEach(section.items, id: \.self) { item in
                SectionCard {
                    BodyText(text: L10n.string(item))
                }
            }
        }
    }
}

/// Five-point stars over the whole area with a fixed seed. Decorative only.
private struct StarField: View {
    var body: some View {
        GeometryReader { proxy in
            Canvas { context, size in
                let count = max(6, Int(size.height / 56)) * 2
                for star in MotivationContent.stars(count: count) {
                    let center = CGPoint(x: star.x * size.width, y: star.y * size.height)
                    let color = star.accent ? Color.ringDay.opacity(0.45) : Color.mPrimary.opacity(0.35)
                    context.fill(starPath(center: center, outer: star.radius), with: .color(color))
                }
            }
            .frame(width: proxy.size.width, height: proxy.size.height)
        }
    }

    private func starPath(center: CGPoint, outer: Double) -> Path {
        let inner = outer * 0.45
        var path = Path()
        for point in 0..<10 {
            let radius = point % 2 == 0 ? outer : inner
            let angle = -Double.pi / 2 + Double(point) * Double.pi / 5
            let position = CGPoint(x: center.x + radius * cos(angle), y: center.y + radius * sin(angle))
            if point == 0 {
                path.move(to: position)
            } else {
                path.addLine(to: position)
            }
        }
        path.closeSubpath()
        return path
    }
}
