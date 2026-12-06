package com.ayudaendo.shared.workout

import com.ayudaendo.shared.gateway.GatewayFailure
import com.ayudaendo.shared.model.AgentArtifact
import com.ayudaendo.shared.model.AgentResponse
import com.ayudaendo.shared.model.Exercise
import com.ayudaendo.shared.model.ExerciseCategory
import com.ayudaendo.shared.model.LoadTag
import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.TrafficLight

/** One exercise as the screens show it: its catalog id, the sets, and the dose and rest from the catalog. */
data class SessionExercise(
    val exerciseId: String,
    val sets: Int,
    val dose: ExerciseDose,
    val restSeconds: Int,
    val modality: Modality,
    val loadTags: List<LoadTag>,
) {
    /**
     * The timer for this exercise; valid for every session built by [toSession]: dose and rest come from the catalog,
     * and model sets are always >= 1 because [Exercise] rejects anything less.
     */
    val timerPlan: TimerPlan get() = TimerPlan(exerciseId, sets, dose.kind, dose.amount, restSeconds)
}

/**
 * Catalog data only: the model `name`, `movement_notes` and free text are never kept. An id the catalog does not
 * know is dropped (the gate has already rejected any answer that holds one).
 */
fun List<Exercise>.toSession(catalog: ExerciseCatalog): List<SessionExercise> = mapNotNull { exercise ->
    catalog.byId(exercise.exerciseId)?.let { entry ->
        SessionExercise(entry.id, exercise.sets ?: entry.defaultSets, entry.dose, entry.restSeconds, entry.modality, entry.loadTags)
    }
}

/** Why a personalized session was not shown; the default session stays. */
enum class PersonalizeNotice { OFFLINE, TIMEOUT, KEPT_DEFAULT }

/** What "Personalizar" ended in, the same on both apps. */
sealed interface WorkoutOutcome {
    /** A session the client gate accepted for [status]. */
    data class Personalized(val status: TrafficLight, val session: List<SessionExercise>) : WorkoutOutcome

    /** Nothing usable came back; the default session stays. */
    data class Kept(val notice: PersonalizeNotice) : WorkoutOutcome

    /** No check-in today or no current consent, or one of them could not be read: nothing was sent. */
    data object Unavailable : WorkoutOutcome
}

/** How well a category suits today: the note the "Explorar por tipo" section shows next to it. */
enum class CategoryFit { SUGGESTED, FINE, NOT_TODAY }

/** The movement day rules (P6-S5), from today's stored traffic light (`null` without a check-in today). */
object MovementRules {
    /** Without a check-in today the day counts as RED: the conservative gentle session. */
    fun status(checkIn: TrafficLight?): TrafficLight = checkIn ?: TrafficLight.RED

    /** WEL-2: always the shared gate rule, never chosen by a screen. */
    fun modality(checkIn: TrafficLight?): Modality = WorkoutGate.modalityFor(status(checkIn))

    /** "Personalizar" sends today's check-in, so it needs one and the current AI-data consent. */
    fun canPersonalize(checkIn: TrafficLight?, aiConsent: Boolean): Boolean = checkIn != null && aiConsent

    /**
     * WEL-2: whether an exercise may be started today. Gentle work (relaxation, breathing, meditation, pelvic floor,
     * stretching) is always fine; strength work only on a day whose modality is STRENGTH, so on a RED day (or without a
     * check-in) no strength exercise can be started from the category list either.
     */
    fun canStart(exercise: CatalogExercise, checkIn: TrafficLight?): Boolean = canStart(exercise.category, checkIn)

    /** Whether the category as a whole can be started today (the same rule as [canStart]). */
    fun canStart(category: ExerciseCategory, checkIn: TrafficLight?): Boolean =
        category.modality == Modality.GENTLE || modality(checkIn) == Modality.STRENGTH

    /** The informative note for a category: what suits the day, from how the user feels (traffic light). */
    fun categoryFit(category: ExerciseCategory, checkIn: TrafficLight?): CategoryFit {
        if (!canStart(category, checkIn)) return CategoryFit.NOT_TODAY
        return when (status(checkIn)) {
            TrafficLight.RED -> when (category) {
                ExerciseCategory.RELAXATION, ExerciseCategory.BREATHING, ExerciseCategory.MEDITATION -> CategoryFit.SUGGESTED
                else -> CategoryFit.FINE
            }
            TrafficLight.YELLOW -> when (category) {
                ExerciseCategory.STRETCHING, ExerciseCategory.PELVIC_FLOOR -> CategoryFit.SUGGESTED
                else -> CategoryFit.FINE
            }
            TrafficLight.GREEN -> if (category == ExerciseCategory.STRENGTH) CategoryFit.SUGGESTED else CategoryFit.FINE
        }
    }

    /** The offline default session for the day: no network and no consent needed. */
    fun defaultSession(checkIn: TrafficLight?, catalog: ExerciseCatalog): List<SessionExercise> =
        catalog.defaultSession(modality(checkIn)).toSession(catalog)
}

/** How a `WORKOUT_PLAN` envelope or a transport failure becomes a [WorkoutOutcome]. */
object WorkoutRules {
    /** A transport failure keeps the default session with a calm notice. */
    fun notice(failure: GatewayFailure): PersonalizeNotice = when (failure) {
        GatewayFailure.OFFLINE -> PersonalizeNotice.OFFLINE
        GatewayFailure.TIMEOUT -> PersonalizeNotice.TIMEOUT
        GatewayFailure.REJECTED, GatewayFailure.UNAVAILABLE, GatewayFailure.MALFORMED -> PersonalizeNotice.KEPT_DEFAULT
    }

    /**
     * The answer is shown only when the shared client gate ([WorkoutGate.evaluate]) finds no violation for today's
     * [status], and the session is not empty; the session holds catalog values only.
     */
    fun outcome(response: AgentResponse, status: TrafficLight, catalog: ExerciseCatalog): WorkoutOutcome =
        when (response) {
            is AgentResponse.Fallback -> WorkoutOutcome.Kept(PersonalizeNotice.KEPT_DEFAULT)
            is AgentResponse.Completed -> {
                val plan = (response.result as? AgentArtifact.Workout)?.plan
                if (plan == null) {
                    WorkoutOutcome.Kept(PersonalizeNotice.KEPT_DEFAULT)
                } else {
                    val gate = WorkoutGate.evaluate(plan, status, catalog)
                    val session = gate.normalized.exercises.toSession(catalog)
                    if (gate.violations.isEmpty() && session.isNotEmpty()) {
                        WorkoutOutcome.Personalized(status, session)
                    } else {
                        WorkoutOutcome.Kept(PersonalizeNotice.KEPT_DEFAULT)
                    }
                }
            }
        }
}
