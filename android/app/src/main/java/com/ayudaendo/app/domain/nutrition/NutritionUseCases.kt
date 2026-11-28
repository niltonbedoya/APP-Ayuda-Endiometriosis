package com.ayudaendo.app.domain.nutrition

import com.ayudaendo.app.domain.consent.ConsentPolicy
import com.ayudaendo.app.domain.cycle.ObserveCycleForecastUseCase
import com.ayudaendo.app.domain.port.AgentGateway
import com.ayudaendo.app.domain.port.CheckInRepository
import com.ayudaendo.app.domain.port.ConsentRepository
import com.ayudaendo.app.domain.port.GatewayFailure
import com.ayudaendo.app.domain.port.GatewayResult
import com.ayudaendo.app.domain.port.NutritionPlanRepository
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.app.domain.safety.ObserveProfileDisclaimersUseCase
import com.ayudaendo.app.domain.safety.onDeviceRedFlags
import com.ayudaendo.app.domain.safety.riskOrDefault
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.CyclePhase
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.MeasureUnit
import com.ayudaendo.shared.model.ReplaceTarget
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.WeeklyNutritionPlan
import com.ayudaendo.shared.model.nutritionPlanRequest
import com.ayudaendo.shared.nutrition.NutritionOutcome
import com.ayudaendo.shared.nutrition.NutritionRules
import com.ayudaendo.shared.nutrition.withDeviceGroceryList
import com.ayudaendo.shared.safety.OnDeviceSafety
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
 * (PRIV-2); [note] and [storedEmergency] stay on the device and only feed the on-device triage. [aiConsent] is the
 * current consent to send that summary: the app gate already requires it, and each request checks it again.
 */
data class NutritionContext(
    val checkIn: CheckIn,
    val note: String?,
    val storedEmergency: List<EmergencyReason>,
    val risk: RiskProfile,
    val currentPhase: CyclePhase?,
    val projectedPhases: List<CyclePhase>?,
    val aiConsent: Boolean,
)

/** Today's check-in (or a neutral one), the risk profile and the on-device cycle projection for plan days 1–7. */
class LoadNutritionContextUseCase(
    private val profiles: ProfileRepository,
    private val checkIns: CheckInRepository,
    private val observeForecast: ObserveCycleForecastUseCase,
    private val clock: Clock,
    private val consents: ConsentRepository,
) {
    suspend operator fun invoke(): NutritionContext {
        val today = LocalDate.now(clock)
        val record = checkIns.observe(today).first()
        // Plan day 1 is today: offset 0 of the projection, then the next six days.
        val phases = NutritionRules.projectedPhases(observeForecast(today).first())
        return NutritionContext(
            checkIn = record?.checkIn ?: NEUTRAL_CHECK_IN,
            note = record?.note,
            storedEmergency = record?.let { OnDeviceSafety.storedEmergency(it.safetyStatus, it.emergencyReasons) }.orEmpty(),
            risk = profiles.riskOrDefault(),
            currentPhase = phases?.first(),
            projectedPhases = phases,
            aiConsent = hasCurrentConsent(),
        )
    }

    /** A failed read counts as no consent: nothing is sent (the same safe side as the movement day). */
    private suspend fun hasCurrentConsent(): Boolean = try {
        ConsentPolicy.isCurrent(consents.observe().first())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

    companion object {
        const val PLAN_DAYS: Int = NutritionRules.PLAN_DAYS

        /** Sent when there is no check-in today: no pain, middle energy, no bloating, no bleeding, no symptoms. */
        val NEUTRAL_CHECK_IN: CheckIn = com.ayudaendo.app.domain.safety.NEUTRAL_CHECK_IN
    }
}

/**
 * SAF-1/SAF-2: the shared deterministic triage on today's check-in, its note and the new [message], all on the
 * device and before any network call. A check-in already stored as an emergency stays one.
 */
private fun NutritionContext.redFlags(message: String?): List<EmergencyReason> =
    onDeviceRedFlags(checkIn, risk, note, storedEmergency, message)

/** Asks the edge planner for a 7-day menu. The answer is only a proposal: nothing is stored here. */
class RequestNutritionPlanUseCase(
    private val loadContext: LoadNutritionContextUseCase,
    private val gateway: AgentGateway,
) {
    suspend operator fun invoke(batchCooking: Boolean): NutritionOutcome {
        val context = loadContext()
        context.redFlags(message = null).takeIf { it.isNotEmpty() }?.let { return NutritionOutcome.Emergency(it) }
        if (!context.aiConsent) return NutritionOutcome.Failed(GatewayFailure.UNAVAILABLE)
        val request = nutritionPlanRequest(
            checkIn = context.checkIn,
            projectedPhases = context.projectedPhases,
            batchCooking = batchCooking,
            profile = context.risk,
            currentPhase = context.currentPhase,
        )
        return when (val result = gateway.send(request)) {
            is GatewayResult.Failure -> NutritionOutcome.Failed(result.reason)
            is GatewayResult.Success -> NutritionRules.planOutcome(result.response)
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
        if (!context.aiConsent) return NutritionOutcome.Failed(GatewayFailure.UNAVAILABLE)
        // A blank or overlong message, or a target that no longer exists: nothing to send.
        val request = NutritionRules.replaceRequest(current, target, message, context.checkIn, context.risk, context.currentPhase)
            ?: return NutritionOutcome.Unchanged
        return when (val result = gateway.send(request)) {
            is GatewayResult.Failure -> NutritionOutcome.Failed(result.reason)
            is GatewayResult.Success -> NutritionRules.replaceOutcome(result.response, current, target)
        }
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

/** SAF-5 on the menu screen: the profile disclaimers every screen shares ([ObserveProfileDisclaimersUseCase]). */
typealias ObserveNutritionDisclaimersUseCase = ObserveProfileDisclaimersUseCase

/** The active plan as stored, with its grocery list re-derived from the menu (SAF-4 on every read too). */
class ObserveActivePlanUseCase(private val plans: NutritionPlanRepository) {
    operator fun invoke(): Flow<WeeklyNutritionPlan?> = plans.observeActive().map { plan -> plan?.withDeviceGroceryList(plan.groceryList) }
}
