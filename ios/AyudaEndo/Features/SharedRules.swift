// `@preconcurrency`: Kotlin classes exported by the KMP framework are not `Sendable`. Every function here is
// `@MainActor` and only touches Kotlin objects synchronously, so no Kotlin object ever crosses an actor boundary.
@preconcurrency import Shared
import Foundation

// The single seam between the SwiftUI features and the shared Kotlin rules (P8-S2). Every rule the screens apply comes
// from `Shared`; this file only converts values. Kotlin enums are read by their stable `name` (the wire name), never by
// their Swift spelling, and nothing here calls a Kotlin constructor or function that could fail a `require` on user
// input: values are checked first, or the shared null-returning facades are used.

// MARK: - Swift mirrors of shared enums (raw value = Kotlin entry name)

enum CyclePhaseValue: String, Sendable, CaseIterable {
    case menstrual = "MENSTRUAL"
    case follicular = "FOLLICULAR"
    case ovulatory = "OVULATORY"
    case luteal = "LUTEAL"
}

enum IntensityValue: String, Sendable {
    case low = "LOW"
    case medium = "MEDIUM"
    case high = "HIGH"
}

enum ProfileErrorValue: String, Sendable, CaseIterable {
    case lastPeriodMissing = "LAST_PERIOD_MISSING"
    case lastPeriodInFuture = "LAST_PERIOD_IN_FUTURE"
    case cycleLengthOutOfRange = "CYCLE_LENGTH_OUT_OF_RANGE"
    case periodLengthOutOfRange = "PERIOD_LENGTH_OUT_OF_RANGE"
}

/// What the app must show before the main destinations (shared `AppGate`).
enum AppGateValue: String, Sendable {
    case storageLocked = "STORAGE_LOCKED"
    case storageUnavailable = "STORAGE_UNAVAILABLE"
    case consentRequired = "CONSENT_REQUIRED"
    case profileRequired = "PROFILE_REQUIRED"
    case ready = "READY"
}

/// The three texts consent v5 accepts (shared `ConsentDocument`), in the order the consent screen shows them.
enum ConsentDocumentValue: String, Sendable, CaseIterable {
    case wellnessDisclaimer = "WELLNESS_DISCLAIMER"
    case termsOfUse = "TERMS_OF_USE"
    case privacyPolicy = "PRIVACY_POLICY"

    var asShared: ConsentDocument {
        switch self {
        case .wellnessDisclaimer: return ConsentDocument.wellnessDisclaimer
        case .termsOfUse: return ConsentDocument.termsOfUse
        case .privacyPolicy: return ConsentDocument.privacyPolicy
        }
    }
}

enum ModalityValue: String, Sendable {
    case strength = "STRENGTH"
    case gentle = "GENTLE"
}

/// The six kinds of exercise "Explorar por tipo" groups the catalog by (shared `ExerciseCategory`), in screen order.
enum ExerciseCategoryValue: String, CaseIterable, Sendable, Identifiable {
    case relaxation = "RELAXATION"
    case breathing = "BREATHING"
    case meditation = "MEDITATION"
    case pelvicFloor = "PELVIC_FLOOR"
    case stretching = "STRETCHING"
    case strength = "STRENGTH"

    var id: String { rawValue }
}

/// How well a category suits today (shared `CategoryFit`): the note shown next to it.
enum CategoryFitValue: String, Sendable {
    case suggested = "SUGGESTED"
    case fine = "FINE"
    case notToday = "NOT_TODAY"
}

enum DoseKindValue: String, Sendable {
    case time = "TIME"
    case reps = "REPS"
}

enum PersonalizeNoticeValue: String, Sendable {
    case offline = "OFFLINE"
    case timeout = "TIMEOUT"
    case keptDefault = "KEPT_DEFAULT"
}

enum TimerPhaseValue: String, Sendable {
    case work = "WORK"
    case rest = "REST"
    case finished = "FINISHED"
}

enum DigestiveLevelValue: String, Sendable {
    case low = "LOW"
    case medium = "MEDIUM"
    case high = "HIGH"
}

/// The part of the day a meal belongs to, by its wire value (`MealSlot.name`).
enum MealSlotValue: String, Sendable {
    case breakfast = "BREAKFAST"
    case lunch = "LUNCH"
    case dinner = "DINNER"
}

