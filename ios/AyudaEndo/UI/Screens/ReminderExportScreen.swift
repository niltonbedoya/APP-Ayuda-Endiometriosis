import SwiftUI

// "Exportar recordatorios" (S4), pushed from "Recordatorios": the range, then "Exportar PDF". A file is written only
// when the user taps it, into the records export's temporary folder, and deleted once the share sheet ends. The same
// range picker, share sheet and fit rules as "Exportar mis registros".

struct ReminderExportScreen: View {
    @State var model: ReminderExportModel
    let onBack: () -> Void
    @State private var picking: RangeEnd?

    var body: some View {
        ScreenScroll {
            ScreenTitle(text: L10n.string(.reminders_export), onBack: onBack)
            SupportingText(text: L10n.string(.reminders_export_intro))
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
                    AnnouncedText(text: L10n.string(.reminders_load_failed))
                } else if model.rows.isEmpty {
                    AnnouncedText(text: L10n.string(.reminders_export_empty))
                } else {
                    if model.exportFailed {
                        ErrorText(text: L10n.string(.export_failed))
                    }
                    PrimaryButton(text: L10n.string(.export_pdf)) { model.prepareShare() }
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
