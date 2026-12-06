@testable import AyudaEndo
import XCTest

/// Menu consensus (P5-S3, Android `NutritionViewModelTest`): a replacement is a proposal only when nothing but the
/// target meal changed; the grocery list is always rebuilt on the device (WEL-3).
@MainActor
final class NutritionFlowTests: XCTestCase {
    private static let tags = #"{"gluten":false,"dairy_casein":false,"histamine":"LOW","legumes_lectins":false,"fodmap":"LOW"}"#
    private static let audit = #"{"status":"APPROVED","contract_violations":[],"safety_violations":[],"atomic_parity_verified":true}"#

    private static func meal(_ name: String, ingredient: String, quantity: Double, unit: String, category: String) -> String {
        #"{"name":""# + name + #"","ingredients":[{"name":""# + ingredient + #"","quantity":"# + String(quantity)
            + #","unit":""# + unit + #"","category":""# + category + #""}],"microbiota_tags":["fibra"],"digestive_tags":"# + tags + "}"
    }

    private static let pumpkin = meal("Crema de calabaza", ingredient: "Calabaza", quantity: 500, unit: "g", category: "PRODUCE")
    private static let oats = meal("Gachas de avena", ingredient: "Copos de avena", quantity: 50, unit: "g", category: "GRAINS")
    private static let omelette = meal("Tortilla de espinacas", ingredient: "Huevo", quantity: 2, unit: "unit", category: "EGGS")
    private static let rice = meal("Arroz con verduras", ingredient: "Arroz integral", quantity: 70, unit: "g", category: "GRAINS")

    /// One enabled day; the server list is never trusted (WEL-3), so it is left empty.
    private static func plan(_ meals: [String]) -> String {
        #"{"days":[{"day_index":1,"enabled":true,"meals":["# + meals.joined(separator: ",")
            + #"]}],"grocery_list":[],"seasonality_notes":["La calabaza está en temporada en otoño."]}"#
    }

    private static func completedReplace(_ plan: String) -> String {
        #"{"outcome":"COMPLETED","request_type":"NUTRITION_REPLACE","wellness_notice":"WELLNESS_V1","result":"# + plan
            + #","audit":"# + audit + #","provider":"gemini","model":"gemini-3-flash"}"#
    }

    private func activeApp() throws -> FakeApp {
        let app = FakeApp()
        let stored = try XCTUnwrap(StoredNutritionPlan(validating: Self.plan([Self.pumpkin, Self.oats])))
        app.plans.store.set(stored)
        app.consents.store.set(ConsentRecord(version: SharedRules.consentVersion, acceptedAt: app.clock.now()))
        return app
    }

    private func replaceFirstMeal(_ model: NutritionModel) async {
        model.openMeal(MealTarget(dayIndex: 1, mealIndex: 0))
        model.startReplace()
        model.setMessage("sin calabaza, por favor")
        XCTAssertTrue(model.canSend)
        await model.sendReplace()
    }

    func testReplacingOnlyTheTargetMealIsAProposalAndAcceptRebuildsTheList() async throws {
        let app = try activeApp()
        let original = app.plans.store.current
        app.gateway.answer(.nutritionReplace, json: Self.completedReplace(Self.plan([Self.omelette, Self.oats])))
        XCTAssertNotNil(AgentResponsePayload(kind: .nutritionReplace, json: Self.completedReplace(Self.plan([Self.omelette, Self.oats]))).decode())
        let model = NutritionModel(dependencies: app.dependencies)
        let observing = Task { await model.observe() }
        defer { observing.cancel() }
        await waitUntil("active plan") { model.active != nil }

        await replaceFirstMeal(model)

        XCTAssertEqual(app.gateway.requests.current.count, 1)
        XCTAssertEqual(app.gateway.requests.current.first?.kind, .nutritionReplace)
        XCTAssertEqual(model.proposalChanged, MealTarget(dayIndex: 1, mealIndex: 0))
        XCTAssertEqual(model.proposal?.meal(dayIndex: 1, mealIndex: 0)?.name, "Tortilla de espinacas")
        XCTAssertEqual(model.proposal?.meal(dayIndex: 1, mealIndex: 1)?.name, "Gachas de avena")
        XCTAssertFalse(model.replaceUnchanged)
        XCTAssertEqual(app.plans.store.current, original, "a proposal is never stored before the user accepts it (HITL)")

        await model.accept()
        XCTAssertNil(model.proposal)
        await waitUntil("accepted plan") { model.active?.meal(dayIndex: 1, mealIndex: 0)?.name == "Tortilla de espinacas" }
        // WEL-3: the list is the device's, derived from the new menu only.
        let names = model.active?.grocery.map { $0.displayName.lowercased() } ?? []
        XCTAssertTrue(names.contains { $0.contains("huevo") }, "\(names)")
        XCTAssertTrue(names.contains { $0.contains("avena") }, "\(names)")
        XCTAssertFalse(names.contains { $0.contains("calabaza") }, "\(names)")
    }

