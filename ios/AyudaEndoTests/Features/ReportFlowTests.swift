@testable import AyudaEndo
import AVFoundation
import PDFKit
import XCTest

/// Phase 9 on iOS (ADR-0008): the report scan (P9-S1, P9-S2), the saved reports (P9-S3) and the gynecologist
/// report (P9-S4, P9-S5). Everything runs on fakes; the PDF is rendered in memory or in a temporary directory.
@MainActor
final class ReportFlowTests: XCTestCase {
    /// 46 letters and digits at confidence 0.9: legible under `ScanRules`, with a day-first date in it.
    private static let legibleLines = [
        RecognizedTextLine(text: "  Hospital Universitario  ", confidence: 0.92),
        RecognizedTextLine(text: "Ecografía transvaginal 12/03/2026", confidence: 0.85),
    ]
    private static let legibleText = "Hospital Universitario\nEcografía transvaginal 12/03/2026"

    private func scanModel(_ app: FakeApp) -> ReportScanModel {
        ReportScanModel(reports: app.reports, recognizer: app.recognizer, clock: app.clock, newId: { "report-id-1" })
    }

    // MARK: Scan

    func testAnIllegibleScanStoresNothingAndAsksForAClearerPhoto() async {
        let app = FakeApp()
        app.recognizer.lines.set([RecognizedTextLine(text: "CA-125 12/03/2026", confidence: 0.99)])
        let model = scanModel(app)

        await model.recognize(Data([1, 2, 3]))

        XCTAssertEqual(model.step, .illegible)
        XCTAssertEqual(model.recognizedText, "", "an illegible scan carries no text")
        XCTAssertFalse(model.dateDetected, "and no date: nothing is guessed")
        model.setTitle("Analítica")
        await model.save()
        XCTAssertEqual(app.reports.store.current, [], "an illegible scan stores nothing")
        XCTAssertFalse(L10n.string(.scan_illegible_body).isEmpty)

        model.retry()
        XCTAssertEqual(model.step, .choose)
    }

    func testAFailedRecognitionIsIllegibleAndStoresNothing() async {
        let app = FakeApp()
        app.recognizer.failure.set(true)
        let model = scanModel(app)

        await model.recognize(Data([1]))

        XCTAssertEqual(model.step, .illegible)
        XCTAssertEqual(model.recognizedText, "")
        XCTAssertEqual(app.reports.store.current, [])
    }

    func testALegibleScanShowsThePreviewThenSavesWithTheConfirmedDate() async {
        let app = FakeApp()
        app.recognizer.lines.set(Self.legibleLines)
        let model = scanModel(app)
        let saved = ValueStore<Int>(0)
        model.onSaved = { saved.set(saved.current + 1) }

        await model.recognize(Data([1]))

        XCTAssertEqual(model.step, .review)
        XCTAssertEqual(model.recognizedText, Self.legibleText)
        let detected = LocalDate(year: 2026, month: 3, day: 12)!
        XCTAssertEqual(model.date, detected, "the date found in the text is only pre-filled")
        XCTAssertTrue(model.dateDetected)
        XCTAssertEqual(app.reports.store.current, [], "nothing is stored before the user saves")

        let confirmed = LocalDate(year: 2026, month: 3, day: 14)!
        model.setDate(confirmed)
        model.setTitle("  Ecografía de marzo  ")
        await model.save()

        XCTAssertEqual(app.reports.store.current, [
            MedicalReport(
                id: "report-id-1",
                title: "Ecografía de marzo",
                reportDate: confirmed,
                recognizedText: Self.legibleText,
                createdAtEpochMs: Int64((app.clock.now().timeIntervalSince1970 * 1000).rounded())
            ),
        ])
        XCTAssertEqual(saved.current, 1)
        XCTAssertFalse(model.saveFailed)
        XCTAssertEqual(app.recognizer.calls.current, 1)
    }

    func testWithoutADateInTheTextTheUserChoosesOne() async {
        let app = FakeApp()
        app.recognizer.lines.set([RecognizedTextLine(text: "Resonancia magnética pélvica con contraste intravenoso", confidence: 0.9)])
        let model = scanModel(app)

        await model.recognize(Data([1]))

        XCTAssertEqual(model.step, .review)
        XCTAssertNil(model.date, "no date is guessed")
        XCTAssertFalse(model.dateDetected)
        model.setTitle("Resonancia")
        await model.save()
        XCTAssertTrue(model.dateMissing)
        XCTAssertEqual(app.reports.store.current, [])

        model.setDate(app.clock.today().adding(days: -2))
        XCTAssertFalse(model.dateMissing)
        await model.save()
        XCTAssertEqual(app.reports.store.current.map(\.reportDate), [app.clock.today().adding(days: -2)])
    }