enum GroceryCategoryValue: String, Sendable, CaseIterable {
    case produce = "PRODUCE"
    case fruit = "FRUIT"
    case fish = "FISH"
    case meat = "MEAT"
    case eggs = "EGGS"
    case dairy = "DAIRY"
    case dairyAlt = "DAIRY_ALT"
    case legumes = "LEGUMES"
    case grains = "GRAINS"
    case nuts = "NUTS"
    case spices = "SPICES"
    case pantry = "PANTRY"
    case frozen = "FROZEN"
    case other = "OTHER"
}

/// Ingredient units by their wire value (`MeasureUnit.wire`).
enum MeasureUnitValue: String, Sendable, CaseIterable {
    case g, kg, ml, l, unit, tbsp, tsp, clove, bunch, pinch

    /// Mirrors `MeasureUnit.baseUnit`: mass in grams, volume in millilitres.
    var baseUnit: MeasureUnitValue {
        switch self {
        case .kg: return .g
        case .l: return .ml
        default: return self
        }
    }

    /// Mirrors `MeasureUnit.toBaseFactor`.
    var toBaseFactor: Double { self == .kg || self == .l ? 1000 : 1 }
}

// MARK: - Swift views of shared results (what the screens render)

/// Home (shared `HomeRingState`). [days] has one entry per ring segment; `nil` = not logged.
struct HomeState: Equatable, Sendable {
    var dayOfCycle: Int
    var days: [TrafficLightValue?]
    var today: TrafficLightValue
    var todayProjected: Bool
    var phase: CyclePhaseValue
    var riskStart: Int
    var riskEnd: Int
    var intensity: IntensityValue
    var lowConfidence: Bool
    var overdue: Bool
    var longOverdue: Bool
}

struct IngredientView: Equatable, Sendable {
    var name: String
    var quantity: Double
    var unit: MeasureUnitValue
}

struct DigestiveTagsView: Equatable, Sendable {
    var gluten: Bool
    var dairyCasein: Bool
    var histamine: DigestiveLevelValue
    var legumesLectins: Bool
    var fodmap: DigestiveLevelValue
}

struct MealView: Equatable, Sendable {
    var name: String
    var ingredients: [IngredientView]
    var tags: DigestiveTagsView?
    /// `nil` for a plan stored before slots existed: the screen then shows no label.
    var slot: MealSlotValue? = nil
}

struct MenuDayView: Equatable, Sendable, Identifiable {
    var dayIndex: Int
    var enabled: Bool
    var batchCooking: Bool
    var meals: [MealView]
    var id: Int { dayIndex }
}

struct GroceryLineView: Equatable, Sendable, Identifiable {
    var item: String
    var displayName: String
    var quantity: Double
    var unit: MeasureUnitValue
    var category: GroceryCategoryValue
    var checked: Bool
    var id: String { "\(item):\(unit.rawValue)" }
}

/// A weekly menu as the screen shows it; its grocery list is the one derived on the device (WEL-3).
struct MenuPlanView: Equatable, Sendable {
    var days: [MenuDayView]
    var grocery: [GroceryLineView]
    var seasonality: [String]

    func meal(dayIndex: Int, mealIndex: Int) -> MealView? {
        guard let day = days.first(where: { $0.dayIndex == dayIndex }), day.meals.indices.contains(mealIndex) else { return nil }
        return day.meals[mealIndex]
    }
}

/// The meal a replacement targets: the plan day's own `day_index` and the 0-based meal position.
struct MealTarget: Equatable, Hashable, Sendable {
    var dayIndex: Int
    var mealIndex: Int
}

/// One exercise of the day's session: catalog values only (the model's names and notes are never kept).
struct SessionItem: Equatable, Sendable, Identifiable {
    var exerciseId: String
    var sets: Int
    var doseKind: DoseKindValue
    var amount: Int
    var restSeconds: Int
    var modality: ModalityValue
    var hasLoadTags: Bool
    var id: String { exerciseId }
}

/// The shared `SetTimerState`, as plain values.
struct TimerSnapshot: Equatable, Sendable {
    var exerciseId: String
    var set: Int
    var sets: Int
    var phase: TimerPhaseValue
    var remainingSeconds: Int?
    var paused: Bool
    var doseKind: DoseKindValue
    var amount: Int
    var counting: Bool
}

// MARK: - Outcomes

