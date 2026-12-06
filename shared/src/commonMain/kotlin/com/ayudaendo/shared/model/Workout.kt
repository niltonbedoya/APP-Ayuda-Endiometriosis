package com.ayudaendo.shared.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class Modality { STRENGTH, GENTLE }

/**
 * The six kinds of exercise the movement screen groups the catalog by. Five are [Modality.GENTLE] work (no load, no
 * strain, WEL-2); only [STRENGTH] is [Modality.STRENGTH].
 */
@Serializable
enum class ExerciseCategory(val modality: Modality) {
    RELAXATION(Modality.GENTLE),
    BREATHING(Modality.GENTLE),
    MEDITATION(Modality.GENTLE),
    PELVIC_FLOOR(Modality.GENTLE),
    STRETCHING(Modality.GENTLE),
    STRENGTH(Modality.STRENGTH),
}

/** Load characteristics forbidden on a RED day (rules-v2 §5). */
@Serializable
enum class LoadTag { HEAVY_LOAD, HIGH_INTRA_ABDOMINAL_PRESSURE, HIGH_INTENSITY, IMPACT }

/** Catalog exercise ids (`shared/contracts/catalog/exercises.json`), validated like the edge Zod schema. */
object ExerciseId {
    /** The edge pattern, `z.string().regex(/^[a-z][a-z0-9_]{1,63}$/)`: 2 to 64 characters. */
    const val PATTERN: String = "^[a-z][a-z0-9_]{1,63}$"

    // Whole-input match without anchors: a JVM `$` would also accept a trailing line terminator.
    private val regex = Regex("[a-z][a-z0-9_]{1,63}")

    fun isValid(id: String): Boolean = regex.matches(id)
}

/**
 * One exercise (`edge/src/core/contracts/workout-plan.ts`). [exerciseId] is a catalog id and always
 * required. The descriptive fields default to empty so the workout gate can be fed id, name and load tags alone;
 * values equal to the default are not encoded.
 */
@Serializable
data class Exercise(
    @SerialName("exercise_id") val exerciseId: String,
    @SerialName("name") val name: String,
    @SerialName("load_tags") val loadTags: List<LoadTag>,
    @SerialName("biomechanical_target") val biomechanicalTarget: String = "",
    @SerialName("sets") val sets: Int? = null,
    @SerialName("reps_or_duration") val repsOrDuration: String = "",
    @SerialName("video_ref") val videoRef: String = "",
    @SerialName("movement_notes") val movementNotes: String = "",
) {
    init {
        require(ExerciseId.isValid(exerciseId)) { "exercise_id must match ${ExerciseId.PATTERN}, was \"$exerciseId\"" }
        require(sets == null || sets >= 1) { "sets must be >= 1 when present, was $sets" }
    }
}

@Serializable
data class WorkoutPlan(
    @SerialName("modality") val modality: Modality,
    @SerialName("exercises") val exercises: List<Exercise>,
    @SerialName("intensity_guidelines") val intensityGuidelines: List<String> = emptyList(),
)
