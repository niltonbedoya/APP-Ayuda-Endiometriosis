import SwiftUI
import UIKit

// "Exportar mis registros" (R4), mirroring Android `ExportScreen.kt`: a destination reached from Home and Settings,
// never a tab. A file is written only when the user taps "Exportar PDF" or "Exportar CSV", into a temporary folder that
// is cleared once the share sheet ends. Fit rules as everywhere (P8-S7): text wraps, the screen scrolls, and every
// control is at least 44 pt.

private enum RangeEnd: String, Identifiable {
    case from, to

    var id: String { rawValue }
}

struct ExportScreen: View {
    @State var model: ExportModel
    let onBack: () -> Void
    @State private var picking: RangeEnd?

    var body: some View {
        ScreenScroll {
            ScreenTitle(text: L10n.string(.export_title), onBack: onBack)
            SupportingText(text: L10n.string(.export_intro))
            SectionCard {
                SecondaryButton(text: L10n.format(.export_range_button, L10n.string(.export_from_label), L10n.longDate(model.from))) {
                    picking = .from
                }
                SecondaryButton(text: L10n.format(.export_range_button, L10n.string(.export_to_label), L10n.longDate(model.to))) {
                    picking = .to
                }
                if model.rangeInvalid {
                    ErrorText(text: L10n.string(.export_range_invalid))
                }
            }
            .sheet(item: $picking) { end in
                ExportDayPicker(
                    label: L10n.string(end == .from ? .export_from_label : .export_to_label),
                    initial: end == .from ? model.from : model.to,
                    today: model.today
                ) { picked in
                    picking = nil
                    if end == .from { model.setFrom(picked) } else { model.setTo(picked) }
                } onDismiss: {
                    picking = nil
                }
            }
            if !model.loading, !model.rangeInvalid {
                if model.failed {
                    AnnouncedText(text: L10n.string(.export_unavailable))
                } else if model.rows.isEmpty {
                    AnnouncedText(text: L10n.string(.export_empty))
                } else {
                    if model.exportFailed {
                        ErrorText(text: L10n.string(.export_failed))
                    }
                    PrimaryButton(text: L10n.string(.export_pdf)) { model.prepareShare(.pdf) }
                    SecondaryButton(text: L10n.string(.export_csv)) { model.prepareShare(.csv) }
                    SupportingText(text: L10n.string(.export_share_note))
                }
            }
        }
        .onAppear { model.appeared() }
        .task(id: model.range) { await model.load() }
        .sheet(item: Binding(get: { model.shareFile }, set: { if $0 == nil { model.finishShare() } })) { file in
            let model = self.model
            ActivitySheet(url: file.url) { model.finishShare() }
                .presentationDetents([.medium, .large])
        }
        .onDisappear { model.finishShare() }
    }
}

/// The system share sheet on the temporary file. [onFinish] runs once sharing ended, sent or cancelled, and deletes it.
private struct ActivitySheet: UIViewControllerRepresentable {
    let url: URL
    let onFinish: @MainActor @Sendable () -> Void

    func makeUIViewController(context: Context) -> UIActivityViewController {
        let controller = UIActivityViewController(activityItems: [url], applicationActivities: nil)
        let finish = onFinish
        controller.completionWithItemsHandler = { _, _, _, _ in
            // UIKit calls this on the main thread.
            MainActor.assumeIsolated { finish() }
        }
        return controller
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}

/// A date picker limited to today and earlier, in a sheet whose content scrolls at the largest text sizes.
private struct ExportDayPicker: View {
    let label: String
    let today: LocalDate
    let onPicked: (LocalDate) -> Void
    let onDismiss: () -> Void
    @State private var selection: Date

    init(label: String, initial: LocalDate, today: LocalDate, onPicked: @escaping (LocalDate) -> Void, onDismiss: @escaping () -> Void) {
        self.label = label
        self.today = today
        self.onPicked = onPicked
        self.onDismiss = onDismiss
        _selection = State(initialValue: L10n.date(min(initial, today)))
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                DatePicker(label, selection: $selection, in: ...L10n.date(today), displayedComponents: .date)
                    .datePickerStyle(.graphical)
                    .environment(\.locale, L10n.locale)
                    .environment(\.calendar, L10n.calendar)
                    .padding(Spacing.md)
            }
            .background(Color.mBackground.ignoresSafeArea())
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L10n.string(.date_picker_cancel), action: onDismiss)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L10n.string(.date_picker_confirm)) {
                        let parts = L10n.calendar.dateComponents([.year, .month, .day], from: selection)
                        if let year = parts.year, let month = parts.month, let day = parts.day,
                           let picked = LocalDate(year: year, month: month, day: day) {
                            onPicked(min(picked, today))
                        } else {
                            onDismiss()
                        }
                    }
                }
            }
        }
    }
}

/// A calm status line, announced when it appears (Android: polite live region).
private struct AnnouncedText: View {
    let text: String

    var body: some View {
        Text(text)
            .font(.body)
            .foregroundStyle(Color.mOnSurface)
            .fixedSize(horizontal: false, vertical: true)
            .onAppear { UIAccessibility.post(notification: .announcement, argument: text) }
    }
}
