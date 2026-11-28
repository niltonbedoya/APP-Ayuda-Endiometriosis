import Foundation
import Observation

// "Informes" (Phase 9, ADR-0008), mirroring Android `ReportViewModels.kt`: scan a medical report on the device, keep
// its text, and prepare a summary PDF for the gynecologist. Nothing here reaches the edge, a log or analytics
// (PRIV-1, PRIV-2): the photo lives only in memory while Vision reads it, the text only in the encrypted database,
// and the PDF only in a temporary file that is deleted once sharing ends. The app never interprets a value.

// MARK: - Swift views of the shared scan and report results

/// The shared `ScanResult` (P9-S1): an illegible scan carries no text and no date.
struct ScanOutcome: Equatable, Sendable {
    var isLegible: Bool
    var text: String
    /// Only a suggestion the user confirms or changes.
    var detectedDate: LocalDate?

    static let illegible = ScanOutcome(isLegible: false, text: "", detectedDate: nil)
}

/// The shared `PainWeek`: seven days from [start] (the last week may be shorter).
struct PainWeekView: Equatable, Sendable {
    var start: LocalDate
    /// Days with a check-in in this week.
    var days: Int
    /// Mean VAS x 10, rounded half up; `nil` without check-ins.
    var meanPainTenths: Int?
    var maxPain: Int?
}

/// The shared `ReportSummary` (P9-S4). It describes the period; it never interprets it.
struct ReportSummaryView: Equatable, Sendable {
    var from: LocalDate
    var to: LocalDate
    var totalDays: Int
    var checkInDays: Int
    var adherencePercent: Int
    var red: Int
    var yellow: Int
    var green: Int
    var periodStarts: [LocalDate]
    var cycleLengths: [Int]
    var painWeeks: [PainWeekView]
    var emergencyDays: [LocalDate]

    func count(_ light: TrafficLightValue) -> Int {
        switch light {
        case .red: return red
        case .yellow: return yellow
        case .green: return green
        }
    }
}

// MARK: - Copy shared by the screen and the PDF

/// The report sentences, from string resources only, in the copy's locale (dates "28 de noviembre de 2026", pain
/// "5,0 / 10"). The screen summary and the PDF word everything the same way.
enum ReportText {
    /// Red first: the order the counts are listed in.
    static let lights: [TrafficLightValue] = [.red, .yellow, .green]

    static func period(_ summary: ReportSummaryView) -> String {
        L10n.format(.report_pdf_period, L10n.longDate(summary.from), L10n.longDate(summary.to))
    }

    static func adherence(_ summary: ReportSummaryView) -> String {
        L10n.format(.report_adherence, summary.checkInDays, summary.totalDays, summary.adherencePercent)
    }

    /// "Día de crisis: 5 días": the status word, never a colour alone.
    static func lightCount(_ light: TrafficLightValue, _ count: Int) -> String {
        L10n.format(.report_light_count, Labels.status(light), L10n.plural(.days_count, count))
    }

    static func periodStarts(_ summary: ReportSummaryView) -> String {
        guard !summary.periodStarts.isEmpty else { return L10n.string(.report_period_starts_none) }
        return L10n.format(.report_period_starts, list(summary.periodStarts.map { L10n.longDate($0) }))
    }

    static func cycleLengths(_ summary: ReportSummaryView) -> String {
        guard !summary.cycleLengths.isEmpty else { return L10n.string(.report_cycle_lengths_none) }
        return L10n.format(.report_cycle_lengths, list(summary.cycleLengths.map { L10n.plural(.days_count, $0) }))
    }

    /// "Semana del 1 de septiembre de 2026: media 5,0 / 10, máximo 7 / 10, 4 días con registro", or "…: —".
    static func painWeek(_ week: PainWeekView) -> String {
        let start = L10n.longDate(week.start)
        guard let mean = week.meanPainTenths, let highest = week.maxPain else {
            return L10n.format(.report_pain_week_empty, start)
        }
        return L10n.format(.report_pain_week, start, painMean(mean), painMax(highest), L10n.plural(.report_checkin_days, week.days))
    }

