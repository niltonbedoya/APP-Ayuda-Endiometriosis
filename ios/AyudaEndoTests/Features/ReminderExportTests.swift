@testable import AyudaEndo
@preconcurrency import Shared
import PDFKit
import XCTest

/// "Exportar recordatorios" (S4, S6) on fakes, mirroring Android's reminder export tests: the PDF "Mis recordatorios"
/// with the four shared columns and no summary, written to the records export's single temporary folder and deleted
/// before each export, when sharing ends and when the screen opens. Reminders never enter "Exportar mis registros".
/// The fixed clock is Saturday 2026-11-28 (epoch day 20785).
@MainActor
final class ReminderExportTests: XCTestCase {
    private func entry(_ id: String, _ name: String, day: Int, minute: Int, markedDay: Int? = nil, markedMinute: Int) -> ReminderLogValue {
        ReminderLogValue(
            reminderId: id,
            name: name,
            scheduledDay: day,
            scheduledMinute: minute,
            markedDay: markedDay ?? day,
            markedMinute: markedMinute,
            key: "\(id):\(day):\(minute)"
        )
    }

    private func exportModel(_ app: FakeApp) -> ReminderExportModel {
        ReminderExportModel(log: app.reminderLog, clock: app.clock, files: app.exportFiles)
    }

    private func plantStrayFile(in files: ExportFiles) throws -> URL {
        try FileManager.default.createDirectory(at: files.directory, withIntermediateDirectories: true)
        let stray = files.directory.appendingPathComponent("olvidado.pdf", isDirectory: false)
        try Data("viejo".utf8).write(to: stray)
        return stray
    }

    private func contents(of files: ExportFiles) -> [String] {
        (try? FileManager.default.contentsOfDirectory(atPath: files.directory.path)) ?? []
    }

    // MARK: Range and rows

    func testTheDefaultRangeIsTheLast90DaysAndRowsFollowTheSharedOrder() async {
        let app = FakeApp()
        defer { app.exportFiles.removeAll() }
        let today = app.clock.today()
        app.reminderLog.store.set([
            entry("b", "Zumo", day: today.epochDay, minute: 480, markedMinute: 485),
            entry("a", "Agua", day: today.epochDay - 1, minute: 1200, markedMinute: 1210),
            entry("a", "Agua", day: today.epochDay - 1, minute: 480, markedMinute: 482),
            entry("z", "Fuera", day: today.epochDay - 90, minute: 480, markedMinute: 480),
        ])
        let model = exportModel(app)

        XCTAssertEqual(model.from, today.adding(days: -89), "the last 90 days, today included")
        XCTAssertEqual(model.to, today)
        await model.load()

        XCTAssertEqual(model.rows.map(\.key), ["a:20784:480", "a:20784:1200", "b:20785:480"], "by date and time, the day before the range left out")
        XCTAssertFalse(model.empty)
        XCTAssertFalse(model.failed)
    }

    func testAnEmptyRangeShowsTheCalmMessageAndWritesNoFile() async {
        let app = FakeApp()
        defer { app.exportFiles.removeAll() }
        let model = exportModel(app)
        await model.load()

        XCTAssertTrue(model.empty)
        XCTAssertFalse(L10n.string(.reminders_export_empty).isEmpty)
        model.prepareShare()
        XCTAssertNil(model.shareFile)
        XCTAssertEqual(contents(of: app.exportFiles), [])
    }

    func testAReversedRangeIsInvalidAndNoEndIsAfterToday() async {
        let app = FakeApp()
        defer { app.exportFiles.removeAll() }
        let today = app.clock.today()
        app.reminderLog.store.set([entry("a", "Agua", day: today.epochDay - 7, minute: 480, markedMinute: 482)])
        let model = exportModel(app)

        model.setTo(today.adding(days: -10))
        model.setFrom(today.adding(days: -5))
        await model.load()

        XCTAssertTrue(model.rangeInvalid)
        XCTAssertEqual(model.rows, [])
        XCTAssertFalse(model.empty, "an invalid range says so, not that it is empty")
        model.prepareShare()
        XCTAssertNil(model.shareFile)

        model.setFrom(today.adding(days: 3))
        XCTAssertEqual(model.from, today, "no range starts after today")
    }

    func testAnUnreadableLogSaysItIsUnavailable() async {
        let app = FakeApp()
        defer { app.exportFiles.removeAll() }
        app.reminderLog.store.fail(with: InjectedStorageError())
        let model = exportModel(app)
        await model.load()

        XCTAssertTrue(model.failed)
        XCTAssertFalse(model.empty)
        model.prepareShare()
        XCTAssertNil(model.shareFile)
    }

    // MARK: The PDF

