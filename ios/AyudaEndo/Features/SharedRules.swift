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

enum RiskIntensityValue: String, Sendable {
    case low = "LOW"
    case medium = "MEDIUM"
    case high = "HIGH"
}

enum DisclaimerValue: String, Sendable, CaseIterable {
    case generalNotMedicalAdvice = "GENERAL_NOT_MEDICAL_ADVICE"
    case pregnancy = "PREGNANCY"
    case breastfeeding = "BREASTFEEDING"
    case anticoagulants = "ANTICOAGULANTS"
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

enum ModalityValue: String, Sendable {
    case strength = "STRENGTH"
    case restorative = "RESTORATIVE"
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

enum EvidenceLevelValue: String, Sendable {
    case high = "HIGH"
    case moderate = "MODERATE"
    case preliminary = "PRELIMINARY"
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
    var riskIntensity: RiskIntensityValue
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

/// A weekly menu as the screen shows it; its grocery list is the one derived on the device (SAF-4).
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

struct GuideSource: Equatable, Sendable {
    var title: String
    var publisher: String
    var year: Int
    var url: String?
}

struct GuideArticle: Equatable, Sendable, Identifiable {
    var id: String
    var title: String
    var summary: String
    var paragraphs: [String]
    var sources: [GuideSource]
    var draft: Bool
}

struct GuideSheet: Equatable, Sendable, Identifiable {
    var id: String
    var compound: String
    var biologicalTarget: String
    var evidence: EvidenceLevelValue
    var bioavailability: String
    var warnings: [String]
    var mandatoryDisclaimer: String
    /// SAF-5 topics this compound has a specific concern for (never the general disclaimer).
    var disclaimerFlags: [DisclaimerValue]
    var sources: [GuideSource]
    var draft: Bool
}

struct GuideContent: Equatable, Sendable {
    var articles: [GuideArticle]
    var sheets: [GuideSheet]
}

// MARK: - Outcomes

enum NutritionResult {
    /// SAF-1: a red flag on the device (nothing was sent) or the edge triage.
    case emergency([EmergencyReasonValue])
    /// A plan to review (HITL); [changed] is the replaced meal, or `nil` for a new weekly plan.
    case proposal(WeeklyNutritionPlan, changed: ReplaceTarget?)
    /// The replacement did not happen; the active plan stays as it was.
    case unchanged
    case failed(GatewayFailure)
}

enum WorkoutResult: Equatable {
    case emergency([EmergencyReasonValue])
    case personalized(TrafficLightValue, [SessionItem])
    case kept(PersonalizeNoticeValue)
    case unavailable
}

/// Today's check-in once triaged on the device (SAF-1/SAF-2), ready to store.
struct CheckInEvaluation: Equatable, Sendable {
    var values: CheckInValues
    var note: String?
    var trafficLight: TrafficLightValue
    var safetyStatus: SafetyStatusValue
    var emergencyReasons: [EmergencyReasonValue]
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
            painScore: kotlinInt(form.painScore),
            painOnset: form.painOnset?.asShared,
            energy: kotlinInt(form.energy),
            bloating: kotlinInt(form.bloating),
            bleedingLevel: form.bleedingLevel?.asShared,
            symptoms: Set(form.symptoms.map { $0.asShared }),
            note: form.note
        )
    }

    /// The onset question only matters, and is only shown, for severe pain (shared `CheckInDraft.asksOnset`).
    static func asksOnset(_ form: CheckInForm) -> Bool { draft(form).asksOnset }

    static func isComplete(_ form: CheckInForm) -> Bool { draft(form).isComplete }

