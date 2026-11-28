import AVFoundation
import PhotosUI
import SwiftUI
import UIKit

// "Informes" (P9-S2, P9-S5, P9-S6), mirroring Android `ReportScreens.kt`: a destination reached from Home and Settings,
// never a tab. The photo is read on the device and never kept; the PDF is shared only when the user taps share, from
// a temporary file that is deleted afterwards. Fit rules as everywhere (P8-S7): text wraps, screens scroll, every
// control is at least 44 pt, and a traffic-light count is always an icon and a word.

// MARK: - Saved reports

struct ReportsScreen: View {
    @State var model: ReportsModel
    let onBack: () -> Void
    let onScan: () -> Void
    let onGynecologistReport: () -> Void
    @State private var pendingDelete: MedicalReport?

    var body: some View {
        ScreenScroll {
            ScreenTitle(text: L10n.string(.reports_title), onBack: onBack)
            SupportingText(text: L10n.string(.reports_intro))
            PrimaryButton(text: L10n.string(.reports_scan_action), action: onScan)
            SecondaryButton(text: L10n.string(.reports_pdf_action), action: onGynecologistReport)
            QuestionTitle(text: L10n.string(.reports_saved_title))
            if model.deleteFailed {
                ErrorText(text: L10n.string(.reports_delete_failed))
            }
            if !model.loading {
                if model.failed {
                    AnnouncedText(text: L10n.string(.reports_unavailable))
                } else if model.reports.isEmpty {
                    BodyText(text: L10n.string(.reports_empty))
                } else {
                    ForEach(model.reports) { report in
                        ReportRow(report: report) { pendingDelete = report }
                    }
                }
            }
        }
        .task { await model.observe() }
        .alert(
            L10n.string(.reports_delete_dialog_title),
            isPresented: Binding(get: { pendingDelete != nil }, set: { if !$0 { pendingDelete = nil } }),
            presenting: pendingDelete
        ) { report in
            // The destructive action is never the default.
            Button(L10n.string(.reports_delete_dialog_confirm), role: .destructive) {
                let model = self.model
                let id = report.id
                Task { await model.delete(id: id) }
            }
            Button(L10n.string(.erase_dialog_cancel), role: .cancel) {}
        } message: { report in
            Text(L10n.format(.reports_delete_dialog_body, report.title))
        }
    }
}

/// Title and date only; VoiceOver reads them as one item, and the delete action names the report.
private struct ReportRow: View {
    let report: MedicalReport
    let onDelete: () -> Void

    var body: some View {
        let date = L10n.longDate(report.reportDate)
        SectionCard {
            VStack(alignment: .leading, spacing: Spacing.xs) {
                Text(report.title)
                    .font(.headline)
                    .foregroundStyle(Color.mOnSurface)
                    .fixedSize(horizontal: false, vertical: true)
                SupportingText(text: date)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(L10n.format(.reports_item_cd, report.title, date))
            TextAction(text: L10n.string(.reports_delete), role: .destructive, action: onDelete)
                .accessibilityLabel(L10n.format(.reports_delete_cd, report.title))
        }
    }
}

// MARK: - Scan

/// P10-S3: when the camera cannot be used, the scan screen says so and offers the photo picker instead.
enum CameraAccess {
    /// A refused camera (`.denied`) and one blocked by Screen Time or a device profile (`.restricted`) read the same.
    static func isBlocked(_ status: AVAuthorizationStatus) -> Bool {
        switch status {
        case .denied, .restricted: true
        case .notDetermined, .authorized: false
        @unknown default: false
        }
    }
}

struct ReportScanScreen: View {
    @State var model: ReportScanModel
    let onBack: () -> Void
    @State private var pickerItem: PhotosPickerItem?
    @State private var showsCamera = false
    @State private var pickingDate = false

    var body: some View {
        ScreenScroll {
            ScreenTitle(text: L10n.string(.scan_title), onBack: onBack)
            switch model.step {
            case .choose:
                chooser
            case .recognizing:
                WorkingRow(text: L10n.string(.scan_reading))
            case .illegible:
                illegible
            case .review, .saving:
                review
            }
        }
        .onChange(of: pickerItem) { _, item in
            guard let item else { return }
            pickerItem = nil
            let model = self.model
            Task {
                // Loaded into memory only; nothing is written to disk.
                if let data = try? await item.loadTransferable(type: Data.self) {
                    await model.recognize(data)
                } else {
                    model.unreadable()
                }
            }
        }
        .fullScreenCover(isPresented: $showsCamera) {
            CameraPicker { data in
                showsCamera = false
                guard let data else { return }
                let model = self.model
                Task { await model.recognize(data) }
            }
            .ignoresSafeArea()
        }
    }

