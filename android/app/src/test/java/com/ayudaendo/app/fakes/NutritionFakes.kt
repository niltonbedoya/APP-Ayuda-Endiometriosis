package com.ayudaendo.app.fakes

import com.ayudaendo.app.domain.port.AgentGateway
import com.ayudaendo.app.domain.port.GatewayFailure
import com.ayudaendo.app.domain.port.GatewayResult
import com.ayudaendo.app.domain.port.NutritionPlanRepository
import com.ayudaendo.shared.model.AgentArtifact
import com.ayudaendo.shared.model.AgentRequest
import com.ayudaendo.shared.model.AgentRequestType
import com.ayudaendo.shared.model.AgentResponse
import com.ayudaendo.shared.model.AlertLevel
import com.ayudaendo.shared.model.AuditStatus
import com.ayudaendo.shared.model.AuditSummary
import com.ayudaendo.shared.model.DigestiveLevel
import com.ayudaendo.shared.model.DigestiveTags
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.GroceryCategory
import com.ayudaendo.shared.model.GroceryItem
import com.ayudaendo.shared.model.Ingredient
import com.ayudaendo.shared.model.Meal
import com.ayudaendo.shared.model.MeasureUnit
import com.ayudaendo.shared.model.MenuDay
import com.ayudaendo.shared.model.Notice
import com.ayudaendo.shared.model.NoticeCode
import com.ayudaendo.shared.model.SafetyEvaluation
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.WeeklyNutritionPlan
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** Synthetic fixtures only (CLAUDE.md §6): no real health data. */
val SAFE_EVALUATION = SafetyEvaluation(SafetyStatus.SAFE, AlertLevel.INFO, emptyList(), emptyList(), listOf(Disclaimer.GENERAL_NOT_MEDICAL_ADVICE))

private val CALM_TAGS = DigestiveTags(gluten = false, dairyCasein = false, histamine = DigestiveLevel.LOW, legumesLectins = false, fodmap = DigestiveLevel.LOW)

fun meal(name: String, vararg ingredients: Ingredient, tags: DigestiveTags = CALM_TAGS): Meal =
    Meal(name = name, ingredients = ingredients.toList(), microbiotaTags = listOf("fibra"), digestiveTags = tags)

fun ingredient(name: String, quantity: Double, unit: MeasureUnit = MeasureUnit.G, category: GroceryCategory = GroceryCategory.PRODUCE) =
    Ingredient(name, quantity, unit, category)

/** Seven days of three meals; ingredients repeat across days so the grocery list consolidates. */
fun samplePlan(days: Int = 7): WeeklyNutritionPlan = WeeklyNutritionPlan(
    days = (1..days).map { day ->
        MenuDay(
            dayIndex = day,
            enabled = true,
            meals = listOf(
                meal("Gachas de avena con pera", ingredient("Copos de avena", 50.0, category = GroceryCategory.GRAINS), ingredient("Pera", 1.0, MeasureUnit.UNIT, GroceryCategory.FRUIT)),
                meal(
                    "Salmón al horno con calabacín y arroz integral",
                    ingredient("Salmón", 150.0, category = GroceryCategory.FISH),
                    ingredient("Calabacín", 200.0),
                    ingredient("Arroz integral", 0.07, MeasureUnit.KG, GroceryCategory.GRAINS),
                    tags = CALM_TAGS.copy(histamine = DigestiveLevel.MEDIUM),
                ),
                meal(
                    "Crema de calabaza con lentejas rojas",
                    ingredient("Calabaza", 250.0),
                    ingredient("Lentejas rojas", 60.0, category = GroceryCategory.LEGUMES),
                    ingredient("Aceite de oliva virgen extra", 1.0, MeasureUnit.TBSP, GroceryCategory.PANTRY),
                    tags = CALM_TAGS.copy(legumesLectins = true, fodmap = DigestiveLevel.MEDIUM),
                ),
            ),
            batchCookingFlag = if (day == 1) true else null,
        )
    },
    // What a server might send: never trusted, never shown (SAF-4).
    groceryList = listOf(GroceryItem("chocolate", "Chocolate", 1000.0, MeasureUnit.G, GroceryCategory.OTHER, checked = true, sources = listOf("Nada"))),
    seasonalityNotes = listOf("La calabaza y la pera están en temporada en otoño."),
)

