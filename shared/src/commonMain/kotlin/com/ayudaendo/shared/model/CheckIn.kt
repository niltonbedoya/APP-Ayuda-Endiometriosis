package com.ayudaendo.shared.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How the pain started; `null` on a [CheckIn] means unknown. */
@Serializable
enum class PainOnset { SUDDEN, GRADUAL }

/** `VERY_HEAVY` = soaking a pad or tampon in about an hour. */
@Serializable
enum class BleedingLevel { NONE, SPOTTING, LIGHT, MODERATE, HEAVY, VERY_HEAVY }

/** Red-flag symptoms the user checks explicitly. */
@Serializable
enum class Symptom { FEVER, SYNCOPE, PERITONEAL_SIGNS }

/** Daily check-in (rules-v1 §1). Out-of-range values are rejected at construction, including on decode. */
@Serializable
data class CheckIn(
    @SerialName("pain_score") val painScore: Int,
    @SerialName("pain_onset") val painOnset: PainOnset?,
    @SerialName("energy") val energy: Int,
    @SerialName("bloating") val bloating: Int,
    @SerialName("bleeding_level") val bleedingLevel: BleedingLevel,
    @SerialName("symptoms") val symptoms: Set<Symptom>,
) {
    init {
        require(painScore in PAIN_RANGE) { "pain_score must be in $PAIN_RANGE, was $painScore" }
        require(energy in ENERGY_RANGE) { "energy must be in $ENERGY_RANGE, was $energy" }
        require(bloating in BLOATING_RANGE) { "bloating must be in $BLOATING_RANGE, was $bloating" }
    }

    companion object {
        val PAIN_RANGE: IntRange = 0..10
        val ENERGY_RANGE: IntRange = 1..5
        val BLOATING_RANGE: IntRange = 0..3
    }
}

/** Conditions that require extra disclaimers (rules-v1 §2.4). */
@Serializable
data class RiskProfile(
    @SerialName("pregnant") val pregnant: Boolean = false,
    @SerialName("breastfeeding") val breastfeeding: Boolean = false,
    @SerialName("anticoagulants") val anticoagulants: Boolean = false,
)