enum NutritionResult {
    /// A plan to review (HITL); [changed] is the replaced meal, or `nil` for a new weekly plan.
    case proposal(WeeklyNutritionPlan, changed: ReplaceTarget?)
    /// The replacement did not happen; the active plan stays as it was.
    case unchanged
    case failed(GatewayFailure)
}

enum WorkoutResult: Equatable {
    case personalized(TrafficLightValue, [SessionItem])
    case kept(PersonalizeNoticeValue)
    case unavailable
}

/// Today's check-in with its traffic light, ready to store. Nothing else is derived from the answers (WEL-1).
struct PreparedCheckIn: Equatable, Sendable {
    var values: CheckInValues
    var note: String?
    var trafficLight: TrafficLightValue
}

// MARK: - The shared rules

@MainActor
enum SharedRules {
    // MARK: Consent and gate

    static var consentVersion: Int { Int(ConsentRules.shared.CURRENT_VERSION) }

    static func isCurrentConsent(_ record: ConsentRecord?) -> Bool {
        ConsentRules.shared.isCurrent(acceptedVersion: kotlinInt(record?.version))
    }

    static func gate(acceptedVersion: Int?, hasProfile: Bool) -> AppGateValue {
        let gate = ConsentRules.shared.gate(acceptedVersion: kotlinInt(acceptedVersion), hasProfile: hasProfile)
        return AppGateValue(rawValue: gate.name) ?? .consentRequired
    }

    /// v5: true only once every one of the three documents is checked.
    static func canAcceptConsent(_ checked: Set<ConsentDocumentValue>) -> Bool {
        ConsentRules.shared.canAccept(accepted: Set(checked.map(\.asShared)))
    }

    /// The public page of [document] on the edge host (the same base URL config as the gateway), or `nil` without one.
    static func consentDocumentURL(_ document: ConsentDocumentValue, baseURL: String?) -> URL? {
        ConsentRules.shared.documentUrl(baseUrl: baseURL, document: document.asShared).flatMap { URL(string: $0) }
    }

    // MARK: Profile

    static func validateProfile(lastPeriodStart: LocalDate?, cycleLength: Int, periodLength: Int, today: LocalDate) -> Set<ProfileErrorValue> {
        let errors = ProfileRules.shared.validate(
            lastPeriodStart: lastPeriodStart.map { KotlinInt(int: clamped($0.epochDay)) },
            cycleLength: clamped(cycleLength),
            periodLength: clamped(periodLength),
            today: clamped(today.epochDay)
        )
        return Set(errors.compactMap { ProfileErrorValue(rawValue: $0.name) })
    }

    // MARK: Check-in

    static var noteMaxLength: Int { Int(CheckInDraft.Companion.shared.NOTE_MAX_LENGTH) }

    static func draft(_ form: CheckInForm) -> CheckInDraft {
        CheckInDraft(
            discomfort: kotlinInt(form.discomfort),
            energy: kotlinInt(form.energy),
            bloating: kotlinInt(form.bloating),
            flowLevel: form.flowLevel?.asShared,
            note: form.note
        )
    }

    static func isComplete(_ form: CheckInForm) -> Bool { draft(form).isComplete }

    /// The answers and the note with the shared traffic light (WEL-1: the app never evaluates what is logged).
    /// `nil` for an incomplete or out-of-range form (nothing to save).
    static func prepare(_ form: CheckInForm) -> PreparedCheckIn? {
        let shared = draft(form)
        guard let checkIn = shared.toCheckInOrNull(), let values = CheckInValues(checkIn) else { return nil }
        let light = TrafficLightClassifier.shared.classify(checkIn: checkIn)
        return PreparedCheckIn(values: values, note: shared.normalizedNote(), trafficLight: TrafficLightValue(light) ?? .red)
    }

    // MARK: Wellness (WEL-1)

    /// `tel:112`: the help page opens the dialer with it and never calls directly.
    static var helpDialURI: String { WellnessContent.shared.DIAL_URI }

    // MARK: Requests

    /// Sent when there is no check-in today: no discomfort, middle energy, no bloating, no bleeding (Android
    /// `LoadNutritionContextUseCase.NEUTRAL_CHECK_IN`).
    static let neutralCheckIn = CheckInValues(discomfort: 0, energy: 3, bloating: 0, flowLevel: .none)

    // MARK: Cycle and Home