    /// SAF-1/SAF-2: the shared triage on the answers and the note, then the shared traffic light. `nil` for an
    /// incomplete or out-of-range form (nothing to save).
    static func evaluate(_ form: CheckInForm, risk: RiskFlags) -> CheckInEvaluation? {
        let shared = draft(form)
        guard let checkIn = shared.toCheckInOrNull(), let values = CheckInValues(checkIn) else { return nil }
        let note = shared.normalizedNote()
        let evaluation = Triage.shared.evaluate(checkIn: checkIn, profile: risk.toShared(), message: note)
        let light = TrafficLightClassifier.shared.classify(checkIn: checkIn, safety: evaluation)
        return CheckInEvaluation(
            values: values,
            note: note,
            trafficLight: TrafficLightValue(light) ?? .red,
            safetyStatus: SafetyStatusValue(evaluation.status) ?? .emergencyRedirect,
            emergencyReasons: reasons(evaluation.emergencyReasons)
        )
    }

    // MARK: On-device safety (SAF-1, SAF-5)

    static var neutralCheckIn: CheckInValues {
        CheckInValues(OnDeviceSafety.shared.NEUTRAL_CHECK_IN)
            ?? CheckInValues(painScore: 0, painOnset: nil, energy: 3, bloating: 0, bleedingLevel: .none, symptoms: [])
    }

    /// The shared `OnDeviceSafety.redFlags` on today's check-in, its note, the stored emergency and an optional
    /// new [message], before any network call.
    static func redFlags(
        checkIn: CheckInValues,
        risk: RiskFlags,
        note: String?,
        stored: DailyCheckIn?,
        message: String?
    ) -> [EmergencyReasonValue] {
        let storedEmergency = stored.map {
            OnDeviceSafety.shared.storedEmergency(status: $0.safetyStatus.asShared, reasons: $0.emergencyReasons.map { $0.asShared })
        } ?? []
        let flags = OnDeviceSafety.shared.redFlags(
            checkIn: checkIn.toShared() ?? OnDeviceSafety.shared.NEUTRAL_CHECK_IN,
            risk: risk.toShared(),
            note: note,
            storedEmergency: storedEmergency,
            message: message
        )
        return reasons(flags)
    }

    /// SAF-5: the pregnancy, breastfeeding and anticoagulant disclaimers the profile calls for (`nil` = no flags).
    static func profileDisclaimers(_ risk: RiskFlags?) -> [DisclaimerValue] {
        OnDeviceSafety.shared.profileDisclaimers(risk: risk?.toShared()).compactMap { DisclaimerValue(rawValue: $0.name) }
    }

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
            riskStart: Int(ring.riskWindow.startDay),
            riskEnd: Int(ring.riskWindow.endDay),
            riskIntensity: RiskIntensityValue(rawValue: ring.riskWindow.riskIntensity.name) ?? .low,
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