    /// Tenths of a VAS point as "5,0 / 10".
    static func painMean(_ tenths: Int) -> String {
        let formatter = NumberFormatter()
        formatter.locale = L10n.locale
        formatter.numberStyle = .decimal
        formatter.minimumFractionDigits = 1
        formatter.maximumFractionDigits = 1
        let value = formatter.string(from: NSNumber(value: Double(tenths) / 10)) ?? String(Double(tenths) / 10)
        return L10n.format(.report_pain_value, value)
    }

    /// A whole VAS score as "7 / 10".
    static func painMax(_ score: Int) -> String {
        L10n.format(.report_pain_value, String(score))
    }

    /// "Ecografía de control: 12 de marzo de 2026". Title and date only: never the recognized text.
    static func savedEntry(_ report: MedicalReport) -> String {
        L10n.format(.report_saved_entry, report.title, L10n.longDate(report.reportDate))
    }

    static func generated(_ day: LocalDate) -> String {
        L10n.format(.report_pdf_generated, L10n.longDate(day))
    }

    static func list(_ items: [String]) -> String {
        items.joined(separator: L10n.string(.list_separator))
    }
}

// MARK: - Saved reports

/// The saved reports list (title and date, newest first) with deletion.
@MainActor
@Observable
final class ReportsModel {
    private(set) var reports: [MedicalReport] = []
    private(set) var loading = true
    private(set) var failed = false
    private(set) var deleteFailed = false

    @ObservationIgnored private let repository: any MedicalReportRepository

    init(reports: any MedicalReportRepository) {
        repository = reports
    }

    func observe() async {
        do {
            for try await list in repository.observeAll() {
                reports = list
                loading = false
                failed = false
            }
        } catch {
            // Never logged: the error could describe stored content (PRIV-1).
            if Task.isCancelled { return }
            loading = false
            failed = true
        }
    }

    /// Call only after the user confirmed.
    func delete(id: String) async {
        deleteFailed = false
        do {
            try await repository.delete(id: id)
        } catch {
            deleteFailed = !(error is CancellationError)
        }
    }
}

// MARK: - Scan

enum ReportScanStep: Equatable, Sendable {
    /// Camera or photo picker.
    case choose
    /// Vision is reading the photo on the device.
    case recognizing
    /// The `isLegible` contract failed: nothing is stored, the user can try another photo.
    case illegible
    /// The recognized text, the title and the date before saving.
    case review
    case saving
}

/// "Escanear informe" (P9-S2): photo → on-device text → title (required) + date (suggested from the text, never after
/// today) → save. Legibility and the date suggestion come from the shared `ScanRules`; nothing is extracted or judged.
@MainActor
@Observable
final class ReportScanModel {
    private(set) var step: ReportScanStep = .choose
    /// The recognized text, only for a legible scan.
    private(set) var recognizedText = ""
    private(set) var title = ""
    /// `nil` until a date was found in the text or chosen by the user: no date is guessed.
    private(set) var date: LocalDate?
    private(set) var titleMissing = false
    private(set) var dateMissing = false
    private(set) var dateInFuture = false
    private(set) var saveFailed = false

    /// Called once a report was saved (the screen closes).
    @ObservationIgnored var onSaved: (@MainActor () -> Void)?

    @ObservationIgnored private let reports: any MedicalReportRepository
    @ObservationIgnored private let recognizer: any TextRecognizer
    @ObservationIgnored private let clock: any AppClock
    @ObservationIgnored private let newId: @Sendable () -> String
    @ObservationIgnored private var detectedDate: LocalDate?