    func testABlankTitleBlocksSaving() async {
        let app = FakeApp()
        app.recognizer.lines.set(Self.legibleLines)
        let model = scanModel(app)
        await model.recognize(Data([1]))

        model.setTitle("   \n ")
        await model.save()

        XCTAssertTrue(model.titleMissing)
        XCTAssertEqual(model.step, .review)
        XCTAssertEqual(app.reports.store.current, [])

        model.setTitle("Ecografía")
        XCTAssertFalse(model.titleMissing, "typing a title clears the message")
    }

    /// P10-S2: a pasted title with line breaks or tabs becomes one line while the user types, and is saved trimmed.
    func testAPastedTitleWithLineBreaksBecomesOneLine() async {
        let app = FakeApp()
        app.recognizer.lines.set(Self.legibleLines)
        let model = scanModel(app)
        await model.recognize(Data([1]))

        model.setTitle("Ecografía\nmarzo\t2026\n")

        XCTAssertEqual(model.title, "Ecografía marzo 2026 ", "line breaks and tabs become spaces while typing")
        await model.save()
        XCTAssertFalse(model.titleMissing)
        XCTAssertEqual(app.reports.store.current.map(\.title), ["Ecografía marzo 2026"], "saving still trims the ends")
    }

    /// P10-S2: a title is at most `ReportTitle.MAX_LENGTH` (120) characters, cut while the user types.
    func testALongTitleIsCutAt120Characters() async {
        let app = FakeApp()
        app.recognizer.lines.set(Self.legibleLines)
        let model = scanModel(app)
        await model.recognize(Data([1]))

        model.setTitle(String(repeating: "a", count: 200))

        XCTAssertEqual(model.title, String(repeating: "a", count: 120))
        await model.save()
        XCTAssertEqual(app.reports.store.current.map(\.title), [String(repeating: "a", count: 120)])
    }

    /// P10-S3: a restricted camera is handled like a refused one; an allowed or not-yet-asked camera stays offered.
    func testARestrictedCameraIsHandledLikeARefusedOne() {
        XCTAssertTrue(CameraAccess.isBlocked(.denied))
        XCTAssertTrue(CameraAccess.isBlocked(.restricted))
        XCTAssertFalse(CameraAccess.isBlocked(.authorized))
        XCTAssertFalse(CameraAccess.isBlocked(.notDetermined))
    }

    /// P10-S2: a title made only of line breaks and spaces is still blank, so it still blocks saving.
    func testATitleOfOnlyLineBreaksStillBlocksSaving() async {
        let app = FakeApp()
        app.recognizer.lines.set(Self.legibleLines)
        let model = scanModel(app)
        await model.recognize(Data([1]))

        model.setTitle("\n\r\n\t ")
        await model.save()

        XCTAssertEqual(model.title, "     ", "each control character became a space")
        XCTAssertTrue(model.titleMissing)
        XCTAssertEqual(model.step, .review)
        XCTAssertEqual(app.reports.store.current, [])
    }

    func testAFutureDateIsRejected() async {
        let app = FakeApp()
        app.recognizer.lines.set(Self.legibleLines)
        let model = scanModel(app)
        await model.recognize(Data([1]))

        model.setTitle("Ecografía")
        model.setDate(app.clock.today().adding(days: 1))
        await model.save()

        XCTAssertTrue(model.dateInFuture)
        XCTAssertEqual(model.step, .review)
        XCTAssertEqual(app.reports.store.current, [])

        model.setDate(app.clock.today())
        await model.save()
        XCTAssertEqual(app.reports.store.current.map(\.reportDate), [app.clock.today()], "today itself is allowed")
    }

    func testAFailedSaveKeepsTheReviewAndSaysSo() async {
        let app = FakeApp()
        app.recognizer.lines.set(Self.legibleLines)
        let model = scanModel(app)
        await model.recognize(Data([1]))
        app.reports.store.fail(with: InjectedStorageError())

        model.setTitle("Ecografía")
        await model.save()

        XCTAssertTrue(model.saveFailed)
        XCTAssertEqual(model.step, .review)
        XCTAssertEqual(model.recognizedText, Self.legibleText)
    }

