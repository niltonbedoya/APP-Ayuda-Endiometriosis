package com.ayudaendo.shared.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `VERY_HEAVY` = soaking a pad or tampon in about an hour. */
@Serializable
enum class BleedingLevel { NONE, SPOTTING, LIGHT, MODERATE, HEAVY, VERY_HEAVY }

/**
 * Daily check-in (rules-v1 §1): the user's own entries, only ever classified into a traffic light. Out-of-range
 * values are rejected at construction, including on decode.
 */
@Serializable
data class CheckIn(
    @SerialName("pain_score") val painScore: Int,
    @SerialName("energy") val energy: Int,
    @SerialName("bloating") val bloating: Int,
    @SerialName("bleeding_level") val bleedingLevel: BleedingLevel,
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

/** Disclaimers a supplement fact sheet must carry for the profile (rules-v1 §2.4, SAF-5). The entry name is the wire code. */
@Serializable
enum class Disclaimer { GENERAL_NOT_MEDICAL_ADVICE, PREGNANCY, BREASTFEEDING, ANTICOAGULANTS }
