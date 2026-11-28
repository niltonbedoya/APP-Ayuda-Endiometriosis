package com.ayudaendo.shared.model

import com.ayudaendo.shared.text.isBlankAfterEdgeSanitizing
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What the app asks the edge for; each type maps to one specialist and one output contract.
 * `NUTRITION_REPLACE` swaps one meal of the active plan (menu consensus).
 */
@Serializable
enum class AgentRequestType { NUTRITION_PLAN, NUTRITION_REPLACE, WORKOUT_PLAN, SUPPLEMENT_INFO }

/**
 * The meal a `NUTRITION_REPLACE` request asks to change: [dayIndex] is the plan day's own `day_index` (not its
 * position) and [mealIndex] the 0-based position in that day's meals.
 */
@Serializable
data class ReplaceTarget(
    @SerialName("day_index") val dayIndex: Int,
    @SerialName("meal_index") val mealIndex: Int,
) {
    init {
        require(dayIndex in DAY_INDEX_RANGE) { "replace_target.day_index must be in $DAY_INDEX_RANGE, was $dayIndex" }
        require(mealIndex >= 0) { "replace_target.meal_index must be >= 0, was $mealIndex" }
    }

    companion object {
        val DAY_INDEX_RANGE: IntRange = WeeklyNutritionPlan.DAY_INDEX_RANGE
    }
}

/**
 * Body of `POST /v1/agent` (`edge/src/core/contracts/agent-request.ts`, PRIV-2: the minimum de-identified payload).
 * The edge schema is strict, so every cross-field rule is checked here, including on decode. Encode with
 * [AgentJson.json]: absent optionals are omitted while the required `checkin.pain_onset: null` is kept.
 * Prefer [nutritionPlanRequest] and [nutritionReplaceRequest] for the nutrition flows and [workoutPlanRequest]
 * for the workout flow.
 */
@Serializable
data class AgentRequest(
    @SerialName("type") val type: AgentRequestType,
    @SerialName("checkin") val checkIn: CheckIn,
    @SerialName("profile") val profile: RiskProfile? = null,
    @SerialName("current_phase") val currentPhase: CyclePhase? = null,
    @SerialName("message") val message: String? = null,
    @SerialName("projected_phases") val projectedPhases: List<CyclePhase>? = null,
    @SerialName("batch_cooking") val batchCooking: Boolean? = null,
    @SerialName("current_plan") val currentPlan: WeeklyNutritionPlan? = null,
    @SerialName("replace_target") val replaceTarget: ReplaceTarget? = null,
) {
    init {
        message?.let { require(it.length <= MAX_MESSAGE_CHARS) { "message must be at most $MAX_MESSAGE_CHARS UTF-16 code units, was ${it.length}" } }

        if (projectedPhases != null) {
            require(type == AgentRequestType.NUTRITION_PLAN) { "projected_phases is only allowed for NUTRITION_PLAN, type was $type" }
            require(projectedPhases.size in PROJECTED_PHASES_RANGE) {
                "projected_phases must have $PROJECTED_PHASES_RANGE entries, had ${projectedPhases.size}"
            }
        }
        if (batchCooking != null) {
            require(type == AgentRequestType.NUTRITION_PLAN) { "batch_cooking is only allowed for NUTRITION_PLAN, type was $type" }
        }

        if (type == AgentRequestType.NUTRITION_REPLACE) {
            val plan = requireNotNull(currentPlan) { "current_plan is required for NUTRITION_REPLACE" }
            val target = requireNotNull(replaceTarget) { "replace_target is required for NUTRITION_REPLACE" }
            val text = requireNotNull(message) { "message is required for NUTRITION_REPLACE" }
            require(!text.isBlankAfterEdgeSanitizing()) { "message must not be blank for NUTRITION_REPLACE" }
            val days = plan.days.count { it.dayIndex == target.dayIndex }
            require(days == 1) { "replace_target.day_index must match exactly one day of current_plan, day_index=${target.dayIndex} matched $days" }
            requireNotNull(plan.mealAt(target.dayIndex, target.mealIndex)) {
                "replace_target.meal_index must point at an existing meal of that day, was day_index=${target.dayIndex} meal_index=${target.mealIndex}"
            }
        } else {
            require(currentPlan == null) { "current_plan is only allowed for NUTRITION_REPLACE, type was $type" }
            require(replaceTarget == null) { "replace_target is only allowed for NUTRITION_REPLACE, type was $type" }
        }
    }

    companion object {
        /** Longest free-text message the gateway accepts, in UTF-16 code units (`String.length`). */
        const val MAX_MESSAGE_CHARS: Int = 1000

        /** Allowed number of projected phases: one per planned day, day 1 first, so at most one week. */
        val PROJECTED_PHASES_RANGE: IntRange = 1..WeeklyNutritionPlan.MAX_DAYS
    }
}

/**
 * A `NUTRITION_PLAN` request, optionally with batch cooking. Without [projectedPhases] the edge plans
 * [WeeklyNutritionPlan.MAX_DAYS] days; with them it plans one day per phase (1 to [WeeklyNutritionPlan.MAX_DAYS],
 * index 0 is day 1).
 */
fun nutritionPlanRequest(
    checkIn: CheckIn,
    projectedPhases: List<CyclePhase>? = null,
    batchCooking: Boolean? = null,
    profile: RiskProfile? = null,
    currentPhase: CyclePhase? = null,
    message: String? = null,
): AgentRequest = AgentRequest(
    type = AgentRequestType.NUTRITION_PLAN,
    checkIn = checkIn,
    profile = profile,
    currentPhase = currentPhase,
    message = message,
    projectedPhases = projectedPhases,
    batchCooking = batchCooking,
)

/**
 * A `WORKOUT_PLAN` request (Phase 6): only today's [checkIn], plus the three risk flags of [profile], the
 * [currentPhase] and an optional [message]. Nothing else leaves the device (PRIV-2).
 */
fun workoutPlanRequest(
    checkIn: CheckIn,
    profile: RiskProfile? = null,
    currentPhase: CyclePhase? = null,
    message: String? = null,
): AgentRequest = AgentRequest(
    type = AgentRequestType.WORKOUT_PLAN,
    checkIn = checkIn,
    profile = profile,
    currentPhase = currentPhase,
    message = message,
)

/** A `NUTRITION_REPLACE` request: change meal [mealIndex] of day [dayIndex] in [currentPlan] as [message] asks. */
fun nutritionReplaceRequest(
    currentPlan: WeeklyNutritionPlan,
    dayIndex: Int,
    mealIndex: Int,
    message: String,
    checkIn: CheckIn,
    profile: RiskProfile? = null,
    currentPhase: CyclePhase? = null,
): AgentRequest = AgentRequest(
    type = AgentRequestType.NUTRITION_REPLACE,
    checkIn = checkIn,
    profile = profile,
    currentPhase = currentPhase,
    message = message,
    currentPlan = currentPlan,
    replaceTarget = ReplaceTarget(dayIndex, mealIndex),
)

/**
 * JSON settings for the `/v1/agent` wire. `explicitNulls` stays on because the strict edge schema requires the
 * `checkin.pain_onset` key even when it is null; optional fields are omitted because they default to null and
 * defaults are not encoded. Unknown keys are ignored so newer edge responses keep decoding.
 */
object AgentJson {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = true
    }
}
