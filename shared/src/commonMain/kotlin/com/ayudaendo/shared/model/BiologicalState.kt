package com.ayudaendo.shared.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class CyclePhase { MENSTRUAL, FOLLICULAR, OVULATORY, LUTEAL }

@Serializable
enum class RiskIntensity { LOW, MEDIUM, HIGH }

/** Days are offsets from today (cycle-engine-v1 §7): the window covers `today + startDay … today + endDay`. */
@Serializable
data class RiskWindow(
    @SerialName("start_day") val startDay: Int,
    @SerialName("end_day") val endDay: Int,
    @SerialName("risk_intensity") val riskIntensity: RiskIntensity,
) {
    init {
        require(startDay >= 1) { "start_day must be >= 1, was $startDay" }
        require(endDay >= startDay) { "end_day must not be before start_day, was $startDay..$endDay" }
    }
}

/** Wire mirror of the `BiologicalState` contract (`edge/src/core/contracts/biological-state.ts`). */
@Serializable
data class BiologicalState(
    @SerialName("current_phase") val currentPhase: CyclePhase,
    @SerialName("traffic_light_status") val trafficLightStatus: TrafficLight,
    @SerialName("cycle_day") val cycleDay: Int,
    @SerialName("confidence_score") val confidenceScore: Double,
    @SerialName("projected_risk_window") val projectedRiskWindow: RiskWindow,
) {
    init {
        require(cycleDay >= 1) { "cycle_day must be >= 1, was $cycleDay" }
        require(confidenceScore in 0.0..1.0) { "confidence_score must be in 0..1, was $confidenceScore" }
    }
}
