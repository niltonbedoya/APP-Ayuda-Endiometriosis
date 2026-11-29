@preconcurrency import Shared
import XCTest

/// P8-S3: every case of `shared/contracts/vectors/` runs on iOS through the `Shared` framework, with the same
/// expectations as `shared/src/jvmTest/.../vectors/GoldenVectorTest.kt`. The files are bundled as the `vectors`
/// folder of the test bundle (see `project.yml`), so Swift reads the exact files Kotlin and TypeScript read.
///
/// `KotlinBuilder` maps the JSON onto the exported Kotlin constructors; results are compared with Kotlin `equals`
/// (`==` on the exported classes) or by wire name.
final class GoldenVectorTests: XCTestCase {
    private typealias K = KotlinBuilder

    // MARK: Files

    static func bundledFile(_ folder: String, _ name: String) throws -> URL {
        let bundle = Bundle(for: GoldenVectorTests.self)
        let directory = try XCTUnwrap(bundle.url(forResource: folder, withExtension: nil), "the test bundle has no \(folder) folder")
        let file = directory.appendingPathComponent(name)
        XCTAssertTrue(FileManager.default.fileExists(atPath: file.path), "missing \(folder)/\(name)")
        return file
    }

    private func load(_ name: String) throws -> [String: Any] {
        let data = try Data(contentsOf: Self.bundledFile("vectors", name))
        return try XCTUnwrap(try JSONSerialization.jsonObject(with: data) as? [String: Any], "\(name) is not a JSON object")
    }

    /// Evaluates every case, then fails once listing each mismatching case by name (like `runAll` in Kotlin).
    private func runAll(
        _ file: String,
        rulesVersion: Any?,
        expectedVersion: String = SharedInfo.shared.SAFETY_RULES_VERSION,
        cases: Any?,
        name: (Any) -> String,
        check: (Any) throws -> String?
    ) {
        XCTAssertEqual(rulesVersion as? String, expectedVersion, "\(file) rules_version")
        guard let cases = cases as? [Any], !cases.isEmpty else { return XCTFail("\(file) has no cases") }
        var failures: [String] = []
        for item in cases {
            do {
                if let problem = try check(item) { failures.append("\(name(item)): \(problem)") }
            } catch {
                failures.append("\(name(item)): threw \(error)")
            }
        }
        print("\(file): \(cases.count) cases executed, \(failures.count) failed")
        XCTAssertTrue(failures.isEmpty, "\(file) failures:\n" + failures.joined(separator: "\n"))
    }

    private static func caseName(_ item: Any) -> String { (item as? [String: Any])?["name"] as? String ?? "?" }

    private static func mismatch<T: Equatable>(_ expected: T, _ actual: T) -> String? {
        expected == actual ? nil : "expected <\(expected)> but was <\(actual)>"
    }

    // MARK: Vectors

    func testTrafficLightVectors() throws {
        let file = try load("traffic_light.json")
        runAll("traffic_light.json", rulesVersion: file["rules_version"], cases: file["cases"], name: Self.caseName) { item in
            let entry = try K.object(item)
            let actual = TrafficLightClassifier.shared.classify(checkIn: try K.checkIn(entry["input"]))
            return Self.mismatch(try K.string(entry["expected"]), actual.name)
        }
    }

    func testGroceryVectors() throws {
        let file = try load("grocery.json")
        runAll("grocery.json", rulesVersion: file["rules_version"], cases: file["cases"], name: Self.caseName) { item in
            let entry = try K.object(item)
            let input = try K.object(entry["input"])
            let days = try K.list(input["days"], K.menuDay)
            let previous = try K.list(input["previous"], K.groceryItem)
            let expected = try K.list(entry["expected"], K.groceryItem)
            let actual = GroceryConsolidator.shared.consolidate(days: days, previous: previous)
            if let problem = Self.mismatch(expected, actual) { return problem }
            let violations = GroceryParity.shared.violations(days: days, list: actual)
            return violations.isEmpty ? nil : "parity violations \(violations)"
        }
    }

    func testTextNormalizationVectors() throws {
        let file = try load("text_normalization.json")
        runAll("text_normalization.json", rulesVersion: file["rules_version"], cases: file["cases"], name: Self.caseName) { item in
            let entry = try K.object(item)
            let actual = TextNormalizer.shared.normalize(text: try K.string(entry["input"]))
            return Self.mismatch(try K.string(entry["expected"]), actual)
        }
        // Kotlin builds an `Ingredient` from each name and expects the constructor to fail. A Kotlin `require`
        // failure would terminate Swift, so this checks the rule that constructor enforces on the name instead:
        // `TextNormalizer.normalize(name)` must be empty.
        runAll(
            "text_normalization.json#invalid_ingredient_names",
            rulesVersion: file["rules_version"],
            cases: file["invalid_ingredient_names"],
            name: { "\"\($0)\"" }
        ) { item in
            let name = try K.string(item)
            return TextNormalizer.shared.normalize(text: name).isEmpty ? nil : "ingredient name \"\(name)\" would be accepted"
        }
    }

