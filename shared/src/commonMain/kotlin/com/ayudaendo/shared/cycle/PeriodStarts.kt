package com.ayudaendo.shared.cycle

import com.ayudaendo.shared.model.BleedingLevel
import kotlin.math.abs

/** Period starts from explicit marks and check-ins (cycle-engine-v1 §2). */
internal object PeriodStarts {
    /** Smallest plausible cycle (15) minus the longest period (10). */
    const val MIN_DRY_DAYS = 5

    private val BLEEDING = setOf(BleedingLevel.LIGHT, BleedingLevel.MODERATE, BleedingLevel.HEAVY, BleedingLevel.VERY_HEAVY)

    /** Bleeding days with no bleeding day in the [MIN_DRY_DAYS] before them, ascending. */
    fun detected(checkIns: List<DatedCheckIn>): List<Int> {
        val bleedingDays = checkIns.filter { it.checkIn.bleedingLevel in BLEEDING }.map { it.epochDay }.toSet()
        return bleedingDays.sorted().filter { day -> (day - MIN_DRY_DAYS until day).none { it in bleedingDays } }
    }

    /**
     * Every explicit start, plus each detected start at least [CycleStats.MIN_PLAUSIBLE_LENGTH] days away
     * from every start already kept. Ascending, unique.
     */
    fun resolve(explicit: List<Int>, checkIns: List<DatedCheckIn>): List<Int> {
        val kept = explicit.toMutableSet()
        detected(checkIns).forEach { candidate ->
            if (kept.all { abs(candidate - it) >= CycleStats.MIN_PLAUSIBLE_LENGTH }) kept += candidate
        }
        return kept.sorted()
    }
}
