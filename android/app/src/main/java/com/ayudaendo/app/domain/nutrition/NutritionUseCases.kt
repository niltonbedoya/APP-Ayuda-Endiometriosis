package com.ayudaendo.app.domain.nutrition

import com.ayudaendo.app.domain.cycle.ObserveCycleForecastUseCase
import com.ayudaendo.app.domain.port.AgentGateway
import com.ayudaendo.app.domain.port.CheckInRepository
import com.ayudaendo.app.domain.port.GatewayFailure
import com.ayudaendo.app.domain.port.GatewayResult
import com.ayudaendo.app.domain.port.NutritionPlanRepository
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.shared.model.AgentArtifact
import com.ayudaendo.shared.model.AgentRequestType
import com.ayudaendo.shared.model.AgentResponse
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.CyclePhase
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.GroceryItem
import com.ayudaendo.shared.model.MeasureUnit
import com.ayudaendo.shared.model.ReplaceTarget
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.WeeklyNutritionPlan
import com.ayudaendo.shared.model.nutritionPlanRequest
import com.ayudaendo.shared.model.nutritionReplaceRequest
import com.ayudaendo.shared.nutrition.GroceryConsolidator
import com.ayudaendo.shared.triage.Triage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.LocalDate

/**
 * Everything a menu request may use. Only [checkIn], [risk], [currentPhase] and [projectedPhases] are sent
 * (PRIV-2); [note] and [storedEmergency] stay on the device and only feed the on-device triage.
 */