/** [plan] with meal [mealIndex] of day [dayIndex] replaced by [replacement]. */
fun WeeklyNutritionPlan.replacing(dayIndex: Int, mealIndex: Int, replacement: Meal): WeeklyNutritionPlan = copy(
    days = days.map { day ->
        if (day.dayIndex != dayIndex) day else day.copy(meals = day.meals.mapIndexed { i, m -> if (i == mealIndex) replacement else m })
    },
)

val DAIRY_FREE_MEAL = meal(
    "Tortilla de espinacas con patata",
    ingredient("Huevo", 2.0, MeasureUnit.UNIT, GroceryCategory.EGGS),
    ingredient("Espinacas", 100.0),
    ingredient("Patata", 150.0),
)

fun completed(type: AgentRequestType, plan: WeeklyNutritionPlan) = AgentResponse.Completed(
    requestType = type,
    safety = SAFE_EVALUATION,
    result = AgentArtifact.NutritionPlan(plan),
    audit = AuditSummary(AuditStatus.APPROVED, emptyList(), emptyList(), atomicParityVerified = true),
    provider = "gemini",
    model = "test-model",
)

fun planFallback() = AgentResponse.Fallback(
    requestType = AgentRequestType.NUTRITION_PLAN,
    safety = SAFE_EVALUATION,
    notice = Notice(NoticeCode.PROVIDER_UNAVAILABLE, "Texto del servidor que nunca se muestra."),
)

fun replaceFallback(current: WeeklyNutritionPlan) = AgentResponse.Fallback(
    requestType = AgentRequestType.NUTRITION_REPLACE,
    safety = SAFE_EVALUATION,
    notice = Notice(NoticeCode.AUDIT_REJECTED, "Texto del servidor que nunca se muestra."),
    result = AgentArtifact.NutritionPlan(current),
)

fun edgeEmergency(type: AgentRequestType, reasons: List<EmergencyReason>) = AgentResponse.EmergencyRedirect(
    requestType = type,
    safety = SafetyEvaluation(SafetyStatus.EMERGENCY_REDIRECT, AlertLevel.CRITICAL, reasons, emptyList(), listOf(Disclaimer.GENERAL_NOT_MEDICAL_ADVICE)),
    notice = Notice(NoticeCode.EMERGENCY_REDIRECT, "Llama al 112."),
)

/** Records every request; answers with [respond]. With [gate] set, a call stays in flight until it completes. */
class FakeAgentGateway(var respond: (AgentRequest) -> GatewayResult = { GatewayResult.Failure(GatewayFailure.OFFLINE) }) : AgentGateway {
    val requests = mutableListOf<AgentRequest>()
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun send(request: AgentRequest): GatewayResult {
        requests += request
        gate?.await()
        return respond(request)
    }

    fun answer(response: AgentResponse) {
        respond = { GatewayResult.Success(response) }
    }

    fun fail(reason: GatewayFailure) {
        respond = { GatewayResult.Failure(reason) }
    }
}

class FakeNutritionPlanRepository(initial: WeeklyNutritionPlan? = null) : NutritionPlanRepository {
    val active = MutableStateFlow(initial)
    var saves = 0
        private set

    override fun observeActive(): Flow<WeeklyNutritionPlan?> = active

    override suspend fun getActive(): WeeklyNutritionPlan? = active.value

    /** When set, [saveActive] throws it and stores nothing. */
    var failSave: Exception? = null

    /** When set, [saveActive] waits for it before storing (a slow write, to interleave callers deterministically). */
    var saveGate: CompletableDeferred<Unit>? = null

    override suspend fun saveActive(plan: WeeklyNutritionPlan) {
        failSave?.let { throw it }
        saveGate?.await()
        saves++
        active.value = plan
    }
}