    /// A `NUTRITION_PLAN` request: today's values, the three risk flags, the phases and batch cooking (PRIV-2).
    static func planRequest(checkIn: CheckInValues, risk: RiskFlags, currentPhase: CyclePhase?, projectedPhases: [CyclePhase]?, batchCooking: Bool) -> AgentRequestPayload? {
        guard let shared = checkIn.toShared() else { return nil }
        let phases = projectedPhases.flatMap { (1...7).contains($0.count) ? $0 : nil }
        let request = AgentRequest(
            type: AgentRequestType.nutritionPlan,
            checkIn: shared,
            profile: risk.toShared(),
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
    static func replaceRequest(current: WeeklyNutritionPlan, target: MealTarget, message: String, checkIn: CheckInValues, risk: RiskFlags, currentPhase: CyclePhase?) -> AgentRequestPayload? {
        guard let shared = checkIn.toShared(), let replaceTarget = replaceTarget(target) else { return nil }
        guard let request = NutritionRules.shared.replaceRequest(
            current: current,
            target: replaceTarget,
            message: message,
            checkIn: shared,
            risk: risk.toShared(),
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
        if let emergency = outcome as? NutritionOutcomeEmergency { return .emergency(reasons(emergency.reasons)) }
        if let proposal = outcome as? NutritionOutcomeProposal { return .proposal(proposal.plan, changed: proposal.changed) }
        if outcome is NutritionOutcomeUnchanged { return .unchanged }
        if let failed = outcome as? NutritionOutcomeFailed { return .failed(gatewayFailure(failed.reason)) }
        return .failed(.malformed)
    }

    /// SAF-4: the grocery list rebuilt on the device from the enabled days; ticks carried over from [previous].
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
                            }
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

    // MARK: Movement (SAF-3)

    static var catalog: ExerciseCatalog { ExerciseCatalog.Companion.shared.DEFAULT }

    /// Without a check-in today the day counts as RED (the conservative restorative session).
    static func movementStatus(_ checkIn: TrafficLightValue?) -> TrafficLightValue {
        TrafficLightValue(MovementRules.shared.status(checkIn: checkIn?.asShared)) ?? .red
    }

    /// SAF-3: always the shared gate rule, never chosen by a screen.
    static func modality(_ checkIn: TrafficLightValue?) -> ModalityValue {
        ModalityValue(rawValue: MovementRules.shared.modality(checkIn: checkIn?.asShared).name) ?? .restorative
    }

    static func canPersonalize(_ checkIn: TrafficLightValue?, aiConsent: Bool) -> Bool {
        MovementRules.shared.canPersonalize(checkIn: checkIn?.asShared, aiConsent: aiConsent)
    }

    static func defaultSession(_ checkIn: TrafficLightValue?, pregnant: Bool) -> [SessionItem] {
        sessionItems(MovementRules.shared.defaultSession(checkIn: checkIn?.asShared, pregnant: pregnant, catalog: catalog))
    }

    /// A `WORKOUT_PLAN` request: only today's check-in values, the three risk flags and the phase (PRIV-2).
    static func workoutRequest(checkIn: CheckInValues, risk: RiskFlags, currentPhase: CyclePhase?) -> AgentRequestPayload? {
        guard let shared = checkIn.toShared() else { return nil }
        let request = AgentRequest(
            type: AgentRequestType.workoutPlan,
            checkIn: shared,
            profile: risk.toShared(),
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
    static func workoutOutcome(_ response: AgentResponse, status: TrafficLightValue, pregnant: Bool) -> WorkoutResult {
        let outcome = WorkoutRules.shared.outcome(response: response, status: status.asShared, pregnant: pregnant, catalog: catalog)
        if let emergency = outcome as? WorkoutOutcomeEmergency { return .emergency(reasons(emergency.reasons)) }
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
                modality: ModalityValue(rawValue: exercise.modality.name) ?? .restorative,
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

    // MARK: Knowledge (P7)

    /// The curated content, strictly decoded by the shared rules; `nil` when the file is broken.
    static func decodeKnowledge(_ text: String) -> GuideContent? {
        guard let content = SwiftInterop.shared.decodeKnowledge(text: text) else { return nil }
        func sources(_ list: [KnowledgeSource]) -> [GuideSource] {
            list.map { GuideSource(title: $0.title, publisher: $0.publisher, year: Int($0.year), url: $0.url) }
        }
        return GuideContent(
            articles: content.articles.map { article in
                GuideArticle(
                    id: article.id,
                    title: article.title,
                    summary: article.summary,
                    paragraphs: article.paragraphs,
                    sources: sources(article.sources),
                    draft: article.review.status.name == "DRAFT"
                )
            },
            sheets: content.supplements.map { supplement in
                let sheet = supplement.sheet
                return GuideSheet(
                    id: supplement.id,
                    compound: sheet.compound,
                    biologicalTarget: sheet.biologicalTarget,
                    evidence: EvidenceLevelValue(rawValue: sheet.evidenceLevel.name) ?? .preliminary,
                    bioavailability: sheet.suggestedBioavailabilityNotes,
                    warnings: sheet.warnings,
                    mandatoryDisclaimer: sheet.mandatoryDisclaimer,
                    disclaimerFlags: supplement.disclaimerFlags.compactMap { DisclaimerValue(rawValue: $0.name) },
                    sources: sources(supplement.sources),
                    draft: supplement.review.status.name == "DRAFT"
                )
            }
        )
    }

    /// The shared text normalizer (accents and case folded), as red-flag matching and grocery keys use it.
    static func normalize(_ text: String) -> String { TextNormalizer.shared.normalize(text: text) }

    // MARK: Report scan (P9-S1)

    /// The shared `isLegible` contract on the Vision lines. An illegible result carries no text and no date.
    static func evaluateScan(_ lines: [RecognizedTextLine], today: LocalDate) -> ScanOutcome {
        let result = ScanRules.shared.evaluate(
            lines: lines.map { RecognizedLine(text: $0.text, confidence: $0.confidence) },
            today: clamped(today.epochDay)
        )
        guard result.isLegible else { return .illegible }
        let detected = result.detectedDate.map { LocalDate(epochDay: Int($0.intValue)) }
        return ScanOutcome(isLegible: true, text: result.text, detectedDate: detected)
    }

    /// P10-S2: the report title as the user types it: one line (control characters become spaces), at most
    /// `ReportTitle.MAX_LENGTH` UTF-16 units, never a half emoji. The ends are not trimmed here; saving trims them.
    static func reportTitleInput(_ raw: String) -> String { ReportTitle.shared.input(raw: raw) }

    // MARK: Gynecologist report (P9-S4)

    /// The first day of the default period: the last 90 days, today included.
    static func reportDefaultFrom(today: LocalDate) -> LocalDate {
        LocalDate(epochDay: Int(ReportRules.shared.defaultFrom(today: clamped(today.epochDay))))
    }

    /// Each stored check-in as the report reads it: its stored light, and `emergency` when its stored safety status
    /// is EMERGENCY_REDIRECT. A row out of the shared ranges is skipped (building it would fail a Kotlin `require`).
    static func reportDays(_ records: [DailyCheckIn]) -> [ReportDay] {
        records.compactMap { record -> ReportDay? in
            guard let checkIn = record.checkIn.toShared() else { return nil }
            return ReportDay(
                epochDay: clamped(record.date.epochDay),
                checkIn: checkIn,
                trafficLight: record.trafficLight.asShared,
                emergency: record.safetyStatus == .emergencyRedirect
            )
        }
    }

    /// The shared summary of [records] over [from]...[to]; `nil` when [from] is after [to].
    static func reportSummary(from: LocalDate, to: LocalDate, lastPeriodStart: LocalDate?, records: [DailyCheckIn]) -> ReportSummaryView? {
        guard let summary = ReportRules.shared.summarize(
            from: clamped(from.epochDay),
            to: clamped(to.epochDay),
            lastPeriodStart: kotlinInt(lastPeriodStart?.epochDay),
            days: reportDays(records)
        ) else { return nil }
        return ReportSummaryView(
            from: LocalDate(epochDay: Int(summary.from)),
            to: LocalDate(epochDay: Int(summary.to)),
            totalDays: Int(summary.totalDays),
            checkInDays: Int(summary.checkInDays),
            adherencePercent: Int(summary.adherencePercent),
            red: Int(summary.red),
            yellow: Int(summary.yellow),
            green: Int(summary.green),
            periodStarts: summary.periodStarts.map { day in LocalDate(epochDay: Int(day.intValue)) },
            cycleLengths: summary.cycleLengths.map { length in Int(length.intValue) },
            painWeeks: summary.painWeeks.map { week in
                PainWeekView(
                    start: LocalDate(epochDay: Int(week.start)),
                    days: Int(week.days),
                    meanPainTenths: week.meanPainTenths.map { tenths in Int(tenths.intValue) },
                    maxPain: week.maxPain.map { pain in Int(pain.intValue) }
                )
            },
            emergencyDays: summary.emergencyDays.map { day in LocalDate(epochDay: Int(day.intValue)) }
        )
    }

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

    private static func reasons(_ list: [EmergencyReason]) -> [EmergencyReasonValue] {
        list.compactMap { EmergencyReasonValue($0) }
    }

    private static func kotlinInt(_ value: Int?) -> KotlinInt? {
        value.map { KotlinInt(int: clamped($0)) }
    }

    /// Kotlin `Int` is 32-bit: out-of-range values keep their side instead of trapping.
    static func clamped(_ value: Int) -> Int32 {
        Int32(clamping: value)
    }
}
