import SwiftUI

/// The signature cycle ring (Android `CycleRing`): one segment per cycle day, filled with that day's traffic light
/// and drawn thicker the more severe the day was ([segmentWeight]), so it never relies on color alone; today is
/// marked with a dot outside the ring. It scales with the width (capped at 320 pt) and is announced as one summary
/// sentence ([description]). The screen also shows today's status as icon + word, which stays the primary source.
/// With [onDayTap], a tap on a segment reports its day index (0 = day 1, S4); the middle and the outside hit nothing.
struct CycleRingView: View {
    let dayOfCycle: Int
    let days: [TrafficLightValue?]
    let description: String
    var onDayTap: ((Int) -> Void)?

    var body: some View {
        ZStack {
            GeometryReader { proxy in
                ring
                    .contentShape(Rectangle())
                    .onTapGesture { location in
                        guard let onDayTap, let index = Self.dayIndex(at: location, size: proxy.size, count: days.count) else { return }
                        onDayTap(index)
                    }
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
            .allowsHitTesting(false)
        }
        .frame(maxWidth: 320)
        .aspectRatio(1, contentMode: .fit)
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(description)
    }

    private var ring: some View {
        Canvas { context, size in
            let count = max(days.count, 1)
            let diameter = min(size.width, size.height)
            let stroke = Self.stroke(diameter)
            let markerRadius = Self.markerRadius(diameter)
            let radius = Self.radius(diameter)
            let center = CGPoint(x: size.width / 2, y: size.height / 2)
            let step = 360.0 / Double(count)
            let gap = min(2.5, step * 0.3)
            for (index, light) in days.enumerated() {
                let start = -90 + Double(index) * step + gap / 2
                var arc = Path()
                arc.addArc(center: center, radius: radius, startAngle: .degrees(start), endAngle: .degrees(start + step - gap), clockwise: false)
                let color = light.map(StatusStyle.fill) ?? Color.ringDay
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
    }

    // MARK: Geometry (Android `CycleRingGeometry`), shared by the drawing and by tap detection so a tap always lands on
    // the day that is drawn under it. Segment `index` starts at the top and runs clockwise, `360 / count` degrees each.

    static func stroke(_ diameter: CGFloat) -> CGFloat { diameter * 0.085 }

    static func markerRadius(_ diameter: CGFloat) -> CGFloat { stroke(diameter) * 0.22 }

    /// The radius of the ring's center line.
    static func radius(_ diameter: CGFloat) -> CGFloat { diameter / 2 - stroke(diameter) / 2 - markerRadius(diameter) * 3 }

    /// The middle of segment [index] of a ring of [count] days drawn in [size].
    static func center(ofDay index: Int, size: CGSize, count: Int) -> CGPoint {
        let angle = (-90 + (Double(index) + 0.5) * (360 / Double(count))) * .pi / 180
        let r = radius(min(size.width, size.height))
        return CGPoint(x: size.width / 2 + r * CGFloat(cos(angle)), y: size.height / 2 + r * CGFloat(sin(angle)))
    }

    /// The day index (0 = day 1) under [point], or nil when it is not on the ring: in the middle, outside it, or when
    /// the ring has no days. The tappable band is one stroke wider than the drawn one on each side, because the
    /// thinnest segments are only a hairline.
    static func dayIndex(at point: CGPoint, size: CGSize, count: Int) -> Int? {
        guard count > 0 else { return nil }
        let diameter = min(size.width, size.height)
        let dx = point.x - size.width / 2
        let dy = point.y - size.height / 2
        guard abs(hypot(dx, dy) - radius(diameter)) <= stroke(diameter) else { return nil }
        let degrees = Double(atan2(dy, dx)) * 180 / .pi + 90
        let fromTop = (degrees.truncatingRemainder(dividingBy: 360) + 360).truncatingRemainder(dividingBy: 360)
        let index = Int((fromTop / (360 / Double(count))).rounded(.down))
        return min(max(index, 0), count - 1)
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
