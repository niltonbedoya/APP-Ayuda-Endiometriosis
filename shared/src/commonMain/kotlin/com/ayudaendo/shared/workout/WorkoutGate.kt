package com.ayudaendo.shared.workout

import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.model.WorkoutPrescription
import com.ayudaendo.shared.text.sortedUniqueBy

/** Workout safety gate (rules-v1 §5, SAF-3). */
object WorkoutGate {
    const val STRENGTH_ON_RED: String = "STRENGTH_ON_RED"
    const val FORBIDDEN_LOAD_ON_RED_PREFIX: String = "FORBIDDEN_LOAD_ON_RED:"

    fun modalityFor(status: TrafficLight): Modality = when (status) {
        TrafficLight.RED -> Modality.RESTORATIVE
        TrafficLight.YELLOW, TrafficLight.GREEN -> Modality.STRENGTH
    }

    /** Sorted unique violation codes; an empty list means the prescription is allowed. */
    fun violations(prescription: WorkoutPrescription, status: TrafficLight): List<String> {
        if (status != TrafficLight.RED) return emptyList()
        val codes = buildList {
            if (prescription.modality == Modality.STRENGTH) add(STRENGTH_ON_RED)
            prescription.exercises
                .filter { it.loadTags.isNotEmpty() }
                .forEach { add(FORBIDDEN_LOAD_ON_RED_PREFIX + it.name) }
        }
        return codes.sortedUniqueBy { it }
    }

    const val MODALITY_MISMATCH: String = "MODALITY_MISMATCH"
    const val UNKNOWN_EXERCISE_PREFIX: String = "UNKNOWN_EXERCISE:"
    const val CATALOG_MODALITY_PREFIX: String = "CATALOG_MODALITY:"
    const val SETS_ABOVE_CATALOG_PREFIX: String = "SETS_ABOVE_CATALOG:"
    const val PREGNANCY_LOAD_PREFIX: String = "PREGNANCY_LOAD:"
    const val DUPLICATE_EXERCISE_PREFIX: String = "DUPLICATE_EXERCISE:"

    /**
     * Catalog gate (P6-S3), the same as the edge: checks [prescription] against [status], [pregnant] and [catalog],
     * and returns the sorted unique violation codes with the normalized prescription, whose load tags and video_ref
     * always come from the catalog (an unknown id keeps its own). [violations] then runs on the normalized
     * prescription, so STRENGTH_ON_RED and FORBIDDEN_LOAD_ON_RED see the catalog tags, never the model's.
     */
    fun evaluate(
        prescription: WorkoutPrescription,
        status: TrafficLight,
        pregnant: Boolean,
        catalog: ExerciseCatalog = ExerciseCatalog.DEFAULT,
    ): CatalogGateResult {
        val codes = mutableListOf<String>()
        if (prescription.modality != modalityFor(status)) codes += MODALITY_MISMATCH
        val seen = mutableSetOf<String>()
        val normalized = prescription.exercises.map { exercise ->
            val id = exercise.exerciseId
            val entry = catalog.byId(id)
            if (entry == null) {
                codes += UNKNOWN_EXERCISE_PREFIX + id
                return@map exercise
            }
            if (entry.modality != prescription.modality) codes += CATALOG_MODALITY_PREFIX + id
            if (exercise.sets != null && exercise.sets > entry.maxSets) codes += SETS_ABOVE_CATALOG_PREFIX + id
            if (pregnant && entry.isPregnancyExcluded) codes += PREGNANCY_LOAD_PREFIX + id
            if (!seen.add(id)) codes += DUPLICATE_EXERCISE_PREFIX + id
            exercise.copy(loadTags = entry.loadTags, videoRef = entry.videoRef)
        }
        val normalizedPrescription = prescription.copy(exercises = normalized)
        codes += violations(normalizedPrescription, status)
        return CatalogGateResult(codes.sortedUniqueBy { it }, normalizedPrescription)
    }
}

/** Outcome of [WorkoutGate.evaluate]: an empty [violations] list means [normalized] may be shown. */
data class CatalogGateResult(
    val violations: List<String>,
    val normalized: WorkoutPrescription,
)