    static var lookbackDays: Int { Int(CycleInputs.shared.LOOKBACK_DAYS) }

    static func forecast(profile: UserProfile, records: [DailyCheckIn], today: LocalDate) -> CycleForecast? {
        let checkIns = records.compactMap { record -> DatedCheckIn? in
            guard let checkIn = record.checkIn.toShared() else { return nil }
            return DatedCheckIn(epochDay: clamped(record.date.epochDay), checkIn: checkIn)
        }
        return CycleInputs.shared.forecast(
            today: clamped(today.epochDay),
            lastPeriodStart: clamped(profile.lastPeriodStart.epochDay),
            cycleLength: clamped(profile.cycleLength),
            periodLength: clamped(profile.periodLength),
            checkIns: checkIns
        )
    }

    static func cycleStart(_ forecast: CycleForecast) -> LocalDate { LocalDate(epochDay: Int(forecast.cycleStart)) }

    static func homeState(forecast: CycleForecast, today: LocalDate, records: [DailyCheckIn]) -> HomeState {
        var stored: [KotlinInt: TrafficLight] = [:]
        for record in records where stored[KotlinInt(int: clamped(record.date.epochDay))] == nil {
            stored[KotlinInt(int: clamped(record.date.epochDay))] = record.trafficLight.asShared
        }
        let ring = HomeRing.shared.state(forecast: forecast, today: clamped(today.epochDay), stored: stored)
        let count = ring.days.count
        let days: [TrafficLightValue?] = (0..<count).map { index in
            ring.dayStatus(index: Int32(index)).flatMap { TrafficLightValue($0) }
        }
        return HomeState(
            dayOfCycle: Int(ring.dayOfCycle),
            days: days,
            today: TrafficLightValue(ring.today) ?? .yellow,
            todayProjected: ring.todayProjected,
            phase: CyclePhaseValue(rawValue: ring.phase.name) ?? .follicular,
            riskStart: Int(ring.lowEnergyWindow.startDay),
            riskEnd: Int(ring.lowEnergyWindow.endDay),
            intensity: IntensityValue(rawValue: ring.lowEnergyWindow.intensity.name) ?? .low,
            lowConfidence: ring.lowConfidence,
            overdue: ring.overdue,
            longOverdue: ring.longOverdue
        )
    }

    /// Plan days 1–7 (offset 0 is today), or `nil` without a forecast.
    static func projectedPhases(_ forecast: CycleForecast?) -> [CyclePhase]? {
        NutritionRules.shared.projectedPhases(forecast: forecast)
    }

    static func currentPhase(_ forecast: CycleForecast?) -> CyclePhase? { forecast?.today.phase }

    // MARK: Nutrition

    static var planDays: Int { Int(NutritionRules.shared.PLAN_DAYS) }

    /// A `NUTRITION_PLAN` request: today's values, the phases and batch cooking (PRIV-2).
    static func planRequest(checkIn: CheckInValues, currentPhase: CyclePhase?, projectedPhases: [CyclePhase]?, batchCooking: Bool) -> AgentRequestPayload? {
        guard let shared = checkIn.toShared() else { return nil }
        let phases = projectedPhases.flatMap { (1...7).contains($0.count) ? $0 : nil }
        let request = AgentRequest(
            type: AgentRequestType.nutritionPlan,
            checkIn: shared,
            currentPhase: currentPhase,
            message: nil,
            projectedPhases: phases,
            batchCooking: KotlinBoolean(bool: batchCooking),
            currentPlan: nil,
            replaceTarget: nil
        )
        return AgentRequestPayload(request)
    }

    /// `nil` when there is nothing to send: a blank or overlong message, or a target that no longer exists.
    static func replaceRequest(current: WeeklyNutritionPlan, target: MealTarget, message: String, checkIn: CheckInValues, currentPhase: CyclePhase?) -> AgentRequestPayload? {
        guard let shared = checkIn.toShared(), let replaceTarget = replaceTarget(target) else { return nil }
        guard let request = NutritionRules.shared.replaceRequest(
            current: current,
            target: replaceTarget,
            message: message,
            checkIn: shared,
            currentPhase: currentPhase
        ) else { return nil }
        return AgentRequestPayload(request)
    }

