// `@preconcurrency`: Kotlin plans stay on the main actor; only their JSON (`StoredNutritionPlan`) crosses actors.
@preconcurrency import Shared
import Foundation
import Observation

// "Comida" (P5, P8-S1), mirroring Android `NutritionUseCases.kt` and `NutritionViewModel.kt`. HITL: a menu from the
// edge is only a proposal until the user chooses it. SAF-4: every grocery list shown or stored is rebuilt on the
// device from the menu. SAF-1: the on-device triage runs before any request.

/// Everything a menu request may use. Only [checkIn], [risk] and the phases are sent (PRIV-2); [note] and [stored]
/// stay on the device and only feed the on-device triage. [aiConsent] is the current consent to send that summary:
/// the app gate already requires it, and each request checks it again (as Android does).
@MainActor
struct NutritionContext {
    let checkIn: CheckInValues
    let note: String?
    let stored: DailyCheckIn?
    let risk: RiskFlags
    let currentPhase: CyclePhase?
    let projectedPhases: [CyclePhase]?
    let aiConsent: Bool

    /// SAF-1/SAF-2: the shared triage on today's check-in, its note and the new [message], before any network call.
    func redFlags(message: String?) -> [EmergencyReasonValue] {
        SharedRules.redFlags(checkIn: checkIn, risk: risk, note: note, stored: stored, message: message)
    }
}

/// Today's check-in (or a neutral one), the risk profile and the on-device projection for plan days 1–7.
@MainActor
struct LoadNutritionContext {
    let profiles: any ProfileRepository
    let checkIns: any CheckInRepository
    let clock: any AppClock
    let consents: any ConsentRepository

    func callAsFunction() async throws -> NutritionContext {
        let today = clock.today()
        let record = try await checkIns.get(date: today)
        let profile = try await profiles.get()
        var forecast: CycleForecast?
        if let profile {
            let records = try await checkIns.range(from: today.adding(days: -(SharedRules.lookbackDays - 1)), to: today)
            forecast = SharedRules.forecast(profile: profile, records: records, today: today)
        }
        // Plan day 1 is today: offset 0 of the projection, then the next six days.
        let phases = SharedRules.projectedPhases(forecast)
        return NutritionContext(
            checkIn: record?.checkIn ?? SharedRules.neutralCheckIn,
            note: record?.note,
            stored: record,
            risk: profile?.risk ?? RiskFlags(),
            currentPhase: phases?.first,
            projectedPhases: phases,
            // A failed read counts as no consent: nothing is sent (the same safe side as the movement day).
            aiConsent: SharedRules.isCurrentConsent(try? await consents.get())
        )
    }
}

/// Asks the edge planner for a 7-day menu. The answer is only a proposal: nothing is stored here.
@MainActor
struct RequestNutritionPlan {
    let loadContext: LoadNutritionContext
    let gateway: any AgentGateway

    func callAsFunction(batchCooking: Bool) async throws -> NutritionResult {
        let context = try await loadContext()
        let flags = context.redFlags(message: nil)
        if !flags.isEmpty { return .emergency(flags) }
        guard context.aiConsent else { return .failed(.unavailable) }
        guard let request = SharedRules.planRequest(
            checkIn: context.checkIn,
            risk: context.risk,
            currentPhase: context.currentPhase,
            projectedPhases: context.projectedPhases,
            batchCooking: batchCooking
        ) else { return .failed(.malformed) }
        switch try await gateway.send(request) {
        case let .failure(reason):
            return .failed(reason)
        case let .success(payload):
            guard let response = payload.decode() else { return .failed(.malformed) }
            return SharedRules.planOutcome(response)
        }
    }
}

/// Menu consensus (P5-S3): asks the edge to change one meal of the active plan. A completed answer becomes a
/// proposal only when nothing but the target meal changed; a fallback, or an answer that touches anything else,
/// leaves the active plan exactly as it was.
@MainActor
struct ReplaceMeal {
    let loadContext: LoadNutritionContext
    let gateway: any AgentGateway
    let plans: any NutritionPlanRepository

