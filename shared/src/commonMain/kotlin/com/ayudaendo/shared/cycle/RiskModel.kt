package com.ayudaendo.shared.cycle

import com.ayudaendo.shared.model.Intensity
import com.ayudaendo.shared.model.LowEnergyWindow

/** History samples around one cycle day: count, pain sum, RED days and distinct cycles they come from. */
internal data class SampleStats(val count: Int, val painSum: Int, val redCount: Int, val cycles: Int) {
    companion object {
        val NONE = SampleStats(0, 0, 0, 0)
    }
}

/** Per-mille risk score, intensity and window (cycle-engine-v1 §5, §7). Integer arithmetic only. */
internal object RiskModel {
    private const val MENSTRUAL_PRIOR = 600
    private const val PREMENSTRUAL_PRIOR = 500
    private const val BASE_PRIOR = 200
    private const val PREMENSTRUAL_DAYS = 3
    private const val MAX_PERSONAL_QUARTERS = 3
    const val HIGH_THRESHOLD = 550
    const val MEDIUM_THRESHOLD = 350

    fun prior(cycleDay: Int, cycleLength: Int, periodLength: Int): Int = when {
        cycleDay <= periodLength -> MENSTRUAL_PRIOR
        cycleDay > cycleLength - PREMENSTRUAL_DAYS -> PREMENSTRUAL_PRIOR
        else -> BASE_PRIOR
    }

    /** `floor((w·(50·pain_sum + 500·red) + (4 − w)·prior·m) / (4·m))` with `w = min(cycles, 3)`; the prior alone without samples. */
    fun score(prior: Int, samples: SampleStats): Int {
        if (samples.count == 0) return prior
        val weight = minOf(samples.cycles, MAX_PERSONAL_QUARTERS)
        val personalTimesCount = 50 * samples.painSum + 500 * samples.redCount
        return (weight * personalTimesCount + (4 - weight) * prior * samples.count) / (4 * samples.count)
    }

    fun intensityOf(score: Int): Intensity = when {
        score >= HIGH_THRESHOLD -> Intensity.HIGH
        score >= MEDIUM_THRESHOLD -> Intensity.MEDIUM
        else -> Intensity.LOW
    }

    /**
     * First contiguous run of the maximum intensity over [horizon]; when everything is LOW,
     * the first contiguous run of the maximum score. [horizon] is ordered by offset.
     */
    fun window(horizon: List<DayProjection>): LowEnergyWindow {
        require(horizon.isNotEmpty()) { "horizon must not be empty" }
        val maxIntensity = horizon.maxOf { it.intensity }
        val maxScore = horizon.maxOf { it.riskScore }
        val matches: (DayProjection) -> Boolean =
            if (maxIntensity == Intensity.LOW) { day -> day.riskScore == maxScore } else { day -> day.intensity == maxIntensity }
        val start = horizon.indexOfFirst(matches)
        val run = horizon.drop(start).takeWhile(matches)
        return LowEnergyWindow(run.first().offset, run.last().offset, maxIntensity)
    }
}