    /// A Kotlin `ReplaceTarget`, or `nil` for indexes its `require` would reject.
    static func replaceTarget(_ target: MealTarget) -> ReplaceTarget? {
        guard (1...7).contains(target.dayIndex), target.mealIndex >= 0 else { return nil }
        return ReplaceTarget(dayIndex: Int32(target.dayIndex), mealIndex: Int32(target.mealIndex))
    }

    static func mealTarget(_ target: ReplaceTarget) -> MealTarget {
        MealTarget(dayIndex: Int(target.dayIndex), mealIndex: Int(target.mealIndex))
    }

    static func planOutcome(_ response: AgentResponse) -> NutritionResult {
        nutritionResult(NutritionRules.shared.planOutcome(response: response))
    }

    static func replaceOutcome(_ response: AgentResponse, current: WeeklyNutritionPlan, target: MealTarget) -> NutritionResult {
        guard let replaceTarget = replaceTarget(target) else { return .unchanged }
        return nutritionResult(NutritionRules.shared.replaceOutcome(response: response, current: current, target: replaceTarget))
    }

    private static func nutritionResult(_ outcome: NutritionOutcome) -> NutritionResult {
        if let proposal = outcome as? NutritionOutcomeProposal { return .proposal(proposal.plan, changed: proposal.changed) }
        if outcome is NutritionOutcomeUnchanged { return .unchanged }
        if let failed = outcome as? NutritionOutcomeFailed { return .failed(gatewayFailure(failed.reason)) }
        return .failed(.malformed)
    }

    /// WEL-3: the grocery list rebuilt on the device from the enabled days; ticks carried over from [previous].
    static func withDeviceGroceryList(_ plan: WeeklyNutritionPlan, previous: [GroceryItem]) -> WeeklyNutritionPlan {
        plan.withDeviceGroceryList(previous: previous)
    }

    /// One grocery line ticked or unticked, then the list rebuilt from the menu.
    static func toggling(_ plan: WeeklyNutritionPlan, item: String, unit: MeasureUnitValue, checked: Bool) -> WeeklyNutritionPlan {
        let toggled = plan.groceryList.map { line -> GroceryItem in
            guard line.item == item, line.unit.wire == unit.rawValue else { return line }
            return GroceryItem(
                item: line.item,
                displayName: line.displayName,
                quantity: line.quantity,
                unit: line.unit,
                category: line.category,
                checked: checked,
                sources: line.sources
            )
        }
        return plan.withDeviceGroceryList(previous: toggled)
    }

    /// The shared edge sanitizer: true when nothing would be left to send.
    static func isBlankForEdge(_ message: String) -> Bool {
        NonBlankKt.isBlankAfterEdgeSanitizing(message)
    }

    static func planView(_ plan: WeeklyNutritionPlan) -> MenuPlanView {
        MenuPlanView(
            days: plan.days.map { day in
                MenuDayView(
                    dayIndex: Int(day.dayIndex),
                    enabled: day.enabled,
                    batchCooking: day.batchCookingFlag?.boolValue == true,
                    meals: day.meals.map { meal in
                        MealView(
                            name: meal.name,
                            ingredients: meal.ingredients.map { ingredient in
                                IngredientView(
                                    name: ingredient.name.trimmingCharacters(in: .whitespacesAndNewlines),
                                    quantity: ingredient.quantity,
                                    unit: MeasureUnitValue(rawValue: ingredient.unit.wire) ?? .unit
                                )
                            },
                            tags: meal.digestiveTags.map { tags in
                                DigestiveTagsView(
                                    gluten: tags.gluten,
                                    dairyCasein: tags.dairyCasein,
                                    histamine: DigestiveLevelValue(rawValue: tags.histamine.name) ?? .high,
                                    legumesLectins: tags.legumesLectins,
                                    fodmap: DigestiveLevelValue(rawValue: tags.fodmap.name) ?? .high
                                )
                            },
                            slot: meal.slot.flatMap { MealSlotValue(rawValue: $0.name) }
                        )
                    }
                )
            },
            grocery: plan.groceryList.map { line in
                GroceryLineView(
                    item: line.item,
                    displayName: line.displayName,
                    quantity: line.quantity,
                    unit: MeasureUnitValue(rawValue: line.unit.wire) ?? .unit,
                    category: GroceryCategoryValue(rawValue: line.category.name) ?? .other,
                    checked: line.checked
                )
            },
            seasonality: plan.seasonalityNotes
        )
    }

    // MARK: Movement (WEL-2)

