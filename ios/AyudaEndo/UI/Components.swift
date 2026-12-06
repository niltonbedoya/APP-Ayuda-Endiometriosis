import SwiftUI
import UIKit

// Shared building blocks, mirroring Android `ui/components/Controls.kt` and `Status.kt`. Fit rules (P8-S7): nothing
// has a fixed height that could clip text, every control is at least 44 pt, text wraps, screens scroll.

/// Scrollable screen body: content never overflows, it scrolls.
struct ScreenScroll<Content: View>: View {
    @ViewBuilder var content: () -> Content

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Spacing.lg) {
                content()
            }
            .padding(.horizontal, Spacing.md)
            .padding(.vertical, Spacing.lg)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .scrollDismissesKeyboard(.interactively)
        .background(Color.mBackground.ignoresSafeArea())
    }
}

/// A screen whose header stays pinned below the status bar while only the body under it scrolls,
/// so the title is never cut by the status bar (Android `ScreenColumn(header = …)`).
struct PinnedScreenScroll<Header: View, Content: View>: View {
    @ViewBuilder var header: () -> Header
    @ViewBuilder var content: () -> Content

    var body: some View {
        VStack(spacing: 0) {
            header()
                .padding(.horizontal, Spacing.md)
                .padding(.top, Spacing.lg)
                .frame(maxWidth: .infinity, alignment: .leading)
            ScreenScroll(content: content)
        }
        .background(Color.mBackground.ignoresSafeArea())
    }
}

/// The screen heading, with an optional back button (44 pt) before it and, on the five main screens, the gear to
/// "Ajustes" (44 pt) after it: Ajustes is not a tab (S5, D1).
struct ScreenTitle: View {
    let text: String
    var onBack: (() -> Void)?
    var onOpenSettings: (() -> Void)?

    var body: some View {
        HStack(alignment: .center, spacing: Spacing.xs) {
            if let onBack {
                Button(action: onBack) {
                    Image(systemName: "chevron.backward")
                        .font(.title3.weight(.semibold))
                        .frame(minWidth: Targets.minimum, minHeight: Targets.minimum)
                        .contentShape(Rectangle())
                }
                .foregroundStyle(Color.mOnBackground)
                .accessibilityLabel(L10n.string(.action_back))
            }
            Text(text)
                .font(.title.weight(.semibold))
                .foregroundStyle(Color.mOnBackground)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                .accessibilityAddTraits(.isHeader)
            if let onOpenSettings {
                Button(action: onOpenSettings) {
                    Image(systemName: "gearshape")
                        .font(.title3.weight(.semibold))
                        .frame(minWidth: Targets.minimum, minHeight: Targets.minimum)
                        .contentShape(Rectangle())
                }
                .foregroundStyle(Color.mOnBackground)
                .accessibilityLabel(L10n.string(.nav_settings))
                .accessibilityIdentifier("nav_settings")
            }
        }
    }
}

struct SectionCard<Content: View>: View {
    @ViewBuilder var content: () -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.sm) {
            content()
        }
        .padding(Spacing.md)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.mSurface, in: RoundedRectangle(cornerRadius: Shapes.card))
        .overlay(RoundedRectangle(cornerRadius: Shapes.card).strokeBorder(Color.mOutlineVariant, lineWidth: 1))
    }
}

struct QuestionTitle: View {
    let text: String

    var body: some View {
        Text(text)
            .font(.title3.weight(.semibold))
            .foregroundStyle(Color.mOnSurface)
            .fixedSize(horizontal: false, vertical: true)
            .accessibilityAddTraits(.isHeader)
    }
}

struct SupportingText: View {
    let text: String

    var body: some View {
        Text(text)
            .font(.subheadline)
            .foregroundStyle(Color.mOnSurfaceVariant)
            .fixedSize(horizontal: false, vertical: true)
    }
}

struct BodyText: View {
    let text: String

    var body: some View {
        Text(text)
            .font(.body)
            .foregroundStyle(Color.mOnSurface)
            .fixedSize(horizontal: false, vertical: true)
    }
}

/// Full-width pill; its height grows with the label, so the largest text never clips.
struct PrimaryButton: View {
    let text: String
    var enabled: Bool = true
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(text)
                .font(.headline)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, Spacing.lg)
                .padding(.vertical, Spacing.md)
                .frame(maxWidth: .infinity, minHeight: Targets.primary)
                .foregroundStyle(enabled ? Color.mOnPrimary : Color.mOnSurfaceVariant)
                .background(enabled ? Color.mPrimary : Color.mOutlineVariant, in: Capsule())
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
    }
}