    func callAsFunction(target: MealTarget, message: String) async throws -> NutritionResult {
        guard let stored = try await plans.getActive(), let active = stored.decode() else { return .unchanged }
        let current = SharedRules.withDeviceGroceryList(active, previous: active.groceryList)
        let context = try await loadContext()
        let flags = context.redFlags(message: message)
        if !flags.isEmpty { return .emergency(flags) }
        guard context.aiConsent else { return .failed(.unavailable) }
        // A blank or overlong message, or a target that no longer exists: nothing to send.
        guard let request = SharedRules.replaceRequest(
            current: current,
            target: target,
            message: message,
            checkIn: context.checkIn,
            risk: context.risk,
            currentPhase: context.currentPhase
        ) else { return .unchanged }
        switch try await gateway.send(request) {
        case let .failure(reason):
            return .failed(reason)
        case let .success(payload):
            guard let response = payload.decode() else { return .failed(.malformed) }
            return SharedRules.replaceOutcome(response, current: current, target: target)
        }
    }
}

struct PlanDecodingError: Error {}

/// HITL: the user chose this plan. It becomes the active plan, with its grocery list rebuilt on the device. For a
/// replacement the lines ticked on the active plan meanwhile win over the proposal's snapshot (the consolidator keeps
/// the first line per item + unit, so the active lines come first); a new week starts from its own list.
/// [lock] is shared with [ToggleGroceryItem]: a tick and an accept never interleave.
@MainActor
struct AcceptPlan {
    let plans: any NutritionPlanRepository
    let lock: SerialLock

    func callAsFunction(_ plan: WeeklyNutritionPlan, replacement: Bool) async throws {
        let proposal = StoredNutritionPlan(plan: plan)
        let plans = self.plans
        try await lock.run { @MainActor in
            let active: StoredNutritionPlan? = replacement ? try await plans.getActive() : nil
            guard let chosen = proposal.decode() else { throw PlanDecodingError() }
            let lines = (active?.decode()?.groceryList ?? []) + chosen.groceryList
            try await plans.saveActive(StoredNutritionPlan(plan: SharedRules.withDeviceGroceryList(chosen, previous: lines)))
        }
    }
}

/// Ticks or unticks one grocery line of the active plan; the list is rebuilt from the menu on every change.
@MainActor
struct ToggleGroceryItem {
    let plans: any NutritionPlanRepository
    let lock: SerialLock

    func callAsFunction(item: String, unit: MeasureUnitValue, checked: Bool) async throws {
        let plans = self.plans
        try await lock.run { @MainActor in
            guard let stored = try await plans.getActive(), let plan = stored.decode() else { return }
            try await plans.saveActive(StoredNutritionPlan(plan: SharedRules.toggling(plan, item: item, unit: unit, checked: checked)))
        }
    }
}

// MARK: - Screen model

enum NutritionWork: Equatable {
    case generating
    case replacing
}

/// The meal sheet: first the meal and "Cambiar este plato", then ([writing]) one message to send.
struct MealEditor: Equatable {
    var target: MealTarget
    var writing = false
    var message = ""
}

@MainActor
@Observable
final class NutritionModel {
    /// Keeps the dialog short; the edge accepts up to 1000 characters.
    static let messageMaxLength = 300

    /// True until the stored plan has been read once.
    private(set) var loading = true
    private(set) var active: MenuPlanView?
    private(set) var proposal: MenuPlanView?
    /// The replaced meal of the proposal, highlighted on screen; `nil` for a new weekly plan.
    private(set) var proposalChanged: MealTarget?
    var batchCooking = false
    private(set) var working: NutritionWork?
    /// The last request failed; the screen offers a retry.
    private(set) var failure: GatewayFailure?
    /// Saving the accepted proposal failed; the proposal stays and "Reintentar" saves it again.
    private(set) var saveFailed = false
    /// A replacement did not happen ("Tu menú sigue igual").
    private(set) var replaceUnchanged = false
    private(set) var editor: MealEditor?
    /// SAF-5: pregnancy, breastfeeding or anticoagulant disclaimers from the local profile, shown with any plan.
    private(set) var disclaimers: [DisclaimerValue] = []

    /// SAF-1: the emergency screen replaces this one.
    @ObservationIgnored var onEmergency: (@MainActor ([EmergencyReasonValue]) -> Void)?

    @ObservationIgnored private var proposalPlan: WeeklyNutritionPlan?
    @ObservationIgnored private var lastRequest: (@MainActor () async -> Void)?
    @ObservationIgnored private let plans: any NutritionPlanRepository
    @ObservationIgnored private let profiles: any ProfileRepository
    @ObservationIgnored private let requestPlan: RequestNutritionPlan
    @ObservationIgnored private let replaceMeal: ReplaceMeal
    @ObservationIgnored private let acceptPlan: AcceptPlan
    @ObservationIgnored private let toggleGrocery: ToggleGroceryItem

