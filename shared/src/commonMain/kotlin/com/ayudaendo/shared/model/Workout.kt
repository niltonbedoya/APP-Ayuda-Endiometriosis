package com.ayudaendo.shared.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class Modality { STRENGTH, RESTORATIVE }

/** Load characteristics forbidden on a RED day (rules-v1 §5). */
@Serializable
enum class LoadTag { HEAVY_LOAD, HIGH_INTRA_ABDOMINAL_PRESSURE, HIGH_INTENSITY, IMPACT }

@Serializable
data class Exercise(
    @SerialName("name") val name: String,
    @SerialName("load_tags") val loadTags: List<LoadTag>,
)

@Serializable
data class WorkoutPrescription(
    @SerialName("modality") val modality: Modality,
    @SerialName("exercises") val exercises: List<Exercise>,
)
