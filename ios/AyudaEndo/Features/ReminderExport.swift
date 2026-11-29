import Foundation
import Observation

// "Exportar recordatorios" (S4): the PDF "Mis recordatorios", a plain table of what the user marked "Hecho" in a chosen
// range, with no summary, percentage or adherence figure. It follows the records-export file rules of M2: it is
// written to the same single temporary folder (`ExportFiles`), shared only through the system share sheet, and
// deleted before each export, when sharing ends, when the screen opens, at launch and on erase. Reminders never enter
// "Exportar mis registros" or any edge request (S6).

/// "Exportar recordatorios": a range (the last 90 days by default, never after today), the log rows inside it from the
/// shared `ReminderExportRules`, and the PDF to share. An empty range shows a calm message and shares nothing.
@MainActor
@Observable
final class ReminderExportModel {
    let today: LocalDate
    private(set) var from: LocalDate
    private(set) var to: LocalDate
    private(set) var loading = true
    private(set) var failed = false
    /// The entries inside the range, in table order: exactly what the PDF lists.
    private(set) var rows: [ReminderLogValue] = []
    private(set) var exportFailed = false
    private(set) var shareFile: ExportShareFile?

    @ObservationIgnored private let log: any ReminderLogRepository
    @ObservationIgnored private let files: ExportFiles

    init(log: any ReminderLogRepository, clock: any AppClock, files: ExportFiles) {
        self.log = log
        self.files = files
        let today = clock.today()
        self.today = today
        from = SharedRules.reminderExportDefaultFrom(today: today)
        to = today
    }

    /// Called once the screen appears: a file left by an earlier share is removed.
    func appeared() {
        if shareFile == nil { files.removeAll() }
    }

    /// The `.task(id:)` key: a new range loads its rows again.
    var range: ExportModel.Range { ExportModel.Range(from: from, to: to) }

    var rangeInvalid: Bool { from > to }

    var empty: Bool { !loading && !failed && !rangeInvalid && rows.isEmpty }

    func setFrom(_ value: LocalDate) {
        let next = min(value, today)
        guard next != from else { return }
        from = next
        startLoading()
    }

    func setTo(_ value: LocalDate) {
        let next = min(value, today)
        guard next != to else { return }
        to = next
        startLoading()
    }

    private func startLoading() {
        rows = []
        failed = false
        exportFailed = false
        loading = true
    }

    func load() async {
        let range = self.range
        guard range.from <= range.to else {
            rows = []
            failed = false
            loading = false
            return
        }
        do {
            let entries = try await log.entries(scheduledFrom: range.from.epochDay, to: range.to.epochDay)
            guard !Task.isCancelled, range == self.range else { return }
            rows = SharedRules.reminderExportRows(from: range.from, to: range.to, entries: entries)
            failed = false
            loading = false
        } catch {
            // Never logged: the error could describe stored content (PRIV-1).
            guard !Task.isCancelled, range == self.range else { return }
            rows = []
            failed = true
            loading = false
        }
    }

    /// Writes the shown rows as the PDF into the temporary folder the share sheet will offer. Nothing is uploaded.
    func prepareShare() {
        guard !loading, !failed, !rangeInvalid, !rows.isEmpty, shareFile == nil else { return }
        exportFailed = false
        let data = ReminderExportPdf.render(from: from, to: to, rows: rows)
        do {
            let url = try files.write(data, name: "mis-recordatorios-\(from.iso)-\(to.iso).pdf")
            shareFile = ExportShareFile(url: url, format: .pdf)
        } catch {
            files.removeAll()
            exportFailed = true
        }
    }

    /// Sharing ended (sent, saved or cancelled): the file is deleted.
    func finishShare() {
        if shareFile != nil { files.removeAll() }
        shareFile = nil
    }
}

/// The "Mis recordatorios" PDF: the title, the range, and the four columns "Fecha", "Hora prevista", "Nombre" and
/// "Marcado a las", one row per marked occurrence, with the shared cells (ISO date, `HH:mm`, the name as marked, and
/// the marked time, dated when it was another day). Drawn by the records export's renderer.
@MainActor
enum ReminderExportPdf {
    /// The headers for the shared column keys, in table order.
    static let columns: [L10nKey] = [.reminders_column_date, .reminders_column_scheduled, .reminders_column_name, .reminders_column_marked]

    static let columnWeights: [CGFloat] = [1.2, 1, 2.6, 1.6]

    static func content(from: LocalDate, to: LocalDate, rows: [ReminderLogValue]) -> ExportPdf.Content {
        ExportPdf.Content(
            title: L10n.string(.reminders_pdf_title),
            intro: L10n.format(.export_pdf_range, L10n.longDate(from), L10n.longDate(to)),
            header: columns.map { L10n.string($0) },
            rows: rows.map(SharedRules.reminderExportCells)
        )
    }

    static func render(from: LocalDate, to: LocalDate, rows: [ReminderLogValue]) -> Data {
        ExportPdf.render(content(from: from, to: to, rows: rows), columnWeights: columnWeights)
    }
}