    func testAnAnswerThatTouchesAnotherMealLeavesTheMenuUnchanged() async throws {
        let app = try activeApp()
        let original = app.plans.store.current
        // The target changed, but so did meal 2: not trusted.
        app.gateway.answer(.nutritionReplace, json: Self.completedReplace(Self.plan([Self.omelette, Self.rice])))
        XCTAssertNotNil(AgentResponsePayload(kind: .nutritionReplace, json: Self.completedReplace(Self.plan([Self.omelette, Self.rice]))).decode())
        let model = NutritionModel(dependencies: app.dependencies)
        let observing = Task { await model.observe() }
        defer { observing.cancel() }
        await waitUntil("active plan") { model.active != nil }

        await replaceFirstMeal(model)

        XCTAssertNil(model.proposal)
        XCTAssertTrue(model.replaceUnchanged)
        XCTAssertEqual(app.plans.store.current, original)
        XCTAssertEqual(model.active?.meal(dayIndex: 1, mealIndex: 0)?.name, "Crema de calabaza")
    }

    func testAnUnchangedTargetIsNotAProposalEither() async throws {
        let app = try activeApp()
        app.gateway.answer(.nutritionReplace, json: Self.completedReplace(Self.plan([Self.pumpkin, Self.oats])))
        let model = NutritionModel(dependencies: app.dependencies)
        await replaceFirstMeal(model)
        XCTAssertNil(model.proposal)
        XCTAssertTrue(model.replaceUnchanged)
    }

    func testWithoutTheCurrentConsentNothingIsSent() async throws {
        let app = try activeApp()
        app.consents.store.set(nil)
        let model = NutritionModel(dependencies: app.dependencies)
        let observing = Task { await model.observe() }
        defer { observing.cancel() }
        await waitUntil("active plan") { model.active != nil }
        await replaceFirstMeal(model)
        await model.generate()

        XCTAssertTrue(app.gateway.requests.current.isEmpty, "no summary leaves the device without the current consent")
        XCTAssertEqual(model.failure, .unavailable)
        XCTAssertNil(model.proposal)
    }

    /// M6: a stored v4 consent sends nothing until v5 is accepted.
    func testAVersion4ConsentSendsNothingUntilVersion5IsAccepted() async throws {
        let app = try activeApp()
        app.consents.store.set(ConsentRecord(version: 4, acceptedAt: app.clock.now()))
        let model = NutritionModel(dependencies: app.dependencies)
        let observing = Task { await model.observe() }
        defer { observing.cancel() }
        await waitUntil("active plan") { model.active != nil }
        await model.generate()

        XCTAssertTrue(app.gateway.requests.current.isEmpty, "nothing leaves the device with a v4 consent")
        XCTAssertEqual(model.failure, .unavailable)

        app.consents.store.set(ConsentRecord(version: 5, acceptedAt: app.clock.now()))
        await model.generate()
        XCTAssertEqual(app.gateway.requests.current.count, 1)
    }

    /// WEL-1: the message is never evaluated on the device; a worrying one is sent like any other.
    func testAWorryingMessageIsSentLikeAnyOther() async throws {
        let app = try activeApp()
        app.gateway.answer(.nutritionReplace, json: Self.completedReplace(Self.plan([Self.omelette, Self.oats])))
        let model = NutritionModel(dependencies: app.dependencies)
        let observing = Task { await model.observe() }
        defer { observing.cancel() }
        await waitUntil("active plan") { model.active != nil }
        model.openMeal(MealTarget(dayIndex: 1, mealIndex: 0))
        model.startReplace()
        model.setMessage("me he desmayado y tengo fiebre")
        await model.sendReplace()

        XCTAssertEqual(app.gateway.requests.current.count, 1)
        XCTAssertEqual(app.gateway.requests.current.first?.kind, .nutritionReplace)
        XCTAssertEqual(model.proposal?.meal(dayIndex: 1, mealIndex: 0)?.name, "Tortilla de espinacas")
    }

    /// The same meal with its `slot` set on the wire (S9).
    private static func slotted(_ meal: String, _ slot: String) -> String {
        String(meal.dropLast()) + #","slot":""# + slot + #""}"#
    }

    func testSlottedMealsKeepTheirSlotAndOldPlansHaveNone() async throws {
        let app = FakeApp()
        let slottedPlan = Self.plan([Self.slotted(Self.oats, "BREAKFAST"), Self.slotted(Self.pumpkin, "LUNCH"), Self.slotted(Self.rice, "DINNER"), Self.omelette])
        let stored = try XCTUnwrap(StoredNutritionPlan(validating: slottedPlan))
        app.plans.store.set(stored)
        app.consents.store.set(ConsentRecord(version: SharedRules.consentVersion, acceptedAt: app.clock.now()))
        let model = NutritionModel(dependencies: app.dependencies)
        let observing = Task { await model.observe() }
        defer { observing.cancel() }
        await waitUntil("active plan") { model.active != nil }

        let meals = try XCTUnwrap(model.active?.days.first?.meals)
        XCTAssertEqual(meals.map(\.slot), [.breakfast, .lunch, .dinner, nil])
        XCTAssertEqual(
            [MealSlotValue.breakfast, .lunch, .dinner].map { L10n.string(NutritionCopy.slotKey($0)) },
            ["Desayuno", "Comida", "Cena"]
        )
    }

    func testABlankMessageCannotBeSent() throws {
        let app = try activeApp()
        let model = NutritionModel(dependencies: app.dependencies)
        model.openMeal(MealTarget(dayIndex: 1, mealIndex: 0))
        model.startReplace()
        model.setMessage("   ")
        XCTAssertFalse(model.canSend)
    }
}
