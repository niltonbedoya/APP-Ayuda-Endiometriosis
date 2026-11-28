package com.ayudaendo.shared.nutrition

import com.ayudaendo.shared.cycle.CycleForecast
import com.ayudaendo.shared.gateway.GatewayFailure
import com.ayudaendo.shared.model.AgentArtifact
import com.ayudaendo.shared.model.AgentRequest
import com.ayudaendo.shared.model.AgentRequestType
import com.ayudaendo.shared.model.AgentResponse
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.CyclePhase
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.GroceryItem
import com.ayudaendo.shared.model.ReplaceTarget
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.WeeklyNutritionPlan
import com.ayudaendo.shared.model.nutritionReplaceRequest

/**
 * SAF-4: the grocery list is always rebuilt on the device from the enabled days. `checked` is carried over from
 * [previous] by item + unit; whatever list the plan carried (e.g. the server's) is discarded.
 */
fun WeeklyNutritionPlan.withDeviceGroceryList(previous: List<GroceryItem> = emptyList()): WeeklyNutritionPlan =
    copy(groceryList = GroceryConsolidator.consolidate(days, previous))

/** What a menu request ended in, the same on both apps. */
sealed interface NutritionOutcome {
    /** SAF-1: a red flag was found on the device (nothing was sent) or by the edge triage. */
    data class Emergency(val reasons: List<EmergencyReason>) : NutritionOutcome

    /** A plan to review (HITL). [changed] is the replaced meal, or null for a new weekly plan. */
    data class Proposal(val plan: WeeklyNutritionPlan, val changed: ReplaceTarget?) : NutritionOutcome

    /** The replacement did not happen; the active plan stays exactly as it was. */
    data object Unchanged : NutritionOutcome

    /** No answer could be used; the screen offers a retry. */
    data class Failed(val reason: GatewayFailure) : NutritionOutcome
}

/**
 * The pure part of the menu flow (P5): which phases a plan request sends, the replace request, and how an edge
 * envelope becomes a [NutritionOutcome]. A transport failure is always `NutritionOutcome.Failed(reason)`.
 */
object NutritionRules {
    /** Days in a weekly plan; plan day 1 is today. */
    const val PLAN_DAYS: Int = 7

    /** The on-device projection for plan days 1–7 (offset 0 is today), or `null` without a forecast. */
    fun projectedPhases(forecast: CycleForecast?): List<CyclePhase>? =
        forecast?.let { listOf(it.today) + it.projection }?.take(PLAN_DAYS)?.map { it.phase }

    /**
     * The `NUTRITION_REPLACE` request for [target] with the trimmed [message], or `null` when there is nothing to
     * send: a blank or overlong message, or a target that no longer exists. Never throws.
     */
    fun replaceRequest(
        current: WeeklyNutritionPlan,
        target: ReplaceTarget,
        message: String,
        checkIn: CheckIn,
        risk: RiskProfile,
        currentPhase: CyclePhase?,
    ): AgentRequest? = try {
        nutritionReplaceRequest(current, target.dayIndex, target.mealIndex, message.trim(), checkIn, risk, currentPhase)
    } catch (_: IllegalArgumentException) {
        null
    }

    /**
     * A `NUTRITION_PLAN` envelope: only a completed, non-empty plan answered as `NUTRITION_PLAN` is a proposal, with
     * its list rebuilt here. A completed answer of another request type is malformed, like in [replaceOutcome].
     */
    fun planOutcome(response: AgentResponse): NutritionOutcome = when (response) {
        is AgentResponse.EmergencyRedirect -> NutritionOutcome.Emergency(response.safety.emergencyReasons)
        is AgentResponse.Fallback -> NutritionOutcome.Failed(GatewayFailure.UNAVAILABLE)
        is AgentResponse.Completed -> {
            val plan = (response.result as? AgentArtifact.NutritionPlan)?.plan
            if (response.requestType != AgentRequestType.NUTRITION_PLAN || plan == null || plan.days.isEmpty()) {
                NutritionOutcome.Failed(GatewayFailure.MALFORMED)
            } else {
                NutritionOutcome.Proposal(plan.withDeviceGroceryList(), changed = null)
            }
        }
    }

    /**
     * Menu consensus (P5-S3): a completed `NUTRITION_REPLACE` answer becomes a proposal only when nothing but
     * [target] changed in [current]; the proposal keeps [current]'s ticks. A fallback, or an answer that touches
     * anything else, is [NutritionOutcome.Unchanged].
     */
    fun replaceOutcome(response: AgentResponse, current: WeeklyNutritionPlan, target: ReplaceTarget): NutritionOutcome = when (response) {
        is AgentResponse.EmergencyRedirect -> NutritionOutcome.Emergency(response.safety.emergencyReasons)
        is AgentResponse.Fallback -> NutritionOutcome.Unchanged
        is AgentResponse.Completed -> {
            val candidate = (response.result as? AgentArtifact.NutritionPlan)?.plan
            if (response.requestType == AgentRequestType.NUTRITION_REPLACE && candidate != null && onlyTargetChanged(current, candidate, target)) {
                NutritionOutcome.Proposal(candidate.withDeviceGroceryList(current.groceryList), target)
            } else {
                NutritionOutcome.Unchanged
            }
        }
    }

    /**
     * The same rule the edge auditor applies, checked again on the device: only [target] may differ, and it must.
     * The seasonality notes are part of the plan too, so a candidate that rewrites them is not trusted either.
     */
    fun onlyTargetChanged(current: WeeklyNutritionPlan, candidate: WeeklyNutritionPlan, target: ReplaceTarget): Boolean {
        if (current.days.size != candidate.days.size || current.seasonalityNotes != candidate.seasonalityNotes) return false
        val sameShape = current.days.zip(candidate.days).all { (before, after) ->
            before.dayIndex == after.dayIndex &&
                before.enabled == after.enabled &&
                before.batchCookingFlag == after.batchCookingFlag &&
                before.meals.size == after.meals.size &&
                before.meals.indices.all { m ->
                    (before.dayIndex == target.dayIndex && m == target.mealIndex) || before.meals[m] == after.meals[m]
                }
        }
        return sameShape && current.mealAt(target.dayIndex, target.mealIndex) != candidate.mealAt(target.dayIndex, target.mealIndex)
    }
}