    @ViewBuilder private var chooser: some View {
        SupportingText(text: L10n.string(.scan_intro))
        if UIImagePickerController.isSourceTypeAvailable(.camera) {
            if CameraAccess.isBlocked(AVCaptureDevice.authorizationStatus(for: .video)) {
                SupportingText(text: L10n.string(.scan_camera_denied))
            } else {
                PrimaryButton(text: L10n.string(.scan_camera)) { showsCamera = true }
            }
        }
        // The system photo picker needs no photo-library permission.
        PhotosPicker(selection: $pickerItem, matching: .images) {
            Text(L10n.string(.scan_pick))
                .font(.headline)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, Spacing.lg)
                .padding(.vertical, Spacing.md)
                .frame(maxWidth: .infinity, minHeight: Targets.minimum)
                .foregroundStyle(Color.mPrimary)
                .overlay(Capsule().strokeBorder(Color.mOutline, lineWidth: 1))
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        NoteRow(text: L10n.string(.reports_intro), systemImage: "lock")
    }

    /// Calm, not an error: nothing was stored and nothing was guessed.
    @ViewBuilder private var illegible: some View {
        SectionCard {
            QuestionTitle(text: L10n.string(.scan_illegible_title))
            AnnouncedText(text: L10n.string(.scan_illegible_body))
        }
        PrimaryButton(text: L10n.string(.scan_retry)) { model.retry() }
    }

    @ViewBuilder private var review: some View {
        let editable = model.step == .review
        SectionCard {
            QuestionTitle(text: L10n.string(.scan_text_title))
            SupportingText(text: L10n.string(.scan_text_note))
            Text(verbatim: model.recognizedText)
                .font(.body)
                .foregroundStyle(Color.mOnSurface)
                .fixedSize(horizontal: false, vertical: true)
                .textSelection(.enabled)
        }
        SectionCard {
            QuestionTitle(text: L10n.string(.scan_title_label))
            TextField(L10n.string(.scan_title_label), text: Binding(get: { model.title }, set: { model.setTitle($0) }))
                .font(.body)
                .submitLabel(.done)
                .padding(Spacing.md)
                .frame(minHeight: Targets.minimum)
                .background(Color.mSurfaceHigh, in: RoundedRectangle(cornerRadius: Shapes.control))
                .overlay(RoundedRectangle(cornerRadius: Shapes.control).strokeBorder(Color.mOutline, lineWidth: 1))
                .accessibilityLabel(L10n.string(.scan_title_label))
            if model.titleMissing {
                ErrorText(text: L10n.string(.scan_title_error))
            }
        }
        SectionCard {
            QuestionTitle(text: L10n.string(.scan_date_label))
            SecondaryButton(
                text: model.date.map { L10n.format(.scan_date_change, L10n.longDate($0)) } ?? L10n.string(.scan_date_choose),
                enabled: editable
            ) { pickingDate = true }
            if model.dateDetected {
                SupportingText(text: L10n.string(.scan_date_suggested))
            }
            if model.dateMissing {
                ErrorText(text: L10n.string(.scan_date_missing))
            }
            if model.dateInFuture {
                ErrorText(text: L10n.string(.scan_date_future))
            }
        }
        .sheet(isPresented: $pickingDate) {
            ReportDayPicker(label: L10n.string(.scan_date_label), initial: model.date ?? model.today, today: model.today) { picked in
                pickingDate = false
                model.setDate(picked)
            } onDismiss: {
                pickingDate = false
            }
        }
        if model.saveFailed {
            ErrorText(text: L10n.string(.scan_save_failed))
        }
        PrimaryButton(text: L10n.string(.scan_save), enabled: editable) {
            let model = self.model
            Task { await model.save() }
        }
        SecondaryButton(text: L10n.string(.scan_retry), enabled: editable) { model.retry() }
    }
}

/// The system camera (`UIImagePickerController`). The photo is handed over as JPEG bytes in memory and never saved
/// to the photo library or to a file.
private struct CameraPicker: UIViewControllerRepresentable {
    /// `nil` when the user cancelled or the photo could not be encoded.
    let onFinish: @MainActor (Data?) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onFinish: onFinish) }

    func makeUIViewController(context: Context) -> UIImagePickerController {
        let picker = UIImagePickerController()
        picker.sourceType = .camera
        picker.allowsEditing = false
        picker.delegate = context.coordinator
        return picker
    }

    func updateUIViewController(_ uiViewController: UIImagePickerController, context: Context) {}

    @MainActor
    final class Coordinator: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
        private let onFinish: @MainActor (Data?) -> Void

        init(onFinish: @escaping @MainActor (Data?) -> Void) {
            self.onFinish = onFinish
            super.init()
        }

        func imagePickerController(_ picker: UIImagePickerController, didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]) {
            let image = info[.originalImage] as? UIImage
            onFinish(image?.jpegData(compressionQuality: 0.9))
        }

        func imagePickerControllerDidCancel(_ picker: UIImagePickerController) {
            onFinish(nil)
        }
    }
}