    func testWorkoutGateVectors() throws {
        let file = try load("workout_gate.json")
        runAll(
            "workout_gate.json#modality_cases",
            rulesVersion: file["rules_version"],
            cases: file["modality_cases"],
            name: { (($0 as? [String: Any])?["status"] as? String) ?? "?" }
        ) { item in
            let entry = try K.object(item)
            let actual = WorkoutGate.shared.modalityFor(status: try K.trafficLight(entry["status"]))
            return Self.mismatch(try K.string(entry["expected"]), actual.name)
        }
        runAll("workout_gate.json#violation_cases", rulesVersion: file["rules_version"], cases: file["violation_cases"], name: Self.caseName) { item in
            let entry = try K.object(item)
            // workout_gate.json predates catalog ids: like the Kotlin test, each exercise gets a synthetic valid id.
            let prescription = try K.workoutPrescription(entry["prescription"], syntheticIds: true)
            let actual = WorkoutGate.shared.violations(prescription: prescription, status: try K.trafficLight(entry["status"]))
            return Self.mismatch(try K.strings(entry["expected"]), actual)
        }
    }

    func testCatalogGateVectors() throws {
        let file = try load("catalog_gate.json")
        let catalog = ExerciseCatalog.Companion.shared.DEFAULT
        runAll("catalog_gate.json", rulesVersion: file["rules_version"], cases: file["cases"], name: Self.caseName) { item in
            let entry = try K.object(item)
            let prescription = try K.workoutPrescription(entry["prescription"])
            let result = WorkoutGate.shared.evaluate(
                prescription: prescription,
                status: try K.trafficLight(entry["status"]),
                pregnant: try K.bool(entry["pregnant"]),
                catalog: catalog
            )
            if let problem = Self.mismatch(try K.strings(entry["expected_violations"]), result.violations) {
                return "violations \(problem)"
            }
            let expectedNormalized = try K.list(entry["expected_normalized"]) { value -> NormalizedExercise in
                let exercise = try K.object(value)
                return NormalizedExercise(
                    exerciseId: try K.string(exercise["exercise_id"]),
                    loadTags: try K.strings(exercise["load_tags"]),
                    videoRef: try K.string(exercise["video_ref"])
                )
            }
            let actualNormalized = result.normalized.exercises.map { exercise in
                NormalizedExercise(exerciseId: exercise.exerciseId, loadTags: exercise.loadTags.map { $0.name }, videoRef: exercise.videoRef)
            }
            if let problem = Self.mismatch(expectedNormalized, actualNormalized) { return "normalized \(problem)" }
            return Self.mismatch(prescription.modality.name, result.normalized.modality.name).map { "modality \($0)" }
        }
    }

    func testCycleVectors() throws {
        let file = try load("cycle.json")
        runAll(
            "cycle.json",
            rulesVersion: file["rules_version"],
            expectedVersion: SharedInfo.shared.CYCLE_RULES_VERSION,
            cases: file["cases"],
            name: Self.caseName
        ) { item in
            let entry = try K.object(item)
            let forecast = CycleEngine.shared.forecast(input: try K.cycleInput(entry["input"]))
            if K.isAbsent(entry["expected"]) {
                return forecast == nil ? nil : "expected no forecast but got one"
            }
            guard let forecast else { return "expected a forecast but got none" }
            return try Self.compare(forecast, try K.object(entry["expected"]))
        }
    }

    /// R4 (M2): the "Exportar mis registros" CSV, byte for byte, and the rows it lists.
    func testExportColumnsVectors() throws {
        let file = try load("export_columns.json")
        XCTAssertEqual(try K.strings(file["columns"]), ExportRules.shared.CSV_COLUMNS, "export_columns.json columns")
        runAll(
            "export_columns.json#field_cases",
            rulesVersion: file["rules_version"],
            expectedVersion: ExportRules.shared.RULES_VERSION,
            cases: file["field_cases"],
            name: Self.caseName
        ) { item in
            let entry = try K.object(item)
            return Self.mismatch(try K.string(entry["expected"]), ExportRules.shared.field(value: try K.string(entry["raw"])))
        }
        runAll(
            "export_columns.json#cases",
            rulesVersion: file["rules_version"],
            expectedVersion: ExportRules.shared.RULES_VERSION,
            cases: file["cases"],
            name: Self.caseName
        ) { item in
            let entry = try K.object(item)
            let rows = ExportRules.shared.rows(
                from: try K.int(entry["from"]),
                to: try K.int(entry["to"]),
                days: try K.list(entry["days"], K.exportDay)
            )
            let dates = rows.map { CivilDate.shared.isoDate(epochDay: $0.epochDay) }
            if let problem = Self.mismatch(try K.strings(entry["expected_dates"]), dates) { return "dates \(problem)" }
            return Self.mismatch(try K.string(entry["expected_csv"]), ExportRules.shared.csv(rows: rows)).map { "csv \($0)" }
        }
    }

