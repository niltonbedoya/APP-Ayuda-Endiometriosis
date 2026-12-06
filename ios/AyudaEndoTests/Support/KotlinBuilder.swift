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

    // MARK: Personal reminders (reminder_rules.json)

    static func alertOffset(_ v: Any?) throws -> AlertOffset {
        try pick(v, [AlertOffset.atTime, AlertOffset.min5, AlertOffset.min10, AlertOffset.min15,
                     AlertOffset.min30, AlertOffset.min60]) { $0.name }
    }

    static func kotlinInts(_ value: Any?) throws -> [KotlinInt] {
        try array(value).map { KotlinInt(int: try int($0)) }
    }

    static func reminder(_ value: Any?) throws -> Reminder {
        let o = try object(value)
        return Reminder(
            id: try string(o["id"]),
            name: try string(o["name"]),
            times: try kotlinInts(o["times"]),
            days: try kotlinInts(o["days"]),
            alertOffset: try alertOffset(o["alert_offset"])
        )
    }

    static func reminderLogEntry(_ value: Any?) throws -> ReminderLogEntry {
        let o = try object(value)
        return ReminderLogEntry(
            reminderId: try string(o["reminder_id"]),
            name: try string(o["name"]),
            scheduledEpochDay: try int(o["scheduled_day"]),
            scheduledMinute: try int(o["scheduled_minute"]),
            markedEpochDay: try int(o["marked_day"]),
            markedMinute: try int(o["marked_minute"])
        )
    }

    // MARK: Enums (entries listed explicitly; the lookup compares the Kotlin wire name)

    static func pick<E>(_ value: Any?, _ entries: [E], _ name: (E) -> String) throws -> E {
        let wanted = try string(value)
        guard let entry = entries.first(where: { name($0) == wanted }) else { throw Failure(description: "unknown entry \(wanted)") }
        return entry
    }

    static func flowLevel(_ v: Any?) throws -> FlowLevel {
        try pick(v, [FlowLevel.none, FlowLevel.spotting, FlowLevel.light, FlowLevel.moderate,
                     FlowLevel.heavy, FlowLevel.veryHeavy]) { $0.name }
    }

    static func trafficLight(_ v: Any?) throws -> TrafficLight {
        try pick(v, [TrafficLight.red, TrafficLight.yellow, TrafficLight.green]) { $0.name }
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

    static func mealSlot(_ v: Any?) throws -> MealSlot {
        try pick(v, [MealSlot.breakfast, MealSlot.lunch, MealSlot.dinner]) { $0.name }
    }

    static func modality(_ v: Any?) throws -> Modality {
        try pick(v, [Modality.strength, Modality.gentle]) { $0.name }
    }

    static func exerciseCategory(_ v: Any?) throws -> ExerciseCategory {
        try pick(v, [ExerciseCategory.relaxation, ExerciseCategory.breathing, ExerciseCategory.meditation,
                     ExerciseCategory.pelvicFloor, ExerciseCategory.stretching, ExerciseCategory.strength]) { $0.name }
    }

    static func loadTag(_ v: Any?) throws -> LoadTag {
        try pick(v, [LoadTag.heavyLoad, LoadTag.highIntraAbdominalPressure, LoadTag.highIntensity, LoadTag.impact]) { $0.name }
    }

    static func cyclePhase(_ v: Any?) throws -> CyclePhase {
        try pick(v, [CyclePhase.menstrual, CyclePhase.follicular, CyclePhase.ovulatory, CyclePhase.luteal]) { $0.name }
    }

    static func intensity(_ v: Any?) throws -> Intensity {
        try pick(v, [Intensity.low, Intensity.medium, Intensity.high]) { $0.name }
    }

    static func doseKind(_ v: Any?) throws -> DoseKind {
        try pick(v, [DoseKind.time, DoseKind.reps]) { $0.name }
    }

    // MARK: Model objects

    static func checkIn(_ value: Any?) throws -> CheckIn {
        let o = try object(value)
        let pain = try int(o["discomfort"])
        let energy = try int(o["energy"])
        let bloating = try int(o["bloating"])
        // CheckIn.DISCOMFORT_RANGE, ENERGY_RANGE, BLOATING_RANGE.
        guard (0...10).contains(pain), (1...5).contains(energy), (0...3).contains(bloating) else { throw Failure(description: "check-in out of range") }
        return CheckIn(
            discomfort: pain,
            energy: energy,
            bloating: bloating,
            flowLevel: try flowLevel(o["flow_level"])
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
            digestiveTags: try ifPresent(o["digestive_tags"], digestiveTags),
            slot: try ifPresent(o["slot"], mealSlot)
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
            movementNotes: try ifPresent(o["movement_notes"], string) ?? ""
        )
    }

    static func workoutPlan(_ value: Any?, syntheticIds: Bool = false) throws -> WorkoutPlan {
        let o = try object(value)
        let exercises = try array(o["exercises"]).enumerated().map { index, item in
            try exercise(item, exerciseId: syntheticIds ? "vector_exercise_\(index)" : nil)
        }
        return WorkoutPlan(
            modality: try modality(o["modality"]),
            exercises: exercises,
            intensityGuidelines: try ifPresent(o["intensity_guidelines"], strings) ?? []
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

    static func wellnessState(_ value: Any?) throws -> WellnessState {
        let o = try object(value)
        let window = try object(o["projected_low_energy_window"])
        let start = try int(window["start_day"])
        let end = try int(window["end_day"])
        let cycleDay = try int(o["cycle_day"])
        let confidence = try double(o["estimate_confidence"])
        guard start >= 1, end >= start, cycleDay >= 1, (0.0...1.0).contains(confidence) else {
            throw Failure(description: "wellness state out of range")
        }
        return WellnessState(
            currentPhase: try cyclePhase(o["current_phase"]),
            trafficLightStatus: try trafficLight(o["traffic_light_status"]),
            cycleDay: cycleDay,
            estimateConfidence: confidence,
            projectedLowEnergyWindow: LowEnergyWindow(startDay: start, endDay: end, intensity: try intensity(window["intensity"]))
        )
    }

    // MARK: Records export (R4)

    static func exportDay(_ value: Any?) throws -> ExportDay {
        let o = try object(value)
        return ExportDay(
            epochDay: try int(o["day"]),
            checkIn: try checkIn(o["checkin"]),
            trafficLight: try trafficLight(o["traffic_light"]),
            note: try ifPresent(o["note"], string)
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
            category: try exerciseCategory(o["category"]),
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
