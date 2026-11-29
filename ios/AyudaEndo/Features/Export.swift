@preconcurrency import Shared
import Foundation
import Observation

// "Exportar mis registros" (R4, ADR-0009), mirroring Android `ExportViewModel.kt`: the user's own check-ins for a
// chosen range, as a PDF or a CSV, shared through the system share sheet. Nothing here reaches the edge, a log or
// analytics (PRIV-1, PRIV-2): the file lives only in one temporary folder that is cleared before each export, when
// sharing ends, at launch and on erase. The app lists the records as they were saved and never interprets them.

/// The two files the screen can make.
enum ExportFormat: String, Sendable, CaseIterable {
    case pdf
    case csv

    var fileExtension: String { rawValue }
}

/// A file waiting in the temporary folder for the share sheet.
struct ExportShareFile: Identifiable, Equatable, Sendable {
    let id = UUID()
    let url: URL
    let format: ExportFormat
}

/// Where an export is written: one temporary folder that only ever holds the file being shared.
struct ExportFiles: Sendable {
    let directory: URL
    /// Folders an earlier version wrote to (the gynecologist PDF); cleared with the export folder.
    var legacyDirectories: [URL] = []

    /// `tmp/exports/`, never backed up and cleared by the system.
    static var temporary: ExportFiles {
        let tmp = FileManager.default.temporaryDirectory
        return ExportFiles(
            directory: tmp.appendingPathComponent("exports", isDirectory: true),
            legacyDirectories: [tmp.appendingPathComponent("reports", isDirectory: true)]
        )
    }

    /// Replaces whatever the folder held (a file left by an interrupted share) with [data].
    func write(_ data: Data, name: String) throws -> URL {
        removeAll()
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let url = directory.appendingPathComponent(name, isDirectory: false)
        try data.write(to: url, options: [.atomic, .completeFileProtection])
        return url
    }

    /// Deletes every earlier export. Best effort: before an export, when sharing ends and at launch.
    func removeAll() {
        for folder in [directory] + legacyDirectories {
            try? FileManager.default.removeItem(at: folder)
        }
    }

    /// For the erase: like [removeAll], but a folder that cannot be removed is reported.
    func deleteAll() throws {
        for folder in [directory] + legacyDirectories where FileManager.default.fileExists(atPath: folder.path) {
            try FileManager.default.removeItem(at: folder)
        }
    }
}

/// "Exportar mis registros" (R4): a range (the last 90 days by default, never after today), the stored days inside it
/// from the shared `ExportRules`, and the file to share. An empty range shows a calm message and shares nothing.
@MainActor
@Observable
final class ExportModel {
    struct Range: Hashable, Sendable {
        let from: LocalDate
        let to: LocalDate
    }

    let today: LocalDate
    private(set) var from: LocalDate
    private(set) var to: LocalDate
    private(set) var loading = true
    private(set) var failed = false
    /// The stored days inside the range, ascending: exactly what both files list.
    private(set) var rows: [ExportDay] = []
    private(set) var exportFailed = false
    private(set) var shareFile: ExportShareFile?

    @ObservationIgnored private let checkIns: any CheckInRepository
    @ObservationIgnored private let files: ExportFiles

    init(checkIns: any CheckInRepository, clock: any AppClock, files: ExportFiles = .temporary) {
        self.checkIns = checkIns
        self.files = files
        let today = clock.today()
        self.today = today
        from = SharedRules.exportDefaultFrom(today: today)
        to = today
    }

    /// Called once the screen appears, never from `init`: SwiftUI may build and drop extra models while a share is
    /// open. A file left from an earlier share is removed, since by now the receiving app has read it.
    func appeared() {
        if shareFile == nil { files.removeAll() }
    }

    /// The `.task(id:)` key: a new range loads its rows again.
    var range: Range { Range(from: from, to: to) }

    var rangeInvalid: Bool { from > to }

    /// A valid range without a single record.
    var empty: Bool { !loading && !failed && !rangeInvalid && rows.isEmpty }

    /// A new range drops the old rows at once, so the old range can never be shared under the new dates.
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
            let records = try await checkIns.range(from: range.from, to: range.to)
            guard !Task.isCancelled, range == self.range else { return }
            rows = SharedRules.exportRows(from: range.from, to: range.to, records: records)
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

    /// Writes the shown rows as [format] into the temporary folder the share sheet will offer. Nothing is uploaded.
    func prepareShare(_ format: ExportFormat) {
        guard !loading, !failed, !rangeInvalid, !rows.isEmpty, shareFile == nil else { return }
        exportFailed = false
        let data: Data
        switch format {
        case .pdf: data = ExportPdf.render(from: from, to: to, rows: rows)
        case .csv: data = Data(SharedRules.exportCsv(rows).utf8)
        }
        do {
            let url = try files.write(data, name: "mis-registros-\(from.iso)-\(to.iso).\(format.fileExtension)")
            shareFile = ExportShareFile(url: url, format: format)
        } catch {
            // Never logged: the message could name the file. Nothing half-written is left behind.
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
