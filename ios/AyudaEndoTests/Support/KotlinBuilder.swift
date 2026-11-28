@preconcurrency import Shared
import Foundation

/// Builds the shared Kotlin objects from the Foundation JSON of the vector and catalog files.
///
/// kotlinx.serialization is not callable from Swift (see `SwiftInterop`), so the vectors are mapped field by field
/// onto the exported constructors, passing every argument (Kotlin defaults are not visible from Swift). Each
/// constructor `require` is checked first and reported as a `Failure`: a Kotlin exception would terminate the
/// test process instead of failing one case.
enum KotlinBuilder {
    struct Failure: Error, CustomStringConvertible {
        let description: String
    }

    // MARK: Foundation JSON

    static func isAbsent(_ value: Any?) -> Bool { value == nil || value is NSNull }

    static func object(_ value: Any?) throws -> [String: Any] {
        guard let object = value as? [String: Any] else { throw Failure(description: "not a JSON object: \(String(describing: value))") }
        return object
    }

    static func array(_ value: Any?) throws -> [Any] {
        guard let array = value as? [Any] else { throw Failure(description: "not a JSON array: \(String(describing: value))") }
        return array
    }

    static func string(_ value: Any?) throws -> String {
        guard let text = value as? String else { throw Failure(description: "not a string: \(String(describing: value))") }
        return text
    }

    static func strings(_ value: Any?) throws -> [String] {
        try array(value).map(string)
    }

    static func bool(_ value: Any?) throws -> Bool {
        guard let flag = value as? Bool else { throw Failure(description: "not a boolean: \(String(describing: value))") }
        return flag
    }

    static func int(_ value: Any?) throws -> Int32 {
        guard let number = value as? NSNumber, let exact = Int32(exactly: number.doubleValue) else {
            throw Failure(description: "not an integer: \(String(describing: value))")
        }
        return exact
    }

    static func ints(_ value: Any?) throws -> [Int] {
        try array(value).map { Int(try int($0)) }
    }

    static func double(_ value: Any?) throws -> Double {
        guard let number = value as? NSNumber else { throw Failure(description: "not a number: \(String(describing: value))") }
        return number.doubleValue
    }

    /// `nil` for a missing or `null` value, otherwise [build] of it.
    static func ifPresent<T>(_ value: Any?, _ build: (Any?) throws -> T) throws -> T? {
        if isAbsent(value) { return nil }
        return try build(value)
    }

    static func list<T>(_ value: Any?, _ build: (Any?) throws -> T) throws -> [T] {
        try array(value).map { try build($0) }
    }

    // MARK: Enums (entries listed explicitly; the lookup compares the Kotlin wire name)

    static func pick<E>(_ value: Any?, _ entries: [E], _ name: (E) -> String) throws -> E {
        let wanted = try string(value)
        guard let entry = entries.first(where: { name($0) == wanted }) else { throw Failure(description: "unknown entry \(wanted)") }
        return entry
    }

    static func painOnset(_ v: Any?) throws -> PainOnset { try pick(v, [PainOnset.sudden, PainOnset.gradual]) { $0.name } }

    static func bleedingLevel(_ v: Any?) throws -> BleedingLevel {
        try pick(v, [BleedingLevel.none, BleedingLevel.spotting, BleedingLevel.light, BleedingLevel.moderate,
                     BleedingLevel.heavy, BleedingLevel.veryHeavy]) { $0.name }
    }

    static func symptom(_ v: Any?) throws -> Symptom {
        try pick(v, [Symptom.fever, Symptom.syncope, Symptom.peritonealSigns]) { $0.name }
    }

    static func trafficLight(_ v: Any?) throws -> TrafficLight {
        try pick(v, [TrafficLight.red, TrafficLight.yellow, TrafficLight.green]) { $0.name }
    }

    static func safetyStatus(_ v: Any?) throws -> SafetyStatus {
        try pick(v, [SafetyStatus.safe, SafetyStatus.emergencyRedirect]) { $0.name }
    }

    static func alertLevel(_ v: Any?) throws -> AlertLevel {
        try pick(v, [AlertLevel.info, AlertLevel.warning, AlertLevel.critical]) { $0.name }
    }

    static func emergencyReason(_ v: Any?) throws -> EmergencyReason {
        try pick(v, [EmergencyReason.suddenSeverePain, EmergencyReason.abnormalHeavyBleeding, EmergencyReason.peritonealSigns,
                     EmergencyReason.syncope, EmergencyReason.fever]) { $0.name }
    }

