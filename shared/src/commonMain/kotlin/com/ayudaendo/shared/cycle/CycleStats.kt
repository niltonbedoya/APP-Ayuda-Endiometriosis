package com.ayudaendo.shared.cycle

import com.ayudaendo.shared.model.CyclePhase
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt

/** Cycle length, phase and confidence (cycle-engine-v1 §3, §4, §8). */
internal object CycleStats {
    const val MIN_PLAUSIBLE_LENGTH = 15
    const val MAX_PLAUSIBLE_LENGTH = 60
    const val MAX_CYCLES = 6
    private const val LUTEAL_PHASE_DAYS = 14

    /** The most recent plausible lengths between consecutive [starts] (ascending), at most [MAX_CYCLES]. */
    fun completeCycleLengths(starts: List<Int>): List<Int> =
        starts.zipWithNext { a, b -> b - a }
            .filter { it in MIN_PLAUSIBLE_LENGTH..MAX_PLAUSIBLE_LENGTH }
            .takeLast(MAX_CYCLES)

    /** Median, rounding an even count's middle mean half up; [fallback] without lengths. */
    fun estimatedLength(lengths: List<Int>, fallback: Int): Int {
        if (lengths.isEmpty()) return fallback
        val sorted = lengths.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid] + 1) / 2
    }

    fun phaseOf(cycleDay: Int, cycleLength: Int, periodLength: Int): CyclePhase {
        val ovulation = cycleLength - LUTEAL_PHASE_DAYS
        return when {
            cycleDay <= periodLength -> CyclePhase.MENSTRUAL
            cycleDay in ovulation - 1..ovulation + 1 -> CyclePhase.OVULATORY
            cycleDay < ovulation - 1 -> CyclePhase.FOLLICULAR
            else -> CyclePhase.LUTEAL
        }
    }

    /** `(0.2 + 0.1·n) × regularity × overdue`, rounded half up to two decimals; never above 0.8. */
    fun confidence(lengths: List<Int>, overdueDays: Int): Double {
        val n = lengths.size
        val base = 0.2 + 0.1 * n
        val regularity = if (n >= 2) max(0.5, 1 - 2 * coefficientOfVariation(lengths)) else 1.0
        val overdue = max(0.5, 1 - 0.05 * overdueDays)
        return floor(base * regularity * overdue * 100 + 0.5) / 100
    }

    /** Population standard deviation over the mean. */
    private fun coefficientOfVariation(lengths: List<Int>): Double {
        val mean = lengths.sum().toDouble() / lengths.size
        val variance = lengths.sumOf { (it - mean) * (it - mean) } / lengths.size
        return sqrt(variance) / mean
    }
}