// MARK: - Gynecologist report

private enum PeriodEnd: String, Identifiable {
    case from, to

    var id: String { rawValue }
}

struct GynecologistReportScreen: View {
    @State var model: GynecologistReportModel
    let onBack: () -> Void
    @State private var picking: PeriodEnd?

    var body: some View {
        ScreenScroll {
            ScreenTitle(text: L10n.string(.report_title), onBack: onBack)
            SupportingText(text: L10n.string(.report_intro))
            SectionCard {
                SecondaryButton(text: L10n.format(.report_range_button, L10n.string(.report_from_label), L10n.longDate(model.from))) {
                    picking = .from
                }
                SecondaryButton(text: L10n.format(.report_range_button, L10n.string(.report_to_label), L10n.longDate(model.to))) {
                    picking = .to
                }
                if model.rangeInvalid {
                    ErrorText(text: L10n.string(.report_range_invalid))
                }
            }
            .sheet(item: $picking) { end in
                ReportDayPicker(
                    label: L10n.string(end == .from ? .report_from_label : .report_to_label),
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
                if let summary = model.summary {
                    QuestionTitle(text: L10n.string(.report_preview_title))
                    ReportPreview(summary: summary, reports: model.savedReports)
                    if model.exportFailed {
                        ErrorText(text: L10n.string(.report_export_failed))
                    }
                    PrimaryButton(text: L10n.string(.report_share)) { model.prepareShare() }
                    SupportingText(text: L10n.string(.report_share_note))
                } else {
                    AnnouncedText(text: L10n.string(.report_unavailable))
                }
            }
        }
        .task(id: model.period) { await model.load() }
        .sheet(item: Binding(get: { model.shareFile }, set: { if $0 == nil { model.finishShare() } })) { file in
            let model = self.model
            ActivitySheet(url: file.url) { model.finishShare() }
                .presentationDetents([.medium, .large])
        }
        .onDisappear { model.finishShare() }
    }
}

/// The same content as the PDF, on screen: the counts with their icon and word, never colour alone.
private struct ReportPreview: View {
    let summary: ReportSummaryView
    let reports: [MedicalReport]

    var body: some View {
        SectionCard {
            BodyText(text: ReportText.period(summary))
            NoteRow(text: L10n.string(.report_pdf_disclaimer))
        }
        SectionCard {
            QuestionTitle(text: L10n.string(.report_section_adherence))
            BodyText(text: ReportText.adherence(summary))
        }
        SectionCard {
            QuestionTitle(text: L10n.string(.report_section_days))
            ForEach(ReportText.lights, id: \.self) { light in
                HStack(alignment: .center, spacing: Spacing.sm) {
                    StatusIcon(light: light)
                    BodyText(text: ReportText.lightCount(light, summary.count(light)))
                }
                .accessibilityElement(children: .combine)
            }
        }
        SectionCard {
            QuestionTitle(text: L10n.string(.report_section_cycles))
            BodyText(text: ReportText.periodStarts(summary))
            BodyText(text: ReportText.cycleLengths(summary))
        }
        SectionCard {
            QuestionTitle(text: L10n.string(.report_section_pain))
            ForEach(Array(summary.painWeeks.enumerated()), id: \.offset) { _, week in
                BodyText(text: ReportText.painWeek(week))
            }
        }
        SectionCard {
            QuestionTitle(text: L10n.string(.report_section_emergency))
            if summary.emergencyDays.isEmpty {
                BodyText(text: L10n.string(.report_emergency_none))
            } else {
                ForEach(summary.emergencyDays, id: \.self) { day in
                    BodyText(text: L10n.longDate(day))
                }
            }
        }
        SectionCard {
            QuestionTitle(text: L10n.string(.report_section_saved))
            if reports.isEmpty {
                BodyText(text: L10n.string(.report_saved_none))
            } else {
                ForEach(reports) { report in
                    BodyText(text: ReportText.savedEntry(report))
                }
            }
        }
    }
}

/// The system share sheet on the cached PDF. [onFinish] runs once sharing ended, sent or cancelled, and deletes it.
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

// MARK: - Shared pieces

/// A date picker limited to today and earlier, in a sheet whose content scrolls at the largest text sizes.
private struct ReportDayPicker: View {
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
