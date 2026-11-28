package com.ayudaendo.shared.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class Modality { STRENGTH, RESTORATIVE }

/** Load characteristics forbidden on a RED day (rules-v1 §5). */
@Serializable
enum class LoadTag { HEAVY_LOAD, HIGH_INTRA_ABDOMINAL_PRESSURE, HIGH_INTENSITY, IMPACT }

/**
 * One exercise (`edge/src/core/contracts/workout-prescription.ts`). The descriptive fields default to empty so the
 * workout gate can be fed name and load tags alone; values equal to the default are not encoded.
 */
@Serializable
data class Exercise(
    @SerialName("name") val name: String,
    @SerialName("load_tags") val loadTags: List<LoadTag>,
    @SerialName("biomechanical_target") val biomechanicalTarget: String = "",
    @SerialName("sets") val sets: Int? = null,
    @SerialName("reps_or_duration") val repsOrDuration: String = "",
    @SerialName("video_ref") val videoRef: String = "",
    @SerialName("safety_notes") val safetyNotes: String = "",
) {
    init {
        require(sets == null || sets >= 1) { "sets must be >= 1 when present, was $sets" }
    }
}

@Serializable
data class WorkoutPrescription(
    @SerialName("modality") val modality: Modality,
    @SerialName("exercises") val exercises: List<Exercise>,
    @SerialName("contraindicated_movements") val contraindicatedMovements: List<String> = emptyList(),
)