    init(dependencies: AppDependencies) {
        let context = LoadNutritionContext(
            profiles: dependencies.profiles,
            checkIns: dependencies.checkIns,
            clock: dependencies.clock,
            consents: dependencies.consents
        )
        plans = dependencies.nutritionPlans
        profiles = dependencies.profiles
        requestPlan = RequestNutritionPlan(loadContext: context, gateway: dependencies.gateway)
        replaceMeal = ReplaceMeal(loadContext: context, gateway: dependencies.gateway, plans: dependencies.nutritionPlans)
        acceptPlan = AcceptPlan(plans: dependencies.nutritionPlans, lock: dependencies.nutritionPlanLock)
        toggleGrocery = ToggleGroceryItem(plans: dependencies.nutritionPlans, lock: dependencies.nutritionPlanLock)
    }

    var canSend: Bool {
        guard let editor else { return false }
        return !SharedRules.isBlankForEdge(editor.message)
    }

    /// Observes the active plan (its list re-derived on every read, SAF-4) and the profile disclaimers.
    func observe() async {
        let planStream = plans.observeActive()
        let profileStream = profiles.observe()
        await withTaskGroup(of: Void.self) { group in
            // Nonisolated children that hop to the main actor per element (Swift 6 rejects a
            // `@MainActor [weak self]` group child).
            group.addTask { [weak self] in
                do {
                    for try await stored in planStream {
                        await self?.receive(active: stored)
                    }
                } catch {
                    await self?.receive(active: nil)
                }
            }
            group.addTask { [weak self] in
                do {
                    for try await profile in profileStream {
                        await self?.receive(profile: profile)
                    }
                } catch {
                    // A failed profile read is treated like an empty profile, the same rule as the request itself.
                    await self?.receive(profile: nil)
                }
            }
        }
    }

    private func receive(profile: UserProfile?) {
        disclaimers = SharedRules.profileDisclaimers(profile?.risk)
    }

    private func receive(active stored: StoredNutritionPlan?) {
        let plan = stored?.decode().map { SharedRules.withDeviceGroceryList($0, previous: $0.groceryList) }
        active = plan.map(SharedRules.planView)
        loading = false
    }

    func generate() async {
        let batch = batchCooking
        await run(.generating, retry: { [weak self] in await self?.generate() }) { [requestPlan] in
            try await requestPlan(batchCooking: batch)
        }
    }

    func accept() async {
        guard let plan = proposalPlan else { return }
        do {
            try await acceptPlan(plan, replacement: proposalChanged != nil)
            clearProposal()
            saveFailed = false
        } catch {
            // Not logged (PRIV-1). A local failure: the proposal stays and retry saves it again. It replaces any
            // earlier network failure, so only one failure card (and one meaning of retry) shows.
            saveFailed = true
            failure = nil
        }
    }

    func discard() {
        clearProposal()
        saveFailed = false
    }

    func retry() async {
        if saveFailed {
            await accept()
        } else {
            await lastRequest?()
        }
    }

    func dismissNotice() {
        replaceUnchanged = false
        failure = nil
        saveFailed = false
    }

    func openMeal(_ target: MealTarget) { editor = MealEditor(target: target) }

    func startReplace() { editor?.writing = true }

    func setMessage(_ message: String) {
        editor?.message = String(message.prefix(Self.messageMaxLength))
    }

    func closeEditor() { editor = nil }

    func sendReplace() async {
        // Checked before closing the editor: while a menu is being generated the message stays where it was written.
        guard working == nil, let editor, canSend else { return }
        self.editor = nil
        await replace(target: editor.target, message: editor.message)
    }

    private func replace(target: MealTarget, message: String) async {
        await run(.replacing, retry: { [weak self] in await self?.replace(target: target, message: message) }) { [replaceMeal] in
            try await replaceMeal(target: target, message: message)
        }
    }

    func setChecked(_ line: GroceryLineView, checked: Bool) async {
        // A failure leaves the stored list unchanged and still shown as it is; nothing to retry.
        try? await toggleGrocery(item: line.item, unit: line.unit, checked: checked)
    }

    private func clearProposal() {
        proposalPlan = nil
        proposal = nil
        proposalChanged = nil
    }