    static func warningReason(_ v: Any?) throws -> WarningReason {
        try pick(v, [WarningReason.severePain, WarningReason.heavyBleeding]) { $0.name }
    }

    static func disclaimer(_ v: Any?) throws -> Disclaimer {
        try pick(v, [Disclaimer.generalNotMedicalAdvice, Disclaimer.pregnancy, Disclaimer.breastfeeding,
                     Disclaimer.anticoagulants]) { $0.name }
    }

    /// `MeasureUnit` serializes as its lowercase `wire` value (`"g"`, `"kg"`, …), not its entry name.
    static func measureUnit(_ v: Any?) throws -> MeasureUnit {
        try pick(v, [MeasureUnit.g, MeasureUnit.kg, MeasureUnit.ml, MeasureUnit.l, MeasureUnit.unit, MeasureUnit.tbsp,
                     MeasureUnit.tsp, MeasureUnit.clove, MeasureUnit.bunch, MeasureUnit.pinch]) { $0.wire }
    }

    static func groceryCategory(_ v: Any?) throws -> GroceryCategory {
        try pick(v, [GroceryCategory.produce, GroceryCategory.fruit, GroceryCategory.fish, GroceryCategory.meat,
                     GroceryCategory.eggs, GroceryCategory.dairy, GroceryCategory.dairyAlt, GroceryCategory.legumes,
                     GroceryCategory.grains, GroceryCategory.nuts, GroceryCategory.spices, GroceryCategory.pantry,
                     GroceryCategory.frozen, GroceryCategory.other]) { $0.name }
    }

    static func digestiveLevel(_ v: Any?) throws -> DigestiveLevel {
        try pick(v, [DigestiveLevel.low, DigestiveLevel.medium, DigestiveLevel.high]) { $0.name }
    }

    static func modality(_ v: Any?) throws -> Modality {
        try pick(v, [Modality.strength, Modality.restorative]) { $0.name }
    }

    static func loadTag(_ v: Any?) throws -> LoadTag {
        try pick(v, [LoadTag.heavyLoad, LoadTag.highIntraAbdominalPressure, LoadTag.highIntensity, LoadTag.impact]) { $0.name }
    }

    static func cyclePhase(_ v: Any?) throws -> CyclePhase {
        try pick(v, [CyclePhase.menstrual, CyclePhase.follicular, CyclePhase.ovulatory, CyclePhase.luteal]) { $0.name }
    }

    static func riskIntensity(_ v: Any?) throws -> RiskIntensity {
        try pick(v, [RiskIntensity.low, RiskIntensity.medium, RiskIntensity.high]) { $0.name }
    }

    static func doseKind(_ v: Any?) throws -> DoseKind {
        try pick(v, [DoseKind.time, DoseKind.reps]) { $0.name }
    }

    // MARK: Model objects

    static func checkIn(_ value: Any?) throws -> CheckIn {
        let o = try object(value)
        let pain = try int(o["pain_score"])
        let energy = try int(o["energy"])
        let bloating = try int(o["bloating"])
        // CheckIn.PAIN_RANGE, ENERGY_RANGE, BLOATING_RANGE.
        guard (0...10).contains(pain), (1...5).contains(energy), (0...3).contains(bloating) else { throw Failure(description: "check-in out of range") }
        return CheckIn(
            painScore: pain,
            painOnset: try ifPresent(o["pain_onset"], painOnset),
            energy: energy,
            bloating: bloating,
            bleedingLevel: try bleedingLevel(o["bleeding_level"]),
            symptoms: Set(try list(o["symptoms"], symptom))
        )
    }

    /// A missing profile is Kotlin's `RiskProfile()`; a missing flag is `false`, as the Kotlin defaults.
    static func riskProfile(_ value: Any?) throws -> RiskProfile {
        let o = isAbsent(value) ? [:] : try object(value)
        return RiskProfile(
            pregnant: try ifPresent(o["pregnant"], bool) ?? false,
            breastfeeding: try ifPresent(o["breastfeeding"], bool) ?? false,
            anticoagulants: try ifPresent(o["anticoagulants"], bool) ?? false
        )
    }

    static func safetyEvaluation(_ value: Any?) throws -> SafetyEvaluation {
        let o = try object(value)
        return SafetyEvaluation(
            status: try safetyStatus(o["status"]),
            alertLevel: try alertLevel(o["alert_level"]),
            emergencyReasons: try list(o["emergency_reasons"], emergencyReason),
            warningReasons: try list(o["warning_reasons"], warningReason),
            requiredDisclaimers: try list(o["required_disclaimers"], disclaimer)
        )
    }

