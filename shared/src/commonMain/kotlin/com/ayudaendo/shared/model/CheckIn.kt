package com.ayudaendo.shared.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `VERY_HEAVY` = soaking a pad or tampon in about an hour. */
@Serializable
enum class FlowLevel { NONE, SPOTTING, LIGHT, MODERATE, HEAVY, VERY_HEAVY }

/**
 * Daily check-in (rules-v2 §1): the user's own entries, only ever classified into a traffic light. Out-of-range
 * values are rejected at construction, including on decode.
 */
@Serializable
data class CheckIn(
    @SerialName("discomfort") val discomfort: Int,
    @SerialName("energy") val energy: Int,
    @SerialName("bloating") val bloating: Int,
    @SerialName("flow_level") val flowLevel: FlowLevel,
) {
    init {
        require(discomfort in DISCOMFORT_RANGE) { "discomfort must be in $DISCOMFORT_RANGE, was $discomfort" }
        require(energy in ENERGY_RANGE) { "energy must be in $ENERGY_RANGE, was $energy" }
        require(bloating in BLOATING_RANGE) { "bloating must be in $BLOATING_RANGE, was $bloating" }
    }

    companion object {
        val DISCOMFORT_RANGE: IntRange = 0..10
        val ENERGY_RANGE: IntRange = 1..5
        val BLOATING_RANGE: IntRange = 0..3
    }
}
