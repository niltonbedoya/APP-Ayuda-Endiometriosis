package com.ayudaendo.shared.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class CyclePhase { MENSTRUAL, FOLLICULAR, OVULATORY, LUTEAL }

@Serializable
enum class Intensity { LOW, MEDIUM, HIGH }

/** Days are offsets from today (cycle-engine-v1 §7): the window covers `today + startDay … today + endDay`. */
@Serializable
data class LowEnergyWindow(
    @SerialName("start_day") val startDay: Int,
    @SerialName("end_day") val endDay: Int,
    @SerialName("intensity") val intensity: Intensity,
) {
    init {
        require(startDay >= 1) { "start_day must be >= 1, was $startDay" }
        require(endDay >= startDay) { "end_day must not be before start_day, was $startDay..$endDay" }
    }
}

/** Wire mirror of the `WellnessState` contract (`edge/src/core/contracts/wellness-state.ts`). */
@Serializable
data class WellnessState(
    @SerialName("current_phase") val currentPhase: CyclePhase,
    @SerialName("traffic_light_status") val trafficLightStatus: TrafficLight,
    @SerialName("cycle_day") val cycleDay: Int,
    @SerialName("estimate_confidence") val estimateConfidence: Double,
    @SerialName("projected_low_energy_window") val projectedLowEnergyWindow: LowEnergyWindow,
) {
    init {
        require(cycleDay >= 1) { "cycle_day must be >= 1, was $cycleDay" }
        require(estimateConfidence in 0.0..1.0) { "estimate_confidence must be in 0..1, was $estimateConfidence" }
    }
}
