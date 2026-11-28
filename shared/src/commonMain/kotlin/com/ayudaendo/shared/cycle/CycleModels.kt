package com.ayudaendo.shared.cycle

import com.ayudaendo.shared.model.BiologicalState
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.CyclePhase
import com.ayudaendo.shared.model.RiskIntensity
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Onboarding defaults (cycle-engine-v1 §1). */
@Serializable
data class CycleProfile(
    @SerialName("average_cycle_length") val averageCycleLength: Int,
    @SerialName("period_length") val periodLength: Int,
) {
    init {
        require(averageCycleLength in CYCLE_LENGTH_RANGE) { "average_cycle_length must be in $CYCLE_LENGTH_RANGE, was $averageCycleLength" }
        require(periodLength in PERIOD_LENGTH_RANGE) { "period_length must be in $PERIOD_LENGTH_RANGE, was $periodLength" }
    }

    companion object {
        val CYCLE_LENGTH_RANGE: IntRange = 21..45
        val PERIOD_LENGTH_RANGE: IntRange = 2..10
    }
}

/** A check-in on an epoch day (days since 1970-01-01 in the user's local calendar). */
@Serializable
data class DatedCheckIn(
    @SerialName("day") val epochDay: Int,
    @SerialName("checkin") val checkIn: CheckIn,
)

/** Everything the engine reads. Entries after [today] are ignored; check-in days must be unique. */
@Serializable
data class CycleInput(
    @SerialName("today") val today: Int,
    @SerialName("profile") val profile: CycleProfile,
    @SerialName("period_starts") val periodStarts: List<Int> = emptyList(),
    @SerialName("checkins") val checkIns: List<DatedCheckIn> = emptyList(),
) {
    init {
        val duplicates = checkIns.groupingBy { it.epochDay }.eachCount().filterValues { it > 1 }.keys.sorted()
        require(duplicates.isEmpty()) { "check-in days must be unique, duplicated: $duplicates" }
    }
}

/** One projected day; [offset] 0 is today, 1–14 the horizon. [riskScore] is per-mille (0–1000). */
data class DayProjection(
    val offset: Int,
    val epochDay: Int,
    val cycleDay: Int,
    val phase: CyclePhase,
    val riskScore: Int,
    val riskIntensity: RiskIntensity,
)

/**
 * On-device forecast for Home and Calendar. [state] is the wire contract; the rest explains it.
 * [trafficLightObserved] is false when the status was projected because there is no check-in today.
 */
data class CycleForecast(
    val state: BiologicalState,
    val trafficLightObserved: Boolean,
    val estimatedCycleLength: Int,
    val completeCycles: Int,
    val cycleStart: Int,
    val isOverdue: Boolean,
    val periodStarts: List<Int>,
    val today: DayProjection,
    val projection: List<DayProjection>,
)