struct SecondaryButton: View {
    let text: String
    var enabled: Bool = true
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(text)
                .font(.headline)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, Spacing.lg)
                .padding(.vertical, Spacing.md)
                .frame(maxWidth: .infinity, minHeight: Targets.minimum)
                .foregroundStyle(enabled ? Color.mPrimary : Color.mOnSurfaceVariant)
                .overlay(Capsule().strokeBorder(enabled ? Color.mOutline : Color.mOutlineVariant, lineWidth: 1))
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
    }
}

/// A text action that stays a 44 pt target.
struct TextAction: View {
    let text: String
    var role: ButtonRole?
    let action: () -> Void

    var body: some View {
        Button(role: role, action: action) {
            Text(text)
                .font(.headline)
                .multilineTextAlignment(.leading)
                .fixedSize(horizontal: false, vertical: true)
                .frame(minHeight: Targets.minimum, alignment: .leading)
                .contentShape(Rectangle())
        }
        .foregroundStyle(role == .destructive ? Color.mError : Color.mPrimary)
    }
}

struct ChoiceOption<Value: Hashable>: Identifiable {
    let value: Value
    let label: String
    var description: String?
    var id: Value { value }
}

/// Single choice of large chips that wraps onto as many rows as needed (never scrolls sideways). Each chip is at
/// least 44 × 44 pt and announced as a selectable button.
struct ChoiceChips<Value: Hashable>: View {
    let options: [ChoiceOption<Value>]
    let selected: Value?
    let onSelect: (Value) -> Void

    var body: some View {
        FlowLayout(spacing: Spacing.sm) {
            ForEach(options) { option in
                let isSelected = option.value == selected
                Button {
                    onSelect(option.value)
                } label: {
                    Text(option.label)
                        .font(.headline)
                        .multilineTextAlignment(.center)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(.horizontal, Spacing.md)
                        .padding(.vertical, Spacing.sm)
                        .frame(minWidth: Targets.minimum, minHeight: Targets.minimum)
                        .foregroundStyle(isSelected ? Color.mOnPrimary : Color.mOnSurface)
                        .background(isSelected ? Color.mPrimary : Color.mSurface, in: RoundedRectangle(cornerRadius: Shapes.control))
                        .overlay(
                            RoundedRectangle(cornerRadius: Shapes.control)
                                .strokeBorder(isSelected ? Color.mPrimary : Color.mOutline, lineWidth: isSelected ? 2 : 1)
                        )
                        .contentShape(RoundedRectangle(cornerRadius: Shapes.control))
                }
                .buttonStyle(.plain)
                .accessibilityLabel(option.description ?? option.label)
                .accessibilityAddTraits(isSelected ? [.isSelected] : [])
            }
        }
    }
}

/// Radio list for options that need a plain-language description under the label.
struct DescribedChoiceList<Value: Hashable>: View {
    let options: [ChoiceOption<Value>]
    let selected: Value?
    let onSelect: (Value) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(options) { option in
                let isSelected = option.value == selected
                Button {
                    onSelect(option.value)
                } label: {
                    HStack(alignment: .center, spacing: Spacing.sm) {
                        Image(systemName: isSelected ? "largecircle.fill.circle" : "circle")
                            .font(.title3)
                            .foregroundStyle(isSelected ? Color.mPrimary : Color.mOutline)
                            .accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(option.label)
                                .font(.headline)
                                .foregroundStyle(Color.mOnSurface)
                                .fixedSize(horizontal: false, vertical: true)
                            if let description = option.description {
                                SupportingText(text: description)
                            }
                        }
                        Spacer(minLength: 0)
                    }
                    .padding(.vertical, Spacing.xs)
                    .frame(maxWidth: .infinity, minHeight: Targets.minimum, alignment: .leading)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityElement(children: .combine)
                .accessibilityAddTraits(isSelected ? [.isSelected] : [])
            }
        }
    }
}

struct CheckboxRow: View {
    let text: String
    let checked: Bool
    let onChange: (Bool) -> Void