    static var catalog: ExerciseCatalog { ExerciseCatalog.Companion.shared.DEFAULT }

    /// Without a check-in today the day counts as RED (the conservative gentle session).
    static func movementStatus(_ checkIn: TrafficLightValue?) -> TrafficLightValue {
        TrafficLightValue(MovementRules.shared.status(checkIn: checkIn?.asShared)) ?? .red
    }

    /// WEL-2: always the shared gate rule, never chosen by a screen.
    static func modality(_ checkIn: TrafficLightValue?) -> ModalityValue {
        ModalityValue(rawValue: MovementRules.shared.modality(checkIn: checkIn?.asShared).name) ?? .gentle
    }

    static func canPersonalize(_ checkIn: TrafficLightValue?, aiConsent: Bool) -> Bool {
        MovementRules.shared.canPersonalize(checkIn: checkIn?.asShared, aiConsent: aiConsent)
    }

    static func defaultSession(_ checkIn: TrafficLightValue?) -> [SessionItem] {
        sessionItems(MovementRules.shared.defaultSession(checkIn: checkIn?.asShared, catalog: catalog))
    }

    // MARK: Categories (S7, WEL-2)

    /// The Kotlin category behind [category], found through the catalog entries that carry it.
    private static func sharedCategory(_ category: ExerciseCategoryValue) -> ExerciseCategory? {
        catalog.exercises.first { $0.category.name == category.rawValue }?.category
    }

    /// The catalog exercises of [category], in catalog order, with their default sets.
    static func categoryExercises(_ category: ExerciseCategoryValue) -> [SessionItem] {
        guard let shared = sharedCategory(category) else { return [] }
        return catalog.byCategory(category: shared).map { entry in
            SessionItem(
                exerciseId: entry.id,
                sets: Int(entry.defaultSets),
                doseKind: DoseKindValue(rawValue: entry.dose.kind.name) ?? .time,
                amount: Int(entry.dose.amount),
                restSeconds: Int(entry.restSeconds),
                modality: ModalityValue(rawValue: entry.modality.name) ?? .gentle,
                hasLoadTags: !entry.loadTags.isEmpty
            )
        }
    }

    /// A catalog exercise by id, with its default sets, or `nil` for an unknown id.
    static func catalogItem(_ exerciseId: String) -> SessionItem? {
        for category in ExerciseCategoryValue.allCases {
            if let item = categoryExercises(category).first(where: { $0.exerciseId == exerciseId }) { return item }
        }
        return nil
    }

    /// The note for [category] on today's day: always the shared rule.
    static func categoryFit(_ category: ExerciseCategoryValue, checkIn: TrafficLightValue?) -> CategoryFitValue {
        guard let shared = sharedCategory(category) else { return .notToday }
        let fit = MovementRules.shared.categoryFit(category: shared, checkIn: checkIn?.asShared)
        return CategoryFitValue(rawValue: fit.name) ?? .notToday
    }

    /// WEL-2: whether the exercise may be started today. Strength never on a RED day or without a check-in; an id the
    /// catalog does not know never.
    static func canStart(_ exerciseId: String, checkIn: TrafficLightValue?) -> Bool {
        guard let entry = catalog.byId(id: exerciseId) else { return false }
        return MovementRules.shared.canStart(exercise: entry, checkIn: checkIn?.asShared)
    }

    /// A `WORKOUT_PLAN` request: only today's check-in values and the phase (PRIV-2).
    static func workoutRequest(checkIn: CheckInValues, currentPhase: CyclePhase?) -> AgentRequestPayload? {
        guard let shared = checkIn.toShared() else { return nil }
        let request = AgentRequest(
            type: AgentRequestType.workoutPlan,
            checkIn: shared,
            currentPhase: currentPhase,
            message: nil,
            projectedPhases: nil,
            batchCooking: nil,
            currentPlan: nil,
            replaceTarget: nil
        )
        return AgentRequestPayload(request)
    }

    /// The shared client gate (`WorkoutGate.evaluate` inside `WorkoutRules.outcome`) decides what is shown.
    static func workoutOutcome(_ response: AgentResponse, status: TrafficLightValue) -> WorkoutResult {
        let outcome = WorkoutRules.shared.outcome(response: response, status: status.asShared, catalog: catalog)
        if let personalized = outcome as? WorkoutOutcomePersonalized {
            return .personalized(TrafficLightValue(personalized.status) ?? status, sessionItems(personalized.session))
        }
        if let kept = outcome as? WorkoutOutcomeKept { return .kept(PersonalizeNoticeValue(rawValue: kept.notice.name) ?? .keptDefault) }
        if outcome is WorkoutOutcomeUnavailable { return .unavailable }
        return .kept(.keptDefault)
    }