    // MARK: Saved reports

    func testTheListShowsReportsNewestFirstAndDeletes() async {
        let app = FakeApp()
        let model = ReportsModel(reports: app.reports)
        let older = Fixtures.report(id: "a", title: "Analítica", on: Fixtures.day.adding(days: -10))
        let newer = Fixtures.report(id: "b", title: "Ecografía", on: Fixtures.day)
        try? await app.reports.save(older)
        try? await app.reports.save(newer)

        let task = Task { await model.observe() }
        await waitUntil("the list") { model.reports.count == 2 }
        XCTAssertEqual(model.reports.map(\.id), ["b", "a"])
        XCTAssertFalse(model.loading)

        await model.delete(id: "b")
        await waitUntil("the deletion") { model.reports.map(\.id) == ["a"] }
        XCTAssertFalse(model.deleteFailed)
        task.cancel()
    }

    // MARK: Gynecologist report

    private func record(_ date: LocalDate, pain: Int, light: TrafficLightValue, status: SafetyStatusValue) -> DailyCheckIn {
        DailyCheckIn(
            date: date,
            checkIn: CheckInValues(painScore: pain, painOnset: nil, energy: 3, bloating: 0, bleedingLevel: .none, symptoms: []),
            note: nil,
            trafficLight: light,
            safetyStatus: status,
            emergencyReasons: status == .emergencyRedirect ? [.fever] : []
        )
    }

    private func reportModel(_ app: FakeApp, files: ReportPdfFiles) -> GynecologistReportModel {
        GynecologistReportModel(checkIns: app.checkIns, profiles: app.profiles, reports: app.reports, clock: app.clock, files: files)
    }

    func testTheReportUsesTheStoredLightAndTheStoredEmergencyOverTheLast90Days() async throws {
        let app = FakeApp()
        let today = app.clock.today()
        // Pain 1 would classify GREEN: the summary must count the light stored with the check-in.
        app.store(record(today.adding(days: -2), pain: 1, light: .red, status: .safe))
        app.store(record(today.adding(days: -1), pain: 4, light: .yellow, status: .emergencyRedirect))
        app.store(record(today, pain: 0, light: .green, status: .safe))
        app.store(record(today.adding(days: -90), pain: 9, light: .red, status: .emergencyRedirect))
        let directory = try TemporaryDirectory()
        defer { directory.remove() }
        let model = reportModel(app, files: ReportPdfFiles(directory: directory.url))

        XCTAssertEqual(model.from, today.adding(days: -89), "the last 90 days, today included")
        XCTAssertEqual(model.to, today)
        await model.load()

        let summary = try XCTUnwrap(model.summary)
        XCTAssertEqual(summary.totalDays, 90)
        XCTAssertEqual(summary.checkInDays, 3, "a day before the period does not count")
        XCTAssertEqual([summary.red, summary.yellow, summary.green], [1, 1, 1])
        XCTAssertEqual(summary.emergencyDays, [today.adding(days: -1)], "emergency = the stored EMERGENCY_REDIRECT status")
        XCTAssertFalse(model.failed)
    }

    func testAReversedPeriodHasNoSummary() async throws {
        let app = FakeApp()
        let today = app.clock.today()
        let directory = try TemporaryDirectory()
        defer { directory.remove() }
        let model = reportModel(app, files: ReportPdfFiles(directory: directory.url))

        model.setTo(today.adding(days: -10))
        model.setFrom(today.adding(days: -5))
        await model.load()

        XCTAssertTrue(model.rangeInvalid)
        XCTAssertNil(model.summary)

        model.setFrom(today.adding(days: 3))
        XCTAssertEqual(model.from, today, "no period ends after today")
    }

    func testANewPeriodDropsTheOldSummarySoItCannotBeShared() async throws {
        let app = FakeApp()
        let today = app.clock.today()
        app.store(record(today, pain: 5, light: .yellow, status: .safe))
        let directory = try TemporaryDirectory()
        defer { directory.remove() }
        let model = reportModel(app, files: ReportPdfFiles(directory: directory.url))
        await model.load()
        XCTAssertNotNil(model.summary)

        model.setFrom(today.adding(days: -30))

        XCTAssertNil(model.summary, "the old period's summary is gone before the new one loads")
        XCTAssertTrue(model.loading)
        model.prepareShare()
        XCTAssertNil(model.shareFile, "nothing to share until the new period loaded")
        await model.load()
        XCTAssertEqual(model.summary?.from, today.adding(days: -30))
    }