    init(
        reports: any MedicalReportRepository,
        recognizer: any TextRecognizer,
        clock: any AppClock,
        newId: @escaping @Sendable () -> String = { UUID().uuidString }
    ) {
        self.reports = reports
        self.recognizer = recognizer
        self.clock = clock
        self.newId = newId
    }

    var today: LocalDate { clock.today() }

    /// True while the date shown is the one found in the text (the screen says so).
    var dateDetected: Bool { date != nil && date == detectedDate }

    /// Reads [image] on the device. A failed or illegible read stores nothing and keeps no text.
    func recognize(_ image: Data) async {
        guard step == .choose || step == .illegible else { return }
        clear()
        step = .recognizing
        let lines: [RecognizedTextLine]
        do {
            lines = try await recognizer.recognize(image)
        } catch is CancellationError {
            step = .choose
            return
        } catch {
            // An image that cannot be read is an illegible scan: nothing is guessed. Not logged.
            lines = []
        }
        let outcome = SharedRules.evaluateScan(lines, today: clock.today())
        guard outcome.isLegible else {
            step = .illegible
            return
        }
        recognizedText = outcome.text
        detectedDate = outcome.detectedDate
        date = outcome.detectedDate
        step = .review
    }

    /// The picked photo could not be loaded: the same calm retry as an illegible scan.
    func unreadable() {
        guard step == .choose || step == .illegible else { return }
        clear()
        step = .illegible
    }

    /// Back to the camera or picker; the previous text is forgotten.
    func retry() {
        guard step != .saving, step != .recognizing else { return }
        clear()
        step = .choose
    }

    /// P10-S2: the shared title rule is applied while the user types, so a pasted block stays one short line.
    func setTitle(_ value: String) {
        title = SharedRules.reportTitleInput(value)
        titleMissing = false
        saveFailed = false
    }

    func setDate(_ value: LocalDate) {
        date = value
        dateMissing = false
        dateInFuture = false
        saveFailed = false
    }

    /// Saves only a legible scan with a non-blank title and a date that is not after today.
    func save() async {
        guard step == .review else { return }
        let trimmed = title.trimmingCharacters(in: .whitespacesAndNewlines)
        let today = clock.today()
        titleMissing = trimmed.isEmpty
        dateMissing = date == nil
        dateInFuture = date.map { $0 > today } ?? false
        guard !titleMissing, !dateInFuture, let chosen = date else { return }
        step = .saving
        saveFailed = false
        let report = MedicalReport(
            id: newId(),
            title: trimmed,
            reportDate: chosen,
            recognizedText: recognizedText,
            createdAtEpochMs: Int64((clock.now().timeIntervalSince1970 * 1000).rounded())
        )
        do {
            try await reports.save(report)
        } catch {
            // Not logged: it could carry the report text (PRIV-1).
            step = .review
            saveFailed = !(error is CancellationError)
            return
        }
        clear()
        step = .choose
        onSaved?()
    }

    private func clear() {
        recognizedText = ""
        title = ""
        date = nil
        detectedDate = nil
        titleMissing = false
        dateMissing = false
        dateInFuture = false
        saveFailed = false
    }
}

// MARK: - Gynecologist report

/// A PDF waiting in the cache for the share sheet.
struct ReportShareFile: Identifiable, Equatable, Sendable {
    let id = UUID()
    let url: URL
}

/// Where the PDF is written: one cache directory that only ever holds the file being shared (P9-S5).
struct ReportPdfFiles: Sendable {
    let directory: URL

    /// `tmp/reports/`, never backed up and cleared by the system.
    static var temporary: ReportPdfFiles {
        ReportPdfFiles(directory: FileManager.default.temporaryDirectory.appendingPathComponent("reports", isDirectory: true))
    }

    /// Replaces whatever the directory held (a file left by an interrupted share) with [data].
    func write(_ data: Data, name: String) throws -> URL {
        removeAll()
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let url = directory.appendingPathComponent(name, isDirectory: false)
        try data.write(to: url, options: [.atomic, .completeFileProtection])
        return url
    }