    static func notice(for failure: GatewayFailure) -> PersonalizeNoticeValue {
        PersonalizeNoticeValue(rawValue: WorkoutRules.shared.notice(failure: failure.asShared).name) ?? .keptDefault
    }

    private static func sessionItems(_ session: [SessionExercise]) -> [SessionItem] {
        session.map { exercise in
            SessionItem(
                exerciseId: exercise.exerciseId,
                sets: Int(exercise.sets),
                doseKind: DoseKindValue(rawValue: exercise.dose.kind.name) ?? .time,
                amount: Int(exercise.dose.amount),
                restSeconds: Int(exercise.restSeconds),
                modality: ModalityValue(rawValue: exercise.modality.name) ?? .gentle,
                hasLoadTags: !exercise.loadTags.isEmpty
            )
        }
    }

    // MARK: Set timer

    /// The shared timer for [item], through the non-throwing factory (`nil` for impossible values).
    static func startTimer(_ item: SessionItem) -> SetTimerState? {
        guard let plan = TimerPlan.Companion.shared.orNull(
            exerciseId: item.exerciseId,
            sets: clamped(item.sets),
            doseKind: item.doseKind == .time ? DoseKind.time : DoseKind.reps,
            amount: clamped(item.amount),
            restSeconds: clamped(item.restSeconds)
        ) else { return nil }
        return SetTimerState.Companion.shared.start(plan: plan)
    }

    static func snapshot(_ state: SetTimerState) -> TimerSnapshot {
        TimerSnapshot(
            exerciseId: state.plan.exerciseId,
            set: Int(state.set),
            sets: Int(state.plan.sets),
            phase: TimerPhaseValue(rawValue: state.phase.name) ?? .finished,
            remainingSeconds: state.remainingSeconds.map { Int($0.intValue) },
            paused: state.paused,
            doseKind: DoseKindValue(rawValue: state.plan.doseKind.name) ?? .time,
            amount: Int(state.plan.amount),
            counting: state.counting
        )
    }

    // MARK: Records export (R4)

    /// The first day of the default range: the last `ExportRules.DEFAULT_DAYS` days, today included.
    static func exportDefaultFrom(today: LocalDate) -> LocalDate {
        LocalDate(epochDay: Int(ExportRules.shared.defaultFrom(today: clamped(today.epochDay))))
    }

    /// The stored days inside [from]...[to] as the shared rule lists them: one per date, ascending, each with its
    /// stored light and note. A row out of the shared ranges is skipped (building it would fail a Kotlin `require`).
    static func exportRows(from: LocalDate, to: LocalDate, records: [DailyCheckIn]) -> [ExportDay] {
        let days = records.compactMap { record -> ExportDay? in
            guard let checkIn = record.checkIn.toShared() else { return nil }
            return ExportDay(
                epochDay: clamped(record.date.epochDay),
                checkIn: checkIn,
                trafficLight: record.trafficLight.asShared,
                note: record.note
            )
        }
        return ExportRules.shared.rows(from: clamped(from.epochDay), to: clamped(to.epochDay), days: days)
    }

    /// The shared CSV of [rows]: UTF-8 text with its BOM, CRLF line ends and the fixed English header.
    static func exportCsv(_ rows: [ExportDay]) -> String { ExportRules.shared.csv(rows: rows) }

    // MARK: Helpers

    static func gatewayFailure(_ shared: Shared.GatewayFailure) -> GatewayFailure {
        switch shared.name {
        case "OFFLINE": return .offline
        case "TIMEOUT": return .timeout
        case "REJECTED": return .rejected
        case "UNAVAILABLE": return .unavailable
        default: return .malformed
        }
    }

    private static func kotlinInt(_ value: Int?) -> KotlinInt? {
        value.map { KotlinInt(int: clamped($0)) }
    }

    /// Kotlin `Int` is 32-bit: out-of-range values keep their side instead of trapping.
    static func clamped(_ value: Int) -> Int32 {
        Int32(clamping: value)
    }
}
