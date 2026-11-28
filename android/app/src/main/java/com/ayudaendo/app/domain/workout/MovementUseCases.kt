package com.ayudaendo.app.domain.workout

import com.ayudaendo.app.domain.consent.ConsentPolicy
import com.ayudaendo.app.domain.cycle.ObserveCycleForecastUseCase
import com.ayudaendo.app.domain.port.AgentGateway
import com.ayudaendo.app.domain.port.CheckInRepository
import com.ayudaendo.app.domain.port.ConsentRepository
import com.ayudaendo.app.domain.port.GatewayResult
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.app.domain.safety.onDeviceRedFlags
import com.ayudaendo.app.domain.safety.riskOrNull
import com.ayudaendo.shared.model.CyclePhase
import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.model.workoutPlanRequest
import com.ayudaendo.shared.safety.OnDeviceSafety
import com.ayudaendo.shared.workout.ExerciseCatalog
import com.ayudaendo.shared.workout.MovementRules
import com.ayudaendo.shared.workout.PersonalizeNotice
import com.ayudaendo.shared.workout.SessionExercise
import com.ayudaendo.shared.workout.WorkoutOutcome
import com.ayudaendo.shared.workout.WorkoutRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.LocalDate

/**
 * The day as the movement screen sees it. [checkIn] is today's stored traffic light (the same source Home uses),
 * or null without a check-in today.
 */
data class MovementDay(
    val date: LocalDate,
    val checkIn: TrafficLight?,
    val pregnant: Boolean,
    val aiConsent: Boolean,
) {
    /** Without a check-in today the day counts as RED: the conservative restorative session (P6-S5). */
    val status: TrafficLight get() = MovementRules.status(checkIn)

    /** SAF-3: always the shared rule, never chosen here. */
    val modality: Modality get() = MovementRules.modality(checkIn)

    /** "Personalizar" sends today's check-in, so it needs one and the current AI-data consent. */
    val canPersonalize: Boolean get() = MovementRules.canPersonalize(checkIn, aiConsent)
}

/**
 * Today's traffic light, the pregnancy flag and the AI-data consent. A failed read never blocks the screen and
 * always errs on the safe side: it counts as no check-in (restorative), pregnant (no loaded exercises) and no
 * consent. A failed read ends that upstream, so its safe value stays until the flow is collected again. The SAF-5
 * disclaimers come from their own use case ([com.ayudaendo.app.domain.safety.ObserveProfileDisclaimersUseCase]).
 */
class ObserveMovementDayUseCase(
    private val checkIns: CheckInRepository,
    private val profiles: ProfileRepository,
    private val consents: ConsentRepository,
) {
    operator fun invoke(today: LocalDate): Flow<MovementDay> = combine(
        checkIns.observe(today).catch { emit(null) },
        profiles.observe().map { it?.risk?.pregnant == true }.catch { emit(true) },
        consents.observe().catch { emit(null) },
    ) { record, pregnant, consent ->
        MovementDay(
            date = today,
            checkIn = record?.trafficLight,
            pregnant = pregnant,
            aiConsent = ConsentPolicy.isCurrent(consent),
        )
    }
}

/** The offline default session for the day (P6-S5): no network and no consent needed. */
class DefaultSessionUseCase(private val catalog: ExerciseCatalog = ExerciseCatalog.DEFAULT) {
    operator fun invoke(day: MovementDay): List<SessionExercise> =
        MovementRules.defaultSession(day.checkIn, day.pregnant, catalog)
}

/**
 * "Personalizar" (P6-S5): asks the edge trainer to pick catalog exercises for today. Only today's check-in values,
 * the risk flags and the current phase are sent (PRIV-2). The answer is shown only when the shared client gate
 * ([WorkoutGate.evaluate]) finds no violation for today's status and the pregnancy flag.
 *
 * Order: today's check-in, the on-device red-flag triage (SAF-1, whatever the consent), the consent, then the
 * request. A read that fails never throws: without the check-in or the consent nothing is sent, and without the
 * profile nothing is sent either, because the pregnancy gate cannot be applied.
 */
class RequestWorkoutUseCase(
    private val checkIns: CheckInRepository,
    private val profiles: ProfileRepository,
    private val consents: ConsentRepository,
    private val observeForecast: ObserveCycleForecastUseCase,
    private val gateway: AgentGateway,
    private val clock: Clock,
    private val catalog: ExerciseCatalog = ExerciseCatalog.DEFAULT,
) {
    suspend operator fun invoke(): WorkoutOutcome {
        val today = LocalDate.now(clock)
        val record = orNullOnFailure { checkIns.observe(today).first() } ?: return WorkoutOutcome.Unavailable
        val storedRisk = profiles.riskOrNull()
        val risk = storedRisk ?: RiskProfile()
        val stored = OnDeviceSafety.storedEmergency(record.safetyStatus, record.emergencyReasons)
        onDeviceRedFlags(record.checkIn, risk, record.note, stored).takeIf { it.isNotEmpty() }?.let { return WorkoutOutcome.Emergency(it) }

        if (!ConsentPolicy.isCurrent(orNullOnFailure { consents.observe().first() })) return WorkoutOutcome.Unavailable
        // Without the pregnancy flag the client gate cannot be applied safely, so nothing is sent.
        if (storedRisk == null) return WorkoutOutcome.Kept(PersonalizeNotice.KEPT_DEFAULT)

        val request = workoutPlanRequest(checkIn = record.checkIn, profile = risk, currentPhase = currentPhase(today))
        return when (val result = gateway.send(request)) {
            is GatewayResult.Failure -> WorkoutOutcome.Kept(WorkoutRules.notice(result.reason))
            is GatewayResult.Success -> WorkoutRules.outcome(result.response, record.trafficLight, risk.pregnant, catalog)
        }
    }

    /** The phase only steers the choice; a forecast that cannot be read is simply not sent. */
    private suspend fun currentPhase(today: LocalDate): CyclePhase? = orNullOnFailure { observeForecast(today).first()?.today?.phase }

    /** A local read that fails counts as missing; cancellation still propagates. */
    private suspend fun <T> orNullOnFailure(read: suspend () -> T?): T? = try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}