    static func ingredient(_ value: Any?) throws -> Ingredient {
        let o = try object(value)
        let name = try string(o["name"])
        let quantity = try double(o["quantity"])
        guard quantity.isFinite, quantity > 0, !TextNormalizer.shared.normalize(text: name).isEmpty else {
            throw Failure(description: "invalid ingredient \(name)")
        }
        return Ingredient(name: name, quantity: quantity, unit: try measureUnit(o["unit"]), category: try groceryCategory(o["category"]))
    }

    static func digestiveTags(_ value: Any?) throws -> DigestiveTags {
        let o = try object(value)
        return DigestiveTags(
            gluten: try bool(o["gluten"]),
            dairyCasein: try bool(o["dairy_casein"]),
            histamine: try digestiveLevel(o["histamine"]),
            legumesLectins: try bool(o["legumes_lectins"]),
            fodmap: try digestiveLevel(o["fodmap"])
        )
    }

    static func meal(_ value: Any?) throws -> Meal {
        let o = try object(value)
        return Meal(
            name: try string(o["name"]),
            ingredients: try list(o["ingredients"], ingredient),
            microbiotaTags: try ifPresent(o["microbiota_tags"], strings),
            digestiveTags: try ifPresent(o["digestive_tags"], digestiveTags)
        )
    }

    static func menuDay(_ value: Any?) throws -> MenuDay {
        let o = try object(value)
        return MenuDay(
            dayIndex: try int(o["day_index"]),
            enabled: try bool(o["enabled"]),
            meals: try list(o["meals"], meal),
            batchCookingFlag: try ifPresent(o["batch_cooking_flag"], bool).map { KotlinBoolean(bool: $0) }
        )
    }

    static func groceryItem(_ value: Any?) throws -> GroceryItem {
        let o = try object(value)
        return GroceryItem(
            item: try string(o["item"]),
            displayName: try string(o["display_name"]),
            quantity: try double(o["quantity"]),
            unit: try measureUnit(o["unit"]),
            category: try groceryCategory(o["category"]),
            checked: try bool(o["checked"]),
            sources: try strings(o["sources"])
        )
    }

    /// [exerciseId] replaces a missing `exercise_id` (the legacy workout_gate.json exercises have none).
    static func exercise(_ value: Any?, exerciseId fallbackId: String? = nil) throws -> Exercise {
        let o = try object(value)
        let id = try ifPresent(o["exercise_id"], string) ?? fallbackId ?? ""
        let sets = try ifPresent(o["sets"], int)
        guard ExerciseId.shared.isValid(id: id), sets.map({ $0 >= 1 }) ?? true else {
            throw Failure(description: "invalid exercise \(id)")
        }
        return Exercise(
            exerciseId: id,
            name: try string(o["name"]),
            loadTags: try list(o["load_tags"], loadTag),
            biomechanicalTarget: try ifPresent(o["biomechanical_target"], string) ?? "",
            sets: sets.map { KotlinInt(int: $0) },
            repsOrDuration: try ifPresent(o["reps_or_duration"], string) ?? "",
            videoRef: try ifPresent(o["video_ref"], string) ?? "",
            safetyNotes: try ifPresent(o["safety_notes"], string) ?? ""
        )
    }

    static func workoutPrescription(_ value: Any?, syntheticIds: Bool = false) throws -> WorkoutPrescription {
        let o = try object(value)
        let exercises = try array(o["exercises"]).enumerated().map { index, item in
            try exercise(item, exerciseId: syntheticIds ? "vector_exercise_\(index)" : nil)
        }
        return WorkoutPrescription(
            modality: try modality(o["modality"]),
            exercises: exercises,
            contraindicatedMovements: try ifPresent(o["contraindicated_movements"], strings) ?? []
        )
    }

    static func cycleInput(_ value: Any?) throws -> CycleInput {
        let o = try object(value)
        let profile = try object(o["profile"])
        let cycleLength = try int(profile["average_cycle_length"])
        let periodLength = try int(profile["period_length"])
        // CycleProfile.CYCLE_LENGTH_RANGE and PERIOD_LENGTH_RANGE.
        guard (21...45).contains(cycleLength), (2...10).contains(periodLength) else {
            throw Failure(description: "cycle profile out of range")
        }
        let checkIns = try list(o["checkins"]) { item -> DatedCheckIn in
            let entry = try object(item)
            return DatedCheckIn(epochDay: try int(entry["day"]), checkIn: try checkIn(entry["checkin"]))
        }
        guard Set(checkIns.map { $0.epochDay }).count == checkIns.count else { throw Failure(description: "duplicate check-in days") }
        return CycleInput(
            today: try int(o["today"]),
            profile: CycleProfile(averageCycleLength: cycleLength, periodLength: periodLength),
            periodStarts: try (ifPresent(o["period_starts"], ints) ?? []).map { KotlinInt(int: Int32($0)) },
            checkIns: checkIns
        )
    }