    private func run(_ work: NutritionWork, retry: @escaping @MainActor () async -> Void, call: @MainActor () async throws -> NutritionResult) async {
        guard working == nil else { return }
        lastRequest = retry
        working = work
        failure = nil
        saveFailed = false
        replaceUnchanged = false
        let outcome: NutritionResult
        do {
            outcome = try await call()
        } catch is CancellationError {
            // Leaving the screen cancelled the request: no notice, nothing changed.
            working = nil
            return
        } catch {
            // E.g. storage could not be read. Not logged (PRIV-1); shown as a calm failure with a retry.
            outcome = .failed(.unavailable)
        }
        working = nil
        switch outcome {
        case let .emergency(reasons):
            onEmergency?(reasons)
        case let .proposal(plan, changed):
            proposalPlan = plan
            proposal = SharedRules.planView(plan)
            proposalChanged = changed.map(SharedRules.mealTarget)
        case .unchanged:
            replaceUnchanged = true
        case let .failed(reason):
            failure = reason
        }
    }
}

// MARK: - Copy (Android `NutritionScreen`)

enum NutritionCopy {
    static func failure(_ failure: GatewayFailure) -> String {
        switch failure {
        case .offline: return L10n.string(.nutrition_failure_offline)
        case .timeout: return L10n.string(.nutrition_failure_timeout)
        case .rejected: return L10n.string(.nutrition_failure_rejected)
        case .unavailable, .malformed: return L10n.string(.nutrition_failure_unavailable)
        }
    }

    static func disclaimer(_ disclaimer: DisclaimerValue) -> String? {
        switch disclaimer {
        case .pregnancy: return L10n.string(.nutrition_disclaimer_pregnancy)
        case .breastfeeding: return L10n.string(.nutrition_disclaimer_breastfeeding)
        case .anticoagulants: return L10n.string(.nutrition_disclaimer_anticoagulants)
        case .generalNotMedicalAdvice: return nil
        }
    }

    static func category(_ category: GroceryCategoryValue) -> String {
        switch category {
        case .produce: return L10n.string(.category_produce)
        case .fruit: return L10n.string(.category_fruit)
        case .fish: return L10n.string(.category_fish)
        case .meat: return L10n.string(.category_meat)
        case .eggs: return L10n.string(.category_eggs)
        case .dairy: return L10n.string(.category_dairy)
        case .dairyAlt: return L10n.string(.category_dairy_alt)
        case .legumes: return L10n.string(.category_legumes)
        case .grains: return L10n.string(.category_grains)
        case .nuts: return L10n.string(.category_nuts)
        case .spices: return L10n.string(.category_spices)
        case .pantry: return L10n.string(.category_pantry)
        case .frozen: return L10n.string(.category_frozen)
        case .other: return L10n.string(.category_other)
        }
    }

    /// "300 g", "1,5 cucharadas". Quantities are shown in base units (kg and l are converted); the other units
    /// take their plural word, chosen by the amount (one only for exactly 1).
    static func quantity(_ quantity: Double, _ unit: MeasureUnitValue) -> String {
        let amount = quantity * unit.toBaseFactor
        let number = L10n.number(amount)
        let count = amount == 1 ? 1 : 2
        switch unit.baseUnit {
        case .g, .kg: return L10n.format(.unit_g, number)
        case .ml, .l: return L10n.format(.unit_ml, number)
        case .unit: return L10n.format(.unit_unit, number, count)
        case .tbsp: return L10n.format(.unit_tbsp, number, count)
        case .tsp: return L10n.format(.unit_tsp, number, count)
        case .clove: return L10n.format(.unit_clove, number, count)
        case .bunch: return L10n.format(.unit_bunch, number, count)
        case .pinch: return L10n.format(.unit_pinch, number, count)
        }
    }

    /// The digestive-tolerance tags of a meal as words, in Android's order; [free] picks the check glyph (absent or
    /// low) instead of the dot (present). Informational: they never block a meal.
    static func tags(_ tags: DigestiveTagsView) -> [(text: String, free: Bool)] {
        [
            (L10n.string(tags.gluten ? .tag_gluten_yes : .tag_gluten_no), !tags.gluten),
            (L10n.string(tags.dairyCasein ? .tag_dairy_yes : .tag_dairy_no), !tags.dairyCasein),
            (L10n.string(level(tags.histamine, low: .tag_histamine_low, medium: .tag_histamine_medium, high: .tag_histamine_high)), tags.histamine == .low),
            (L10n.string(tags.legumesLectins ? .tag_legumes_yes : .tag_legumes_no), !tags.legumesLectins),
            (L10n.string(level(tags.fodmap, low: .tag_fodmap_low, medium: .tag_fodmap_medium, high: .tag_fodmap_high)), tags.fodmap == .low),
        ]
    }

    private static func level(_ level: DigestiveLevelValue, low: L10nKey, medium: L10nKey, high: L10nKey) -> L10nKey {
        switch level {
        case .low: return low
        case .medium: return medium
        case .high: return high
        }
    }
}
