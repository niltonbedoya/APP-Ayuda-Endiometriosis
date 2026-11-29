package com.ayudaendo.shared.workout

import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.model.WorkoutPlan
import com.ayudaendo.shared.text.sortedUniqueBy

/** Workout safety gate (rules-v2 §5, WEL-2). */
object WorkoutGate {
    const val STRENGTH_ON_RED: String = "STRENGTH_ON_RED"
    const val FORBIDDEN_LOAD_ON_RED_PREFIX: String = "FORBIDDEN_LOAD_ON_RED:"

    fun modalityFor(status: TrafficLight): Modality = when (status) {
        TrafficLight.RED -> Modality.GENTLE
        TrafficLight.YELLOW, TrafficLight.GREEN -> Modality.STRENGTH
    }

    /** Sorted unique violation codes; an empty list means the plan is allowed. */
    fun violations(plan: WorkoutPlan, status: TrafficLight): List<String> {
        if (status != TrafficLight.RED) return emptyList()
        val codes = buildList {
            if (plan.modality == Modality.STRENGTH) add(STRENGTH_ON_RED)
            plan.exercises
                .filter { it.loadTags.isNotEmpty() }
                .forEach { add(FORBIDDEN_LOAD_ON_RED_PREFIX + it.name) }
        }
        return codes.sortedUniqueBy { it }
    }

    const val MODALITY_MISMATCH: String = "MODALITY_MISMATCH"
    const val UNKNOWN_EXERCISE_PREFIX: String = "UNKNOWN_EXERCISE:"
    const val CATALOG_MODALITY_PREFIX: String = "CATALOG_MODALITY:"
    const val SETS_ABOVE_CATALOG_PREFIX: String = "SETS_ABOVE_CATALOG:"
    const val DUPLICATE_EXERCISE_PREFIX: String = "DUPLICATE_EXERCISE:"

    /**
     * Catalog gate (P6-S3), the same as the edge: checks [plan] against [status] and [catalog],
     * and returns the sorted unique violation codes with the normalized plan, whose load tags and video_ref
     * always come from the catalog (an unknown id keeps its own). [violations] then runs on the normalized
     * plan, so STRENGTH_ON_RED and FORBIDDEN_LOAD_ON_RED see the catalog tags, never the model's.
     */
    fun evaluate(
        plan: WorkoutPlan,
        status: TrafficLight,
        catalog: ExerciseCatalog = ExerciseCatalog.DEFAULT,
    ): CatalogGateResult {
        val codes = mutableListOf<String>()
        if (plan.modality != modalityFor(status)) codes += MODALITY_MISMATCH
        val seen = mutableSetOf<String>()
        val normalized = plan.exercises.map { exercise ->
            val id = exercise.exerciseId
            val entry = catalog.byId(id)
            if (entry == null) {
                codes += UNKNOWN_EXERCISE_PREFIX + id
                return@map exercise
            }
            if (entry.modality != plan.modality) codes += CATALOG_MODALITY_PREFIX + id
            if (exercise.sets != null && exercise.sets > entry.maxSets) codes += SETS_ABOVE_CATALOG_PREFIX + id
            if (!seen.add(id)) codes += DUPLICATE_EXERCISE_PREFIX + id
            exercise.copy(loadTags = entry.loadTags, videoRef = entry.videoRef)
        }
        val normalizedPlan = plan.copy(exercises = normalized)
        codes += violations(normalizedPlan, status)
        return CatalogGateResult(codes.sortedUniqueBy { it }, normalizedPlan)
    }
}

/** Outcome of [WorkoutGate.evaluate]: an empty [violations] list means [normalized] may be shown. */
data class CatalogGateResult(
    val violations: List<String>,
    val normalized: WorkoutPlan,
)