    func testThePdfHasTheFourSharedColumnsAndNoSummary() {
        let today = LocalDate(epochDay: 20785)
        let rows = SharedRules.reminderExportRows(from: today.adding(days: -1), to: today, entries: [
            entry("c", "Tarde", day: 20784, minute: 1430, markedDay: 20785, markedMinute: 15),
            entry("a", "Agua", day: 20784, minute: 480, markedMinute: 482),
        ])

        let content = ReminderExportPdf.content(from: today.adding(days: -1), to: today, rows: rows)

        XCTAssertEqual(SharedRules.reminderExportColumns, ["date", "scheduled_time", "name", "marked_time"])
        XCTAssertEqual(ReminderExportPdf.columns.count, SharedRules.reminderExportColumns.count, "one header per shared column")
        XCTAssertEqual(content.title, "Mis recordatorios")
        XCTAssertEqual(content.header, ["Fecha", "Hora prevista", "Nombre", "Marcado a las"])
        XCTAssertEqual(content.rows, [
            ["2026-11-27", "08:00", "Agua", "08:02"],
            ["2026-11-27", "23:50", "Tarde", "2026-11-28 00:15"],
        ], "one row per marked occurrence, nothing else")
    }

    func testThePdfIsSharedFromTheExportFolderAndDeletedWhenSharingEnds() async throws {
        let app = FakeApp()
        defer { app.exportFiles.removeAll() }
        let today = app.clock.today()
        app.reminderLog.store.set([entry("a", "Agua con limón", day: today.epochDay, minute: 480, markedMinute: 482)])
        let model = exportModel(app)
        await model.load()

        model.prepareShare()

        let file = try XCTUnwrap(model.shareFile)
        XCTAssertEqual(file.format, .pdf)
        XCTAssertEqual(file.url.lastPathComponent, "mis-recordatorios-\(today.adding(days: -89).iso)-\(today.iso).pdf")
        XCTAssertEqual(file.url.deletingLastPathComponent().resolvingSymlinksInPath().path, app.exportFiles.directory.resolvingSymlinksInPath().path)
        let document = try XCTUnwrap(PDFDocument(url: file.url))
        let text = Self.flatten(document.string ?? "")
        XCTAssertTrue(text.contains(Self.flatten(L10n.string(.reminders_pdf_title))))
        XCTAssertTrue(text.contains(Self.flatten(L10n.format(.export_pdf_range, L10n.longDate(model.from), L10n.longDate(model.to)))))
        for header in ReminderExportPdf.columns {
            XCTAssertTrue(text.contains(Self.flatten(L10n.string(header))), header.rawValue)
        }
        XCTAssertTrue(text.contains(Self.flatten("Agua con limón")))
        XCTAssertTrue(text.contains("08:02"))
        XCTAssertFalse(text.contains("%"), "no percentage or adherence figure")

        model.finishShare()
        XCTAssertNil(model.shareFile)
        XCTAssertFalse(FileManager.default.fileExists(atPath: file.url.path), "the file is deleted once sharing ends")
    }

    func testEachExportFirstDeletesEveryEarlierFile() async throws {
        let app = FakeApp()
        defer { app.exportFiles.removeAll() }
        app.reminderLog.store.set([entry("a", "Agua", day: app.clock.today().epochDay, minute: 480, markedMinute: 482)])
        let model = exportModel(app)
        await model.load()
        let stray = try plantStrayFile(in: app.exportFiles)

        model.prepareShare()

        XCTAssertFalse(FileManager.default.fileExists(atPath: stray.path))
        XCTAssertEqual(contents(of: app.exportFiles), [try XCTUnwrap(model.shareFile).url.lastPathComponent])
    }

    func testOpeningTheScreenDeletesEveryLeftoverExport() throws {
        let app = FakeApp()
        defer { app.exportFiles.removeAll() }
        let stray = try plantStrayFile(in: app.exportFiles)

        let model = exportModel(app)
        XCTAssertTrue(FileManager.default.fileExists(atPath: stray.path), "building a model has no side effect")

        model.appeared()

        XCTAssertFalse(FileManager.default.fileExists(atPath: stray.path))
    }

    // MARK: S6

    /// Reminders never enter "Exportar mis registros": its CSV and PDF list check-ins only.
    func testTheRecordsExportNeverListsAReminder() async throws {
        let app = FakeApp()
        defer { app.exportFiles.removeAll() }
        let today = app.clock.today()
        app.store(DailyCheckIn(
            date: today,
            checkIn: CheckInValues(discomfort: 2, energy: 3, bloating: 1, flowLevel: .none),
            note: nil,
            trafficLight: .green
        ))
        app.reminderLog.store.set([entry("a", "Paseo al sol", day: today.epochDay, minute: 480, markedMinute: 482)])
        let model = ExportModel(checkIns: app.checkIns, clock: app.clock, files: app.exportFiles)
        await model.load()

        model.prepareShare(.csv)
        let csv = try String(contentsOf: try XCTUnwrap(model.shareFile).url, encoding: .utf8)
        model.finishShare()
        model.prepareShare(.pdf)
        let pdf = Self.flatten(PDFDocument(url: try XCTUnwrap(model.shareFile).url)?.string ?? "")
        model.finishShare()

        XCTAssertFalse(csv.contains("Paseo al sol"))
        XCTAssertFalse(pdf.contains(Self.flatten("Paseo al sol")))
        XCTAssertFalse(pdf.contains(Self.flatten(L10n.string(.reminders_pdf_title))))
    }

    private static func flatten(_ text: String) -> String {
        String(text.unicodeScalars.filter { !CharacterSet.whitespacesAndNewlines.contains($0) })
    }
}
