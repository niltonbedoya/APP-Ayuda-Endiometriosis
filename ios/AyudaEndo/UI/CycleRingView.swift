import SwiftUI

/// The signature cycle ring (Android `CycleRing`): one segment per cycle day, filled with that day's traffic light
/// and drawn thicker the more severe the day was ([segmentWeight]), so it never relies on color alone; today is
/// marked with a dot outside the ring. It scales with the width (capped at 320 pt) and is announced as one summary
/// sentence ([description]). The screen also shows today's status as icon + word, which stays the primary source.
struct CycleRingView: View {
    let dayOfCycle: Int
    let days: [TrafficLightValue?]
    let description: String

    var body: some View {
        ZStack {
            Canvas { context, size in
                let count = max(days.count, 1)
                let diameter = min(size.width, size.height)
                let stroke = diameter * 0.085
                let markerRadius = stroke * 0.22
                let radius = diameter / 2 - stroke / 2 - markerRadius * 3
                let center = CGPoint(x: size.width / 2, y: size.height / 2)
                let step = 360.0 / Double(count)
                let gap = min(2.5, step * 0.3)
                for (index, light) in days.enumerated() {
                    let start = -90 + Double(index) * step + gap / 2
                    var arc = Path()
                    arc.addArc(center: center, radius: radius, startAngle: .degrees(start), endAngle: .degrees(start + step - gap), clockwise: false)
                    let color = light.map(StatusStyle.fill) ?? Color.mOutlineVariant
                    context.stroke(arc, with: .color(color), style: StrokeStyle(lineWidth: stroke * Self.segmentWeight(light)))
                }
                let todayAngle = (-90 + (Double(dayOfCycle) - 0.5) * step) * .pi / 180
                let markerDistance = radius + stroke / 2 + markerRadius * 1.8
                let marker = CGPoint(x: center.x + markerDistance * cos(todayAngle), y: center.y + markerDistance * sin(todayAngle))
                context.fill(Path(ellipseIn: CGRect(x: marker.x - markerRadius, y: marker.y - markerRadius, width: markerRadius * 2, height: markerRadius * 2)), with: .color(.mPrimary))
                let inner = radius - stroke / 2 - markerRadius
                context.stroke(
                    Path(ellipseIn: CGRect(x: center.x - inner, y: center.y - inner, width: inner * 2, height: inner * 2)),
                    with: .color(Color.mPrimary.opacity(0.35)),
                    lineWidth: 1
                )
            }
            VStack(spacing: 2) {
                Text(verbatim: String(dayOfCycle))
                    .font(.system(.largeTitle, design: .rounded).weight(.semibold))
                    .foregroundStyle(Color.mOnBackground)
                    .minimumScaleFactor(0.5)
                    .lineLimit(1)
                Text(L10n.plural(.ring_of_days, days.count))
                    .font(.subheadline)
                    .foregroundStyle(Color.mOnSurfaceVariant)
                    .multilineTextAlignment(.center)
                    .minimumScaleFactor(0.6)
            }
            .padding(Spacing.xxl * 1.5)
        }
        .frame(maxWidth: 320)
        .aspectRatio(1, contentMode: .fit)
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(description)
    }

    /// Share of the full stroke a segment is drawn with: crisis days are the thickest, unlogged days a hairline.
    static func segmentWeight(_ light: TrafficLightValue?) -> CGFloat {
        switch light {
        case .red: return 1
        case .yellow: return 0.72
        case .green: return 0.5
        case nil: return 0.3
        }
    }
}
