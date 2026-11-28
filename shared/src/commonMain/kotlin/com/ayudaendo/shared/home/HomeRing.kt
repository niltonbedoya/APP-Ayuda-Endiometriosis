package com.ayudaendo.shared.home

import com.ayudaendo.shared.cycle.CycleForecast
import com.ayudaendo.shared.cycle.CycleProfile
import com.ayudaendo.shared.model.CyclePhase
import com.ayudaendo.shared.model.RiskWindow
import com.ayudaendo.shared.model.TrafficLight

/**
 * What Home shows. [days] has one entry per cycle day since the current cycle start (index 0 = day 1); `null` = not
 * logged. [today] is the stored status when there is a check-in today, otherwise the engine's projection, and then
 * [todayProjected] is true. [riskWindow] days are offsets from today.
 */
data class HomeRingState(
    val dayOfCycle: Int,
    val days: List<TrafficLight?>,
    val today: TrafficLight,
    val todayProjected: Boolean,
    val phase: CyclePhase,
    val riskWindow: RiskWindow,
    val lowConfidence: Boolean,
    val overdue: Boolean,
    /** The cycle runs past the longest plausible length, so the recorded last period is likely stale. */
    val longOverdue: Boolean = false,
) {
    /** The status of ring segment [index], or `null` when not logged or outside the ring (Swift-friendly). */
    fun dayStatus(index: Int): TrafficLight? = days.getOrNull(index)
}

object HomeRing {
    /** Below this the forecast is labelled as an initial estimate. */
    const val LOW_CONFIDENCE: Double = 0.5

    /** Longest cycle the engine accepts as plausible. */
    val MAX_RING_DAYS: Int = CycleProfile.CYCLE_LENGTH_RANGE.last

    fun isLowConfidence(confidenceScore: Double): Boolean = confidenceScore < LOW_CONFIDENCE

    /**
     * [stored] maps epoch days to the stored traffic light of that day's check-in. Never throws.
     *
     * An overdue cycle is longer than the estimate: the ring grows so today keeps its segment, but never past the
     * longest plausible cycle (a stale last period must not draw hundreds of segments). The stored status also covers
     * what the engine cannot see (e.g. a note-only emergency is RED).
     */
    fun state(forecast: CycleForecast, today: Int, stored: Map<Int, TrafficLight>): HomeRingState {
        val cycleDay = forecast.state.cycleDay
        val ringLength = minOf(maxOf(forecast.estimatedCycleLength, cycleDay), MAX_RING_DAYS)
        val observed = stored[today]
        return HomeRingState(
            dayOfCycle = cycleDay,
            days = (0 until ringLength).map { index -> stored[forecast.cycleStart + index] },
            today = observed ?: forecast.state.trafficLightStatus,
            todayProjected = observed == null,
            phase = forecast.state.currentPhase,
            riskWindow = forecast.state.projectedRiskWindow,
            lowConfidence = isLowConfidence(forecast.state.confidenceScore),
            overdue = forecast.isOverdue,
            longOverdue = cycleDay > MAX_RING_DAYS,
        )
    }
}