    var body: some View {
        Button {
            onChange(!checked)
        } label: {
            HStack(alignment: .center, spacing: Spacing.sm) {
                Image(systemName: checked ? "checkmark.square.fill" : "square")
                    .font(.title2)
                    .foregroundStyle(checked ? Color.mPrimary : Color.mOutline)
                    .accessibilityHidden(true)
                Text(text)
                    .font(.body)
                    .foregroundStyle(Color.mOnSurface)
                    .multilineTextAlignment(.leading)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 0)
            }
            .padding(.vertical, Spacing.xs)
            .frame(maxWidth: .infinity, minHeight: Targets.minimum, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(text)
        // P10-S3: VoiceOver reads the row as a toggle with its state ("Marcada" / "Sin marcar"), so the state is never
        // only the icon. `.isToggle` needs iOS 17, the deployment target.
        .accessibilityValue(Self.stateDescription(checked: checked))
        .accessibilityAddTraits(.isToggle)
    }

    /// The spoken state of a row, from the string catalog.
    static func stateDescription(checked: Bool) -> String {
        L10n.string(checked ? .checkbox_checked : .checkbox_unchecked)
    }
}

/// − value + control; the value text wraps between two 44 pt buttons.
struct DayStepper: View {
    let label: String
    let value: Int
    let range: ClosedRange<Int>
    let valueText: String
    let onChange: (Int) -> Void

    var body: some View {
        HStack(spacing: Spacing.sm) {
            stepButton(systemName: "minus", description: L10n.format(.stepper_decrease, label), enabled: value > range.lowerBound) {
                onChange(value - 1)
            }
            Text(valueText)
                .font(.title3.weight(.semibold))
                .multilineTextAlignment(.center)
                .foregroundStyle(Color.mOnSurface)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity)
            stepButton(systemName: "plus", description: L10n.format(.stepper_increase, label), enabled: value < range.upperBound) {
                onChange(value + 1)
            }
        }
    }

    private func stepButton(systemName: String, description: String, enabled: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(.title3.weight(.semibold))
                .frame(minWidth: Targets.minimum, minHeight: Targets.minimum)
                .overlay(RoundedRectangle(cornerRadius: Shapes.control).strokeBorder(Color.mOutline, lineWidth: 1))
                .contentShape(Rectangle())
        }
        .foregroundStyle(enabled ? Color.mPrimary : Color.mOutlineVariant)
        .disabled(!enabled)
        .accessibilityLabel(description)
    }
}

/// A short informational note with a leading icon (disclaimers, privacy notes).
struct NoteRow: View {
    let text: String
    var systemImage: String = "info.circle"

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: Spacing.sm) {
            Image(systemName: systemImage)
                .foregroundStyle(Color.mOnSurfaceVariant)
                .accessibilityHidden(true)
            SupportingText(text: text)
        }
        .accessibilityElement(children: .combine)
    }
}

/// An inline error or notice line, announced to VoiceOver when it appears.
struct ErrorText: View {
    let text: String

    var body: some View {
        Text(text)
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(Color.mError)
            .fixedSize(horizontal: false, vertical: true)
            .onAppear { UIAccessibility.post(notification: .announcement, argument: text) }
    }
}

/// A spinner with its message; never a blank wait.
struct WorkingRow: View {
    let text: String

    var body: some View {
        HStack(spacing: Spacing.md) {
            ProgressView()
                .accessibilityHidden(true)
            SupportingText(text: text)
        }
        .accessibilityElement(children: .combine)
    }
}

// MARK: - Traffic light (never color alone: silhouette + glyph + word)

private struct Triangle: Shape {
    func path(in rect: CGRect) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: rect.midX, y: rect.minY))
        path.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY))
        path.addLine(to: CGPoint(x: rect.minX, y: rect.maxY))
        path.closeSubpath()
        return path
    }
}

/// An octagon-like cut-corner square, the RED silhouette (Android `CutCornerShape(30)`).
private struct CutCorner: Shape {
    func path(in rect: CGRect) -> Path {
        let cut = min(rect.width, rect.height) * 0.3
        var path = Path()
        path.move(to: CGPoint(x: rect.minX + cut, y: rect.minY))
        path.addLine(to: CGPoint(x: rect.maxX - cut, y: rect.minY))
        path.addLine(to: CGPoint(x: rect.maxX, y: rect.minY + cut))
        path.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY - cut))
        path.addLine(to: CGPoint(x: rect.maxX - cut, y: rect.maxY))
        path.addLine(to: CGPoint(x: rect.minX + cut, y: rect.maxY))
        path.addLine(to: CGPoint(x: rect.minX, y: rect.maxY - cut))
        path.addLine(to: CGPoint(x: rect.minX, y: rect.minY + cut))
        path.closeSubpath()
        return path
    }
}

