package com.ayudaendo.app.domain.workout

import com.ayudaendo.app.domain.consent.ConsentPolicy
import com.ayudaendo.app.domain.cycle.ObserveCycleForecastUseCase
import com.ayudaendo.app.domain.port.AgentGateway
import com.ayudaendo.app.domain.port.CheckInRepository
import com.ayudaendo.app.domain.port.ConsentRepository
import com.ayudaendo.app.domain.port.GatewayFailure
import com.ayudaendo.app.domain.port.GatewayResult
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.app.domain.safety.onDeviceRedFlags
import com.ayudaendo.app.domain.safety.riskOrNull
import com.ayudaendo.shared.model.AgentArtifact
import com.ayudaendo.shared.model.AgentResponse
import com.ayudaendo.shared.model.CyclePhase
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.Exercise
import com.ayudaendo.shared.model.LoadTag
import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.model.workoutPlanRequest
import com.ayudaendo.shared.workout.ExerciseCatalog
import com.ayudaendo.shared.workout.ExerciseDose
import com.ayudaendo.shared.workout.WorkoutGate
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
    val status: TrafficLight get() = checkIn ?: TrafficLight.RED

    /** SAF-3: always the shared rule, never chosen here. */
    val modality: Modality get() = WorkoutGate.modalityFor(status)

    /** "Personalizar" sends today's check-in, so it needs one and the current AI-data consent. */
    val canPersonalize: Boolean get() = checkIn != null && aiConsent
}

/** One exercise as the screen shows it: its catalog id, the sets, and the dose and rest from the catalog. */
data class SessionExercise(
    val exerciseId: String,
    val sets: Int,
    val dose: ExerciseDose,
    val restSeconds: Int,
    val modality: Modality,
    val loadTags: List<LoadTag>,
) {
    val timerPlan: TimerPlan get() = TimerPlan(exerciseId, sets, dose.kind, dose.amount, restSeconds)
}

/**
 * Catalog data only: the model `name`, `safety_notes` and free text are never kept. An id the catalog does not
 * know is dropped (the gate has already rejected any answer that holds one).
 */
fun List<Exercise>.toSession(catalog: ExerciseCatalog): List<SessionExercise> = mapNotNull { exercise ->
    catalog.byId(exercise.exerciseId)?.let { entry ->
        SessionExercise(entry.id, exercise.sets ?: entry.defaultSets, entry.dose, entry.restSeconds, entry.modality, entry.loadTags)
    }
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
        catalog.defaultSession(day.modality, day.pregnant).toSession(catalog)
}

/** Why a personalized session was not shown; the default session stays. */
enum class PersonalizeNotice { OFFLINE, TIMEOUT, KEPT_DEFAULT }

sealed interface WorkoutOutcome {
    /** SAF-1: a red flag was found on the device (nothing was sent) or by the edge triage. */
    data class Emergency(val reasons: List<EmergencyReason>) : WorkoutOutcome

    /** A session the client gate accepted for [status]. */
    data class Personalized(val status: TrafficLight, val session: List<SessionExercise>) : WorkoutOutcome

    /** Nothing usable came back; the default session stays. */
    data class Kept(val notice: PersonalizeNotice) : WorkoutOutcome

    /** No check-in today or no current consent, or one of them could not be read: nothing was sent. */
    data object Unavailable : WorkoutOutcome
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
        val stored = if (record.safetyStatus == SafetyStatus.EMERGENCY_REDIRECT) record.emergencyReasons else emptyList()
        onDeviceRedFlags(record.checkIn, risk, record.note, stored).takeIf { it.isNotEmpty() }?.let { return WorkoutOutcome.Emergency(it) }

        if (!ConsentPolicy.isCurrent(orNullOnFailure { consents.observe().first() })) return WorkoutOutcome.Unavailable
        // Without the pregnancy flag the client gate cannot be applied safely, so nothing is sent.
        if (storedRisk == null) return WorkoutOutcome.Kept(PersonalizeNotice.KEPT_DEFAULT)

        val request = workoutPlanRequest(checkIn = record.checkIn, profile = risk, currentPhase = currentPhase(today))
        return when (val result = gateway.send(request)) {
            is GatewayResult.Failure -> WorkoutOutcome.Kept(notice(result.reason))
            is GatewayResult.Success -> when (val response = result.response) {
                is AgentResponse.EmergencyRedirect -> WorkoutOutcome.Emergency(response.safety.emergencyReasons)
                is AgentResponse.Fallback -> WorkoutOutcome.Kept(PersonalizeNotice.KEPT_DEFAULT)
                is AgentResponse.Completed -> {
                    val prescription = (response.result as? AgentArtifact.Workout)?.prescription
                        ?: return WorkoutOutcome.Kept(PersonalizeNotice.KEPT_DEFAULT)
                    val gate = WorkoutGate.evaluate(prescription, record.trafficLight, risk.pregnant, catalog)
                    val session = gate.normalized.exercises.toSession(catalog)
                    if (gate.violations.isEmpty() && session.isNotEmpty()) {
                        WorkoutOutcome.Personalized(record.trafficLight, session)
                    } else {
                        WorkoutOutcome.Kept(PersonalizeNotice.KEPT_DEFAULT)
                    }
                }
            }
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

    private fun notice(failure: GatewayFailure): PersonalizeNotice = when (failure) {
        GatewayFailure.OFFLINE -> PersonalizeNotice.OFFLINE
        GatewayFailure.TIMEOUT -> PersonalizeNotice.TIMEOUT
        GatewayFailure.REJECTED, GatewayFailure.UNAVAILABLE, GatewayFailure.MALFORMED -> PersonalizeNotice.KEPT_DEFAULT
    }
}