    func remove(_ url: URL) {
        try? FileManager.default.removeItem(at: url)
    }

    func removeAll() {
        try? FileManager.default.removeItem(at: directory)
    }

    /// For the erase: like [removeAll], but a directory that cannot be removed is reported.
    func deleteAll() throws {
        guard FileManager.default.fileExists(atPath: directory.path) else { return }
        try FileManager.default.removeItem(at: directory)
    }
}

/// "Informe para tu ginecóloga" (P9-S4, P9-S5): a period (the last 90 days by default, never after today), the
/// shared summary of the stored check-ins, the saved report titles and dates, and the PDF to share.
@MainActor
@Observable
final class GynecologistReportModel {
    struct Period: Hashable, Sendable {
        let from: LocalDate
        let to: LocalDate
    }

    let today: LocalDate
    private(set) var from: LocalDate
    private(set) var to: LocalDate
    private(set) var loading = true
    private(set) var failed = false
    private(set) var summary: ReportSummaryView?
    /// Shown by title and date only.
    private(set) var savedReports: [MedicalReport] = []
    private(set) var exportFailed = false
    private(set) var shareFile: ReportShareFile?

    @ObservationIgnored private let checkIns: any CheckInRepository
    @ObservationIgnored private let profiles: any ProfileRepository
    @ObservationIgnored private let reports: any MedicalReportRepository
    @ObservationIgnored private let files: ReportPdfFiles

    init(
        checkIns: any CheckInRepository,
        profiles: any ProfileRepository,
        reports: any MedicalReportRepository,
        clock: any AppClock,
        files: ReportPdfFiles = .temporary
    ) {
        self.checkIns = checkIns
        self.profiles = profiles
        self.reports = reports
        self.files = files
        let today = clock.today()
        self.today = today
        from = SharedRules.reportDefaultFrom(today: today)
        to = today
    }

    /// The `.task(id:)` key: a new period loads a new summary.
    var period: Period { Period(from: from, to: to) }

    var rangeInvalid: Bool { from > to }

    /// A new period drops the old summary at once, so the old period can never be shared under the new dates.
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

    /// Only for a changed period: the screen's `.task(id: period)` then loads it again.
    private func startLoading() {
        summary = nil
        failed = false
        exportFailed = false
        loading = true
    }

    func load() async {
        let period = self.period
        guard period.from <= period.to else {
            summary = nil
            failed = false
            loading = false
            return
        }
        do {
            // Earlier check-ins only tell the shared rule whether a bleeding day inside the period starts a period.
            let records = try await checkIns.range(from: period.from.adding(days: -SharedRules.lookbackDays), to: period.to)
            let profile = try await profiles.get()
            let saved = try await reports.all()
            guard !Task.isCancelled, period == self.period else { return }
            let built = SharedRules.reportSummary(from: period.from, to: period.to, lastPeriodStart: profile?.lastPeriodStart, records: records)
            summary = built
            savedReports = saved
            failed = built == nil
            loading = false
        } catch {
            // Never logged (PRIV-1).
            guard !Task.isCancelled, period == self.period else { return }
            summary = nil
            failed = true
            loading = false
        }
    }

    /// Draws the PDF into the cache file the share sheet will offer. Nothing is uploaded.
    func prepareShare() {
        guard let summary, shareFile == nil else { return }
        exportFailed = false
        let data = ReportPdf.render(summary: summary, reports: savedReports, createdOn: today)
        do {
            shareFile = ReportShareFile(url: try files.write(data, name: "marea-\(summary.from.iso)-\(summary.to.iso).pdf"))
        } catch {
            exportFailed = true
        }
    }

    /// Sharing ended (sent, saved or cancelled): the file is deleted.
    func finishShare() {
        if let shareFile { files.remove(shareFile.url) }
        shareFile = nil
    }
}
