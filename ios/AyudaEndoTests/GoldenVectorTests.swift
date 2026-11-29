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
        expectedVersion: String = SharedInfo.shared.WELLNESS_RULES_VERSION,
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
        // One line: the CI log keeps only the first line of a failure message.
        XCTAssertTrue(failures.isEmpty, "\(file) failures: " + failures.joined(separator: " | "))
    }

    private static func caseName(_ item: Any) -> String { (item as? [String: Any])?["name"] as? String ?? "?" }

    private static func mismatch<T: Equatable>(_ expected: T, _ actual: T) -> String? {
        expected == actual ? nil : "expected \(String(reflecting: expected)) but was \(String(reflecting: actual))"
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
            let plan = try K.workoutPlan(entry["plan"], syntheticIds: true)
            let actual = WorkoutGate.shared.violations(plan: plan, status: try K.trafficLight(entry["status"]))
            return Self.mismatch(try K.strings(entry["expected"]), actual)
        }
    }

    func testCatalogGateVectors() throws {
        let file = try load("catalog_gate.json")
        let catalog = ExerciseCatalog.Companion.shared.DEFAULT
        runAll("catalog_gate.json", rulesVersion: file["rules_version"], cases: file["cases"], name: Self.caseName) { item in
            let entry = try K.object(item)
            let plan = try K.workoutPlan(entry["plan"])
            let result = WorkoutGate.shared.evaluate(
                plan: plan,
                status: try K.trafficLight(entry["status"]),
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
            return Self.mismatch(plan.modality.name, result.normalized.modality.name).map { "modality \($0)" }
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

    /// M4: the renamed wire contracts (`CheckIn`, `WellnessState`, `WorkoutPlan`) through the strict Kotlin decoder.
    /// A valid document is read back unchanged (numbers compare as numbers); an invalid one is rejected.
    func testWellnessContractVectors() throws {
        let file = try load("wellness_contracts.json")
        let contracts = Set(try K.array(file["cases"]).map { try K.string(try K.object($0)["contract"]) })
        XCTAssertEqual(contracts, ["CheckIn", "WellnessState", "WorkoutPlan"])
        runAll("wellness_contracts.json", rulesVersion: file["rules_version"], cases: file["cases"], name: Self.contractCaseName) { item in
            let entry = try K.object(item)
            let document = try K.object(entry["document"])
            let text = try XCTUnwrap(String(data: try JSONSerialization.data(withJSONObject: document), encoding: .utf8))
            let canonical = SwiftInterop.shared.canonicalContractJson(contract: try K.string(entry["contract"]), json: text)
            guard try K.bool(entry["valid"]) else { return canonical.map { "accepted as \($0)" } }
            guard let canonical else { return "rejected" }
            let decoded = try JSONSerialization.jsonObject(with: Data(canonical.utf8))
            return (document as NSDictionary).isEqual(decoded) ? nil : "read back as \(canonical)"
        }
    }

    private static func contractCaseName(_ item: Any) -> String {
        let entry = item as? [String: Any]
        return "\(entry?["contract"] as? String ?? "?"): \(entry?["name"] as? String ?? "?")"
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
            // Compared as UTF-8 bytes, with the BOM checked on its own: a JSON parser may drop a leading U+FEFF.
            let csv = ExportRules.shared.csv(rows: rows)
            guard Array(csv.utf8).starts(with: [0xEF, 0xBB, 0xBF]) else { return "csv does not start with the BOM" }
            let expected = try K.string(entry["expected_csv"])
            func body(_ text: String) -> [UInt8] {
                let bytes = Array(text.utf8)
                return bytes.starts(with: [0xEF, 0xBB, 0xBF]) ? Array(bytes.dropFirst(3)) : bytes
            }
            return body(expected) == body(csv) ? nil : "csv expected \(expected.debugDescription) but was \(csv.debugDescription)"
        }
    }

    /// S2-S5: the personal reminder rules, the same file as `ReminderVectorTest.kt`.
    func testReminderRulesVectors() throws {
        let file = try load("reminder_rules.json")
        let version = ReminderRules.shared.RULES_VERSION
        let offsets = [AlertOffset.atTime, AlertOffset.min5, AlertOffset.min10, AlertOffset.min15, AlertOffset.min30, AlertOffset.min60]
        XCTAssertEqual(try K.int(file["name_max_length"]), ReminderRules.shared.NAME_MAX_LENGTH)
        XCTAssertEqual(try K.int(file["ios_pending_limit"]), ReminderSchedule.shared.IOS_PENDING_LIMIT)
        XCTAssertEqual(try K.int(file["export_default_days"]), ReminderExportRules.shared.DEFAULT_DAYS)
        XCTAssertEqual(
            try K.object(file["alert_offsets"]).mapValues { Int(try K.int($0)) },
            Dictionary(uniqueKeysWithValues: offsets.map { ($0.name, Int($0.minutesBefore)) })
        )
        XCTAssertEqual(try K.strings(file["export_columns"]), ReminderExportRules.shared.COLUMNS)
        XCTAssertEqual(try K.strings(file["forbidden_terms"]), ReminderLanguage.shared.FORBIDDEN_TERMS)

        func moment(_ day: Int32, _ minute: Int32) -> String {
            "\(CivilDate.shared.isoDate(epochDay: day)) \(ReminderRules.shared.timeLabel(minuteOfDay: minute))"
        }
        func section(_ name: String, _ check: (Any) throws -> String?) {
            runAll("reminder_rules.json#\(name)", rulesVersion: file["rules_version"], expectedVersion: version, cases: file[name], name: Self.caseName, check: check)
        }

        section("validation_cases") { item in
            let entry = try K.object(item)
            let input = try K.object(entry["input"])
            let result = ReminderRules.shared.validate(
                id: "r1",
                name: try K.string(input["name"]),
                times: try K.kotlinInts(input["times"]),
                days: try K.kotlinInts(input["days"]),
                alertOffset: try K.alertOffset(input["alert_offset"])
            )
            if let problem = Self.mismatch(try K.strings(entry["expected_errors"]), result.errors.map(\.name)) { return "errors \(problem)" }
            let expected = try K.ifPresent(entry["expected"], K.reminder)
            return expected == result.reminder ? nil : "expected \(String(describing: expected)) but was \(String(describing: result.reminder))"
        }
        section("occurrence_cases") { item in
            let entry = try K.object(item)
            let occurrences = ReminderSchedule.shared.occurrences(reminder: try K.reminder(entry["reminder"]), epochDay: try K.int(entry["day"]))
            let actual = occurrences.map { "\($0.key)|\(moment($0.epochDay, $0.minuteOfDay))|\(moment($0.alertEpochDay, $0.alertMinuteOfDay))" }
            let expected = try K.array(entry["expected"]).map { value -> String in
                let row = try K.object(value)
                return "\(try K.string(row["key"]))|\(try K.string(row["scheduled"]))|\(try K.string(row["alert"]))"
            }
            return Self.mismatch(expected, actual)
        }
        section("next_alerts_cases") { item in
            let entry = try K.object(item)
            let next = ReminderSchedule.shared.nextAlerts(
                reminders: try K.list(entry["reminders"], K.reminder),
                fromEpochDay: try K.int(entry["from_day"]),
                fromMinute: try K.int(entry["from_minute"]),
                limit: try K.int(entry["limit"])
            )
            let actual = next.map { "\($0.reminderId)|\(moment($0.epochDay, $0.minuteOfDay))|\(moment($0.alertEpochDay, $0.alertMinuteOfDay))" }
            return Self.mismatch(try K.strings(entry["expected"]), actual)
        }
        section("undo_cases") { item in
            let entry = try K.object(item)
            let day = try K.int(entry["scheduled_day"])
            let logged = ReminderLogEntry(reminderId: "a", name: "Agua", scheduledEpochDay: day, scheduledMinute: 480, markedEpochDay: day, markedMinute: 480)
            return Self.mismatch(try K.bool(entry["expected"]), ReminderLog.shared.canUndo(entry: logged, todayEpochDay: try K.int(entry["today"])))
        }
        section("mark_cases") { item in
            let entry = try K.object(item)
            let reminder = try K.reminder(entry["reminder"])
            guard let occurrence = ReminderSchedule.shared.occurrences(reminder: reminder, epochDay: try K.int(entry["day"])).first else {
                return "no occurrence"
            }
            var log: [ReminderLogEntry] = []
            for mark in try K.array(entry["marks"]) {
                let marked = try K.array(mark)
                log = ReminderLog.shared.mark(log: log, occurrence: occurrence, markedEpochDay: try K.int(marked[0]), markedMinute: try K.int(marked[1]))
            }
            return Self.mismatch(try K.list(entry["expected"], K.reminderLogEntry), log)
        }
        section("export_cases") { item in
            let entry = try K.object(item)
            let defaultFrom = ReminderExportRules.shared.defaultFrom(today: try K.int(entry["today"]))
            if let problem = Self.mismatch(try K.int(entry["expected_default_from"]), defaultFrom) { return "default from \(problem)" }
            let rows = ReminderExportRules.shared.rows(
                from: try K.int(entry["from"]),
                to: try K.int(entry["to"]),
                entries: try K.list(entry["entries"], K.reminderLogEntry)
            )
            let expected = try K.array(entry["expected_rows"]).map { try K.strings($0) }
            return Self.mismatch(expected, rows.map { ReminderExportRules.shared.cells(entry: $0) })
        }
        runAll(
            "reminder_rules.json#language_cases",
            rulesVersion: file["rules_version"],
            expectedVersion: version,
            cases: file["language_cases"],
            name: { (($0 as? [String: Any])?["text"] as? String) ?? "?" }
        ) { item in
            let entry = try K.object(item)
            return Self.mismatch(try K.strings(entry["expected"]), ReminderLanguage.shared.forbiddenTermsIn(text: try K.string(entry["text"])))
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
        check("state", try K.wellnessState(expected["state"]), forecast.state)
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
        check("intensities", try K.strings(expected["intensities"]), days.map { $0.intensity.name })
        return problems.isEmpty ? nil : problems.joined(separator: "; ")
    }
}

private struct NormalizedExercise: Equatable, CustomStringConvertible {
    let exerciseId: String
    let loadTags: [String]
    let videoRef: String

    var description: String { "\(exerciseId) \(loadTags) \(videoRef)" }
}