    static func biologicalState(_ value: Any?) throws -> BiologicalState {
        let o = try object(value)
        let window = try object(o["projected_risk_window"])
        let start = try int(window["start_day"])
        let end = try int(window["end_day"])
        let cycleDay = try int(o["cycle_day"])
        let confidence = try double(o["confidence_score"])
        guard start >= 1, end >= start, cycleDay >= 1, (0.0...1.0).contains(confidence) else {
            throw Failure(description: "biological state out of range")
        }
        return BiologicalState(
            currentPhase: try cyclePhase(o["current_phase"]),
            trafficLightStatus: try trafficLight(o["traffic_light_status"]),
            cycleDay: cycleDay,
            confidenceScore: confidence,
            projectedRiskWindow: RiskWindow(startDay: start, endDay: end, riskIntensity: try riskIntensity(window["risk_intensity"]))
        )
    }

    // MARK: Scan and report (P9-S1, P9-S4)

    static func recognizedLine(_ value: Any?) throws -> RecognizedLine {
        let o = try object(value)
        return RecognizedLine(text: try string(o["text"]), confidence: try double(o["confidence"]))
    }

    static func scanResult(_ value: Any?) throws -> ScanResult {
        let o = try object(value)
        return ScanResult(
            isLegible: try bool(o["is_legible"]),
            text: try string(o["text"]),
            detectedDate: try ifPresent(o["detected_date"], int).map { KotlinInt(int: $0) }
        )
    }

    static func reportDay(_ value: Any?) throws -> ReportDay {
        let o = try object(value)
        return ReportDay(
            epochDay: try int(o["day"]),
            checkIn: try checkIn(o["checkin"]),
            trafficLight: try trafficLight(o["traffic_light"]),
            emergency: try bool(o["emergency"])
        )
    }

    static func painWeek(_ value: Any?) throws -> PainWeek {
        let o = try object(value)
        return PainWeek(
            start: try int(o["start"]),
            days: try int(o["days"]),
            meanPainTenths: try ifPresent(o["mean_pain_tenths"], int).map { KotlinInt(int: $0) },
            maxPain: try ifPresent(o["max_pain"], int).map { KotlinInt(int: $0) }
        )
    }

    static func reportSummary(_ value: Any?) throws -> ReportSummary {
        let o = try object(value)
        func kotlinInts(_ field: String) throws -> [KotlinInt] {
            try list(o[field]) { KotlinInt(int: try int($0)) }
        }
        return ReportSummary(
            from: try int(o["from"]),
            to: try int(o["to"]),
            totalDays: try int(o["total_days"]),
            checkInDays: try int(o["checkin_days"]),
            adherencePercent: try int(o["adherence_percent"]),
            red: try int(o["red"]),
            yellow: try int(o["yellow"]),
            green: try int(o["green"]),
            periodStarts: try kotlinInts("period_starts"),
            cycleLengths: try kotlinInts("cycle_lengths"),
            painWeeks: try list(o["pain_weeks"], painWeek),
            emergencyDays: try kotlinInts("emergency_days")
        )
    }

    static func catalogExercise(_ value: Any?) throws -> CatalogExercise {
        let o = try object(value)
        let id = try string(o["id"])
        let dose = try object(o["dose"])
        let amount = try int(dose["amount"])
        let defaultSets = try int(o["default_sets"])
        let maxSets = try int(o["max_sets"])
        let rest = try int(o["rest_seconds"])
        guard ExerciseId.shared.isValid(id: id), amount >= 1, defaultSets >= 1, defaultSets <= maxSets, rest >= 0 else {
            throw Failure(description: "invalid catalog exercise \(id)")
        }
        return CatalogExercise(
            id: id,
            modality: try modality(o["modality"]),
            loadTags: try list(o["load_tags"], loadTag),
            target: try string(o["target"]),
            summary: try string(o["summary"]),
            dose: ExerciseDose(kind: try doseKind(dose["kind"]), amount: amount),
            defaultSets: defaultSets,
            maxSets: maxSets,
            restSeconds: rest,
            videoRef: try string(o["video_ref"])
        )
    }
}
