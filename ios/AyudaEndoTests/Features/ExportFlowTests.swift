@testable import AyudaEndo
@preconcurrency import Shared
import PDFKit
import XCTest

/// "Exportar mis registros" on iOS (R4, ADR-0009), mirroring Android `ExportViewModelTest`, `ExportPdfTest` and
/// `ExportFilesTest`: the stored days of a range as a PDF or a CSV, written to one temporary folder that is cleared
/// before each export, when sharing ends, when the screen opens and at launch. Everything runs on fakes.
@MainActor
final class ExportFlowTests: XCTestCase {
    private func record(_ date: LocalDate, pain: Int, light: TrafficLightValue, bleeding: BleedingLevelValue = .none, note: String? = nil) -> DailyCheckIn {
        DailyCheckIn(
            date: date,
            checkIn: CheckInValues(painScore: pain, energy: 3, bloating: 1, bleedingLevel: bleeding),
            note: note,
            trafficLight: light
        )
    }

    private func exportModel(_ app: FakeApp) -> ExportModel {
        ExportModel(checkIns: app.checkIns, clock: app.clock, files: app.exportFiles)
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

    func testTheDefaultRangeIsTheLast90DaysAndListsOnlyStoredDaysAscending() async {
        let app = FakeApp()
        defer { app.exportFiles.removeAll() }
        let today = app.clock.today()
        app.store(record(today, pain: 0, light: .green))
        app.store(record(today.adding(days: -2), pain: 6, light: .red, note: "cena ligera"))
        app.store(record(today.adding(days: -90), pain: 9, light: .red))
        let model = exportModel(app)

        XCTAssertEqual(model.from, today.adding(days: -89), "the last 90 days, today included")
        XCTAssertEqual(model.to, today)
        await model.load()

        XCTAssertEqual(model.rows.map { Int($0.epochDay) }, [today.adding(days: -2).epochDay, today.epochDay], "ascending, the day before the range left out")
        XCTAssertEqual(model.rows.first?.note, "cena ligera")
        XCTAssertEqual(model.rows.first?.trafficLight.name, "RED", "the light stored with the check-in")
        XCTAssertFalse(model.failed)
        XCTAssertFalse(model.empty)
    }

    func testAnEmptyRangeShowsTheCalmMessageAndSharesNothing() async {
        let app = FakeApp()
        defer { app.exportFiles.removeAll() }
        let model = exportModel(app)
        await model.load()

        XCTAssertTrue(model.empty)
        XCTAssertFalse(L10n.string(.export_empty).isEmpty)
        model.prepareShare(.csv)
        model.prepareShare(.pdf)
        XCTAssertNil(model.shareFile)
        XCTAssertEqual(contents(of: app.exportFiles), [], "no file is written for an empty range")
    }

    func testAReversedRangeIsInvalidAndNoEndIsAfterToday() async {
        let app = FakeApp()
        defer { app.exportFiles.removeAll() }
        let today = app.clock.today()
        app.store(record(today.adding(days: -7), pain: 2, light: .green))
        let model = exportModel(app)

        model.setTo(today.adding(days: -10))
        model.setFrom(today.adding(days: -5))
        await model.load()

        XCTAssertTrue(model.rangeInvalid)
        XCTAssertEqual(model.rows.count, 0)
        XCTAssertFalse(model.empty, "an invalid range says so, not that it is empty")
        model.prepareShare(.csv)
        XCTAssertNil(model.shareFile)

        model.setFrom(today.adding(days: 3))
        XCTAssertEqual(model.from, today, "no range starts after today")
    }

    func testANewRangeDropsTheOldRowsSoTheyCannotBeShared() async {
        let app = FakeApp()
        defer { app.exportFiles.removeAll() }
        let today = app.clock.today()
        app.store(record(today, pain: 5, light: .yellow))
        let model = exportModel(app)
        await model.load()
        XCTAssertEqual(model.rows.count, 1)

        model.setFrom(today.adding(days: -30))

        XCTAssertEqual(model.rows.count, 0, "the old range's rows are gone before the new ones load")
        XCTAssertTrue(model.loading)
        model.prepareShare(.csv)
        XCTAssertNil(model.shareFile, "nothing to share until the new range loaded")
        await model.load()
        XCTAssertEqual(model.rows.count, 1)
    }

    func testUnreadableRecordsSayTheyAreUnavailable() async {
        let app = FakeApp()
        defer { app.exportFiles.removeAll() }
        app.checkIns.records.fail(with: InjectedStorageError())
        let model = exportModel(app)
        await model.load()

        XCTAssertTrue(model.failed)
        XCTAssertFalse(model.empty)
        model.prepareShare(.pdf)
        XCTAssertNil(model.shareFile)
    }

    // MARK: Files

    func testTheCsvIsTheSharedRuleBytesInUtf8WithItsBomAndIsDeletedWhenSharingEnds() async throws {
        let app = FakeApp()
        defer { app.exportFiles.removeAll() }
        let today = app.clock.today()
        app.store(record(today, pain: 4, light: .yellow, bleeding: .moderate, note: "=cena, \"ligera\""))
        let model = exportModel(app)
        await model.load()

        model.prepareShare(.csv)

        let file = try XCTUnwrap(model.shareFile)
        XCTAssertEqual(file.format, .csv)
        XCTAssertEqual(file.url.lastPathComponent, "mis-registros-\(today.adding(days: -89).iso)-\(today.iso).csv")
        XCTAssertEqual(file.url.deletingLastPathComponent().resolvingSymlinksInPath().path, app.exportFiles.directory.resolvingSymlinksInPath().path)
        let bytes = try Data(contentsOf: file.url)
        XCTAssertEqual(bytes, Data(ExportRules.shared.csv(rows: model.rows).utf8))
        XCTAssertEqual(Array(bytes.prefix(3)), [0xEF, 0xBB, 0xBF], "UTF-8 with its BOM")
        let text = try XCTUnwrap(String(data: bytes, encoding: .utf8))
        XCTAssertTrue(text.contains("date,discomfort,energy,bloating,flow_level,traffic_light,note\r\n"))
        XCTAssertTrue(text.contains("MODERATE,YELLOW,\"'=cena, \"\"ligera\"\"\"\r\n"), "wire names, formula guard and RFC 4180 quoting")

        model.finishShare()
        XCTAssertNil(model.shareFile)
        XCTAssertFalse(FileManager.default.fileExists(atPath: file.url.path), "the file is deleted once sharing ends")
    }

    func testThePdfListsEachStoredDayByItsLabelsWithTheWellnessSentence() async throws {
        let app = FakeApp()
        defer { app.exportFiles.removeAll() }
        let today = app.clock.today()
        app.store(record(today.adding(days: -1), pain: 7, light: .red, bleeding: .heavy, note: "Paseo corto"))
        let model = exportModel(app)
        await model.load()

        model.prepareShare(.pdf)

        let file = try XCTUnwrap(model.shareFile)
        XCTAssertEqual(file.url.pathExtension, "pdf")
        let document = try XCTUnwrap(PDFDocument(url: file.url))
        let text = Self.flatten(document.string ?? "")
        XCTAssertTrue(text.contains(Self.flatten(L10n.string(.export_pdf_title))))
        XCTAssertTrue(text.contains(Self.flatten(L10n.string(.export_pdf_disclaimer))), "a personal record, not a medical report")
        XCTAssertTrue(text.contains(Self.flatten(L10n.format(.export_pdf_range, L10n.longDate(model.from), L10n.longDate(model.to)))))
        XCTAssertTrue(text.contains(Self.flatten(L10n.string(.export_column_discomfort))))
        XCTAssertTrue(text.contains(Self.flatten(Labels.status(.red))), "a traffic light is its word, never a colour")
        XCTAssertTrue(text.contains(Self.flatten(Labels.bleeding(.heavy))))
        XCTAssertTrue(text.contains(Self.flatten("Paseo corto")))
        XCTAssertEqual(document.page(at: 0)?.bounds(for: .mediaBox).size.width ?? 0, 595.2, accuracy: 0.5, "A4")

        model.finishShare()
        XCTAssertFalse(FileManager.default.fileExists(atPath: file.url.path))
    }

    func testThePdfTableHasTheColumnLabelsAndOneRowPerDay() {
        let day = Fixtures.day
        let rows = SharedRules.exportRows(from: day.adding(days: -3), to: day, records: [
            record(day.adding(days: -3), pain: 2, light: .green, note: nil),
            record(day, pain: 8, light: .red, bleeding: .spotting, note: "Descanso"),
        ])

        let content = ExportPdf.content(from: day.adding(days: -3), to: day, rows: rows)

        XCTAssertEqual(content.title, L10n.string(.export_pdf_title))
        XCTAssertEqual(content.header, ExportPdf.columns.map { L10n.string($0) })
        XCTAssertEqual(content.header.count, ExportRules.shared.CSV_COLUMNS.count, "the same columns as the CSV")
        XCTAssertEqual(content.rows.count, 2)
        XCTAssertEqual(Array(content.rows[1].dropFirst()), ["8", "3", "1", Labels.bleeding(.spotting), Labels.status(.red), "Descanso"])
        XCTAssertEqual(content.rows[0].last, "", "a day without a note has an empty cell")
    }

    func testEachExportFirstDeletesEveryEarlierFile() async throws {
        let app = FakeApp()
        defer { app.exportFiles.removeAll() }
        app.store(record(app.clock.today(), pain: 3, light: .green))
        let model = exportModel(app)
        await model.load()
        let stray = try plantStrayFile(in: app.exportFiles)

        model.prepareShare(.csv)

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

    func testLaunchingTheAppDeletesEveryLeftoverExport() throws {
        let directory = try TemporaryDirectory()
        defer { directory.remove() }
        let files = ExportFiles(
            directory: directory.url.appendingPathComponent("exports", isDirectory: true),
            legacyDirectories: [directory.url.appendingPathComponent("reports", isDirectory: true)]
        )
        let stray = try plantStrayFile(in: files)
        let legacy = try plantStrayFile(in: ExportFiles(directory: files.legacyDirectories[0]))
        let location = directory.location
        let suiteName = "ayudaendo-tests-\(UUID().uuidString)"
        defer { UserDefaults().removePersistentDomain(forName: suiteName) }

        let app = AppModel(
            makeContainer: {
                DataContainer(location: location, keychain: InMemoryKeychain(), edgeBaseURL: nil, reminderSettings: UserDefaultsReminderSettings(suiteName: suiteName))
            },
            reminderScheduler: FakeReminderScheduler(),
            reminderPermission: FakeReminderPermission(),
            exportFiles: files,
            clock: FixedClock(),
            guide: GuideLibrary(source: MemoryKnowledge(text: nil)),
            versionName: "test"
        )

        XCTAssertFalse(FileManager.default.fileExists(atPath: stray.path), "an export left by an earlier run")
        XCTAssertFalse(FileManager.default.fileExists(atPath: legacy.path), "a PDF the old report screen left")
        XCTAssertEqual(app.dependencies.exportFiles.directory, files.directory, "the screen writes to the folder cleared at launch")
    }

    // MARK: No scanner (ADR-0008 superseded)

    /// The report scanner is gone: the app declares no camera or photo-library use.
    func testTheAppAsksForNoCameraOrPhotoLibraryPermission() {
        XCTAssertNil(Bundle.main.object(forInfoDictionaryKey: "NSCameraUsageDescription"))
        XCTAssertNil(Bundle.main.object(forInfoDictionaryKey: "NSPhotoLibraryUsageDescription"))
        XCTAssertNil(Bundle.main.object(forInfoDictionaryKey: "NSPhotoLibraryAddUsageDescription"))
    }

    /// PDF text extraction breaks lines where the layout wrapped them, with or without a space: compare without any
    /// whitespace.
    private static func flatten(_ text: String) -> String {
        String(text.unicodeScalars.filter { !CharacterSet.whitespacesAndNewlines.contains($0) })
    }
}