    func testSharingWritesATemporaryPdfAndDeletesItAfterwards() async throws {
        let app = FakeApp()
        app.store(record(app.clock.today(), pain: 5, light: .yellow, status: .safe))
        try await app.reports.save(Fixtures.report(title: "Ecografía de control", text: "MARKER-OCR-TEXT-7731"))
        let directory = try TemporaryDirectory()
        defer { directory.remove() }
        let files = ReportPdfFiles(directory: directory.url.appendingPathComponent("reports", isDirectory: true))
        let model = reportModel(app, files: files)
        await model.load()

        model.prepareShare()

        let url = try XCTUnwrap(model.shareFile?.url)
        XCTAssertTrue(FileManager.default.fileExists(atPath: url.path))
        XCTAssertEqual(url.pathExtension, "pdf")
        XCTAssertTrue(url.path.hasPrefix(files.directory.path), "only the report cache directory")
        let text = Self.flatten(PDFDocument(url: url)?.string ?? "")
        XCTAssertTrue(text.contains(Self.flatten("Ecografía de control")))
        XCTAssertFalse(text.contains("MARKER-OCR-TEXT-7731"), "the recognized text never goes into the PDF")

        model.finishShare()
        XCTAssertNil(model.shareFile)
        XCTAssertFalse(FileManager.default.fileExists(atPath: url.path), "the file is deleted once sharing ends")
    }

    // MARK: PDF content (P9-S5)

    func testThePdfStatesTheDisclaimerListsTitlesAndNeverTheRecognizedText() throws {
        let today = Fixtures.day
        let from = today.adding(days: -13)
        // Week 1: pains 4 and 6 (mean 5,0). Week 2: no check-in.
        let records = [
            record(from, pain: 4, light: .yellow, status: .safe),
            record(from.adding(days: 1), pain: 6, light: .red, status: .safe),
        ]
        let summary = try XCTUnwrap(SharedRules.reportSummary(from: from, to: today, lastPeriodStart: nil, records: records))
        let reports = [
            Fixtures.report(id: "a", title: "Resonancia pélvica", on: today.adding(days: -40), text: "MARKER-OCR-TEXT-1"),
            Fixtures.report(id: "b", title: "Analítica general", on: today.adding(days: -3), text: "MARKER-OCR-TEXT-2"),
        ]

        let data = ReportPdf.render(summary: summary, reports: reports, createdOn: today)
        let document = try XCTUnwrap(PDFDocument(data: data))
        let text = Self.flatten(document.string ?? "")

        XCTAssertTrue(text.contains(Self.flatten(L10n.string(.report_pdf_disclaimer))), "self-tracking summary, not a diagnosis")
        XCTAssertTrue(text.contains(Self.flatten("Resonancia pélvica")))
        XCTAssertTrue(text.contains(Self.flatten("Analítica general")))
        XCTAssertTrue(text.contains(Self.flatten(L10n.longDate(today.adding(days: -40)))), "each saved report shows its date")
        XCTAssertFalse(text.contains("MARKER-OCR-TEXT"), "never the recognized text")
        XCTAssertTrue(text.contains(Self.flatten("5,0 / 10")), "pain mean as \"5,0 / 10\"")
        XCTAssertTrue(text.contains(Self.flatten(L10n.format(.report_pain_week_empty, L10n.longDate(from.adding(days: 7))))),
                      "a week without check-ins shows \"—\"")
        XCTAssertTrue(text.contains(Self.flatten(ReportText.lightCount(.red, 1))), "traffic-light counts in words")
        XCTAssertTrue(text.contains(Self.flatten(Labels.status(.red))))
        XCTAssertEqual(document.page(at: 0)?.bounds(for: .mediaBox).size.width ?? 0, 595.2, accuracy: 0.5, "A4")
    }

    func testPainValuesUseTheSpanishDecimalComma() {
        XCTAssertEqual(ReportText.painMean(50), "5,0 / 10")
        XCTAssertEqual(ReportText.painMean(47), "4,7 / 10")
        XCTAssertEqual(ReportText.painMean(100), "10,0 / 10")
        XCTAssertEqual(ReportText.painMax(7), "7 / 10")
    }

    /// PDF text extraction breaks lines where the layout wrapped them, with or without a space: compare without any
    /// whitespace.
    private static func flatten(_ text: String) -> String {
        String(text.unicodeScalars.filter { !CharacterSet.whitespacesAndNewlines.contains($0) })
    }
}