    /// P9-S1 (ADR-0008): the `isLegible` contract, with the file's fixed `today`.
    func testScanLegibilityVectors() throws {
        let file = try load("scan_legibility.json")
        let today = try K.int(file["today"])
        runAll(
            "scan_legibility.json",
            rulesVersion: file["rules_version"],
            expectedVersion: ScanRules.shared.RULES_VERSION,
            cases: file["cases"],
            name: Self.caseName
        ) { item in
            let entry = try K.object(item)
            let actual = ScanRules.shared.evaluate(lines: try K.list(entry["lines"], K.recognizedLine), today: today)
            return Self.mismatch(try K.scanResult(entry["expected"]), actual)
        }
    }

    /// P9-S4: the gynecologist report summary; a `null` expectation means no summary (a reversed period).
    func testReportSummaryVectors() throws {
        let file = try load("report_summary.json")
        runAll(
            "report_summary.json",
            rulesVersion: file["rules_version"],
            expectedVersion: ReportRules.shared.RULES_VERSION,
            cases: file["cases"],
            name: Self.caseName
        ) { item in
            let entry = try K.object(item)
            let actual = ReportRules.shared.summarize(
                from: try K.int(entry["from"]),
                to: try K.int(entry["to"]),
                lastPeriodStart: try K.ifPresent(entry["last_period_start"], K.int).map { KotlinInt(int: $0) },
                days: try K.list(entry["days"], K.reportDay)
            )
            if K.isAbsent(entry["expected"]) {
                return actual == nil ? nil : "expected no summary but got \(String(describing: actual))"
            }
            guard let actual else { return "expected a summary but got none" }
            return Self.mismatch(try K.reportSummary(entry["expected"]), actual)
        }
    }

    /// P10-S2: the report title as typed: one line, at most `ReportTitle.MAX_LENGTH` UTF-16 units, no half emoji.
    func testReportTitleVectors() throws {
        let file = try load("report_title.json")
        XCTAssertEqual(ReportTitle.shared.MAX_LENGTH, 120)
        runAll(
            "report_title.json",
            rulesVersion: file["rules_version"],
            expectedVersion: ReportTitle.shared.RULES_VERSION,
            cases: file["cases"],
            name: Self.caseName
        ) { item in
            let entry = try K.object(item)
            let actual = ReportTitle.shared.input(raw: try K.string(entry["raw"]))
            return Self.mismatch(try K.string(entry["expected"]), actual)
        }
    }

    /// `ExpectedForecast.of` in Kotlin: the forecast flattened, positions 0–13 are offsets 1–14.
    private static func compare(_ forecast: CycleForecast, _ expected: [String: Any]) throws -> String? {
        let days = forecast.projection
        let offsets = days.map { Int($0.offset) }
        guard offsets == Array(1...14) else { return "projection offsets \(offsets)" }
        guard days.allSatisfy({ Int($0.epochDay) == Int(forecast.today.epochDay) + Int($0.offset) }) else {
            return "projection epoch days drift from today"
        }
        var problems: [String] = []
        func check<T: Equatable>(_ field: String, _ want: T, _ have: T) {
            if want != have { problems.append("\(field): expected <\(want)> but was <\(have)>") }
        }
        check("state", try K.biologicalState(expected["state"]), forecast.state)
        check("traffic_light_observed", try K.bool(expected["traffic_light_observed"]), forecast.trafficLightObserved)
        check("estimated_cycle_length", try K.int(expected["estimated_cycle_length"]), forecast.estimatedCycleLength)
        check("complete_cycles", try K.int(expected["complete_cycles"]), forecast.completeCycles)
        check("cycle_start", try K.int(expected["cycle_start"]), forecast.cycleStart)
        check("is_overdue", try K.bool(expected["is_overdue"]), forecast.isOverdue)
        check("period_starts", try K.ints(expected["period_starts"]), forecast.periodStarts.map { $0.intValue })
        check("today_risk_score", try K.int(expected["today_risk_score"]), forecast.today.riskScore)
        check("cycle_days", try K.ints(expected["cycle_days"]), days.map { Int($0.cycleDay) })
        check("phases", try K.strings(expected["phases"]), days.map { $0.phase.name })
        check("risk_scores", try K.ints(expected["risk_scores"]), days.map { Int($0.riskScore) })
        check("risk_intensities", try K.strings(expected["risk_intensities"]), days.map { $0.riskIntensity.name })
        return problems.isEmpty ? nil : problems.joined(separator: "; ")
    }
}

private struct NormalizedExercise: Equatable, CustomStringConvertible {
    let exerciseId: String
    let loadTags: [String]
    let videoRef: String

    var description: String { "\(exerciseId) \(loadTags) \(videoRef)" }
}