data class NutritionContext(
    val checkIn: CheckIn,
    val note: String?,
    val storedEmergency: List<EmergencyReason>,
    val risk: RiskProfile,
    val currentPhase: CyclePhase?,
    val projectedPhases: List<CyclePhase>?,
)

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
 * SAF-4: the grocery list is always rebuilt on the device from the enabled days. `checked` is carried over from
 * [previous] by item + unit; whatever list the plan carried (e.g. the server's) is discarded.
 */
fun WeeklyNutritionPlan.withDeviceGroceryList(previous: List<GroceryItem> = emptyList()): WeeklyNutritionPlan =
    copy(groceryList = GroceryConsolidator.consolidate(days, previous))

/** Today's check-in (or a neutral one), the risk profile and the on-device cycle projection for plan days 1–7. */
class LoadNutritionContextUseCase(
    private val profiles: ProfileRepository,
    private val checkIns: CheckInRepository,
    private val observeForecast: ObserveCycleForecastUseCase,
    private val clock: Clock,
) {
    suspend operator fun invoke(): NutritionContext {
        val today = LocalDate.now(clock)
        val record = checkIns.observe(today).first()
        // Plan day 1 is today: offset 0 of the projection, then the next six days.
        val days = observeForecast(today).first()?.let { listOf(it.today) + it.projection }?.take(PLAN_DAYS)
        return NutritionContext(
            checkIn = record?.checkIn ?: NEUTRAL_CHECK_IN,
            note = record?.note,
            storedEmergency = if (record?.safetyStatus == SafetyStatus.EMERGENCY_REDIRECT) record.emergencyReasons else emptyList(),
            risk = riskOrDefault(),
            currentPhase = days?.first()?.phase,
            projectedPhases = days?.map { it.phase },
        )
    }

    /** The profile only adds disclaimers; a failed read must never block triage (same rule as the check-in). */
    private suspend fun riskOrDefault(): RiskProfile = try {
        profiles.get()?.risk ?: RiskProfile()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        RiskProfile()
    }

    companion object {
        const val PLAN_DAYS: Int = 7

        /** Sent when there is no check-in today: no pain, middle energy, no bloating, no bleeding, no symptoms. */
        val NEUTRAL_CHECK_IN: CheckIn = CheckIn(
            painScore = 0,
            painOnset = null,
            energy = 3,
            bloating = 0,
            bleedingLevel = BleedingLevel.NONE,
            symptoms = emptySet(),
        )
    }
}

/**
 * SAF-1/SAF-2: the shared deterministic triage on today's check-in, its note and the new [message], all on the
 * device and before any network call. A check-in already stored as an emergency stays one.
 */
private fun NutritionContext.redFlags(message: String?): List<EmergencyReason> {
    val found = storedEmergency +
        Triage.evaluate(checkIn, risk, note).emergencyReasons +
        Triage.evaluate(checkIn, risk, message).emergencyReasons
    return found.distinct().sortedBy { it.name }
}

/** Asks the edge planner for a 7-day menu. The answer is only a proposal: nothing is stored here. */
class RequestNutritionPlanUseCase(
    private val loadContext: LoadNutritionContextUseCase,
    private val gateway: AgentGateway,
) {
    suspend operator fun invoke(batchCooking: Boolean): NutritionOutcome {
        val context = loadContext()
        context.redFlags(message = null).takeIf { it.isNotEmpty() }?.let { return NutritionOutcome.Emergency(it) }
        val request = nutritionPlanRequest(
            checkIn = context.checkIn,
            projectedPhases = context.projectedPhases,
            batchCooking = batchCooking,
            profile = context.risk,
            currentPhase = context.currentPhase,
        )
        return when (val result = gateway.send(request)) {
            is GatewayResult.Failure -> NutritionOutcome.Failed(result.reason)
            is GatewayResult.Success -> when (val response = result.response) {
                is AgentResponse.EmergencyRedirect -> NutritionOutcome.Emergency(response.safety.emergencyReasons)
                is AgentResponse.Fallback -> NutritionOutcome.Failed(GatewayFailure.UNAVAILABLE)
                is AgentResponse.Completed -> {
                    val plan = (response.result as? AgentArtifact.NutritionPlan)?.plan
                    if (plan == null || plan.days.isEmpty()) {
                        NutritionOutcome.Failed(GatewayFailure.MALFORMED)
                    } else {
                        NutritionOutcome.Proposal(plan.withDeviceGroceryList(), changed = null)
                    }
                }
            }
        }
    }
}

/**
 * Menu consensus (P5-S3): asks the edge to change one meal of the active plan. A completed answer becomes a
 * proposal only when nothing but the target meal changed; a fallback, or an answer that touches anything
 * else, leaves the active plan exactly as it was.
 */
class ReplaceMealUseCase(
    private val loadContext: LoadNutritionContextUseCase,
    private val gateway: AgentGateway,
    private val plans: NutritionPlanRepository,
) {
    suspend operator fun invoke(target: ReplaceTarget, message: String): NutritionOutcome {
        val current = plans.getActive()?.let { it.withDeviceGroceryList(it.groceryList) } ?: return NutritionOutcome.Unchanged
        val context = loadContext()
        context.redFlags(message).takeIf { it.isNotEmpty() }?.let { return NutritionOutcome.Emergency(it) }
        val request = try {
            nutritionReplaceRequest(current, target.dayIndex, target.mealIndex, message.trim(), context.checkIn, context.risk, context.currentPhase)
        } catch (_: IllegalArgumentException) {
            // A blank or overlong message, or a target that no longer exists: nothing to send.
            return NutritionOutcome.Unchanged
        }
        return when (val result = gateway.send(request)) {
            is GatewayResult.Failure -> NutritionOutcome.Failed(result.reason)
            is GatewayResult.Success -> when (val response = result.response) {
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
        }
    }

    /**
     * The same rule the edge auditor applies, checked again on the device: only [target] may differ, and it must.
     * The seasonality notes are part of the plan too, so a candidate that rewrites them is not trusted either.
     */
    private fun onlyTargetChanged(current: WeeklyNutritionPlan, candidate: WeeklyNutritionPlan, target: ReplaceTarget): Boolean {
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

/**
 * HITL: the user chose this plan. It becomes the active plan, with its grocery list rebuilt on the device.
 * A proposal may have been built minutes ago, so the lines the user ticked or unticked on the active plan since
 * then win over the proposal's own snapshot; lines only the proposal has keep its state.
 *
 * [planLock] is the one shared with [ToggleGroceryItemUseCase]: a tick and an accept never interleave, so neither
 * the tick nor the accepted plan is lost.
 */
class AcceptPlanUseCase(private val plans: NutritionPlanRepository, private val planLock: Mutex) {
    /**
     * [replacement]: the proposal changes one meal of the active plan, so the ticks made while it was prepared
     * carry over. A new week starts from its own list: last week's ticks never carry into it.
     */
    suspend operator fun invoke(plan: WeeklyNutritionPlan, replacement: Boolean = false) = planLock.withLock {
        val activeLines = if (replacement) plans.getActive()?.groceryList.orEmpty() else emptyList()
        // The consolidator keeps the first line per item + unit, so the active plan's lines come first.
        plans.saveActive(plan.withDeviceGroceryList(activeLines + plan.groceryList))
    }
}

/**
 * Ticks or unticks one grocery line of the active plan; the list is rebuilt from the menu on every change.
 * [planLock] is the one shared with [AcceptPlanUseCase] (read-modify-write of the same stored plan).
 */
class ToggleGroceryItemUseCase(private val plans: NutritionPlanRepository, private val planLock: Mutex) {
    suspend operator fun invoke(item: String, unit: MeasureUnit, checked: Boolean) = planLock.withLock {
        val plan = plans.getActive() ?: return@withLock
        val toggled = plan.groceryList.map { if (it.item == item && it.unit == unit) it.copy(checked = checked) else it }
        plans.saveActive(plan.withDeviceGroceryList(toggled))
    }
}

/**
 * SAF-5 on the menu screen: the pregnancy, breastfeeding and anticoagulant disclaimers the local profile calls for,
 * from the same shared triage rule as every other request. Deterministic, on the device and offline. The general
 * "not medical advice" line is left out: the screen always shows its own.
 */
class ObserveNutritionDisclaimersUseCase(private val profiles: ProfileRepository) {
    operator fun invoke(): Flow<List<Disclaimer>> = profiles.observe().map { profile ->
        Triage.evaluate(LoadNutritionContextUseCase.NEUTRAL_CHECK_IN, profile?.risk ?: RiskProfile())
            .requiredDisclaimers
            .filter { it != Disclaimer.GENERAL_NOT_MEDICAL_ADVICE }
    }
}

/** The active plan as stored, with its grocery list re-derived from the menu (SAF-4 on every read too). */
class ObserveActivePlanUseCase(private val plans: NutritionPlanRepository) {
    operator fun invoke(): Flow<WeeklyNutritionPlan?> = plans.observeActive().map { plan -> plan?.withDeviceGroceryList(plan.groceryList) }
}