enum StatusStyle {
    static func fill(_ light: TrafficLightValue) -> Color {
        switch light {
        case .green: return .statusGreen
        case .yellow: return .statusYellow
        case .red: return .statusRed
        }
    }

    static func onFill(_ light: TrafficLightValue) -> Color {
        switch light {
        case .green: return .onStatusGreen
        case .yellow: return .onStatusYellow
        case .red: return .onStatusRed
        }
    }
}

/// Decorative icon; the accompanying text or the parent's label carries the meaning.
struct StatusIcon: View {
    let light: TrafficLightValue
    var size: CGFloat = 24

    var body: some View {
        ZStack {
            switch light {
            case .green: Circle().fill(StatusStyle.fill(light))
            case .yellow: Triangle().fill(StatusStyle.fill(light))
            case .red: CutCorner().fill(StatusStyle.fill(light))
            }
            Image(systemName: light == .green ? "checkmark" : "exclamationmark")
                .font(.system(size: size * 0.5, weight: .bold))
                .foregroundStyle(StatusStyle.onFill(light))
                .padding(.top, light == .yellow ? size * 0.15 : 0)
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}

/// Icon + label, read as one phrase by VoiceOver. The label wraps instead of overflowing.
struct StatusBadge: View {
    let light: TrafficLightValue

    var body: some View {
        HStack(spacing: Spacing.sm) {
            StatusIcon(light: light)
            Text(Labels.status(light))
                .font(.headline)
                .foregroundStyle(Color.mOnSurface)
                .fixedSize(horizontal: false, vertical: true)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Labels.status(light))
    }
}

// MARK: - Layout

/// Wraps its children onto as many rows as the width needs (chips, tags).
struct FlowLayout: Layout {
    var spacing: CGFloat = 8

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let rows = arrange(width: proposal.width ?? .infinity, subviews: subviews)
        let height = rows.reduce(0) { $0 + $1.height } + spacing * CGFloat(max(rows.count - 1, 0))
        let width = rows.map(\.width).max() ?? 0
        return CGSize(width: proposal.width ?? width, height: height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let rows = arrange(width: bounds.width, subviews: subviews)
        var y = bounds.minY
        for row in rows {
            var x = bounds.minX
            for index in row.indices {
                let size = sizes(subviews[index], width: bounds.width)
                subviews[index].place(at: CGPoint(x: x, y: y), proposal: ProposedViewSize(width: size.width, height: size.height))
                x += size.width + spacing
            }
            y += row.height + spacing
        }
    }

    private struct Row {
        var indices: [Int] = []
        var width: CGFloat = 0
        var height: CGFloat = 0
    }

    private func sizes(_ subview: LayoutSubview, width: CGFloat) -> CGSize {
        let ideal = subview.sizeThatFits(.unspecified)
        guard ideal.width > width, width.isFinite else { return ideal }
        // A child wider than the row wraps its own text instead of overflowing.
        return subview.sizeThatFits(ProposedViewSize(width: width, height: nil))
    }

    private func arrange(width: CGFloat, subviews: Subviews) -> [Row] {
        var rows: [Row] = []
        var current = Row()
        for index in subviews.indices {
            let size = sizes(subviews[index], width: width)
            let needed = current.indices.isEmpty ? size.width : current.width + spacing + size.width
            if needed > width, !current.indices.isEmpty {
                rows.append(current)
                current = Row()
            }
            current.width = current.indices.isEmpty ? size.width : current.width + spacing + size.width
            current.height = max(current.height, size.height)
            current.indices.append(index)
        }
        if !current.indices.isEmpty { rows.append(current) }
        return rows
    }
}

// MARK: - Destructive confirmation

extension View {
    /// The confirmation before anything is erased for good; the destructive action is never the default.
    func eraseConfirmation(isPresented: Binding<Bool>, title: String, body: String, confirm: String, onConfirm: @escaping () -> Void) -> some View {
        alert(title, isPresented: isPresented) {
            Button(confirm, role: .destructive, action: onConfirm)
            Button(L10n.string(.erase_dialog_cancel), role: .cancel) {}
        } message: {
            Text(body)
        }
    }
}
