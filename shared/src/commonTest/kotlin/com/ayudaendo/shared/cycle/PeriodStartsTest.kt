package com.ayudaendo.shared.cycle

import com.ayudaendo.shared.checkIn
import com.ayudaendo.shared.model.BleedingLevel
import kotlin.test.Test
import kotlin.test.assertEquals

/** cycle-engine-v1 §2. */
class PeriodStartsTest {
    private val b = 20_454 // 2026-01-01

    private fun bleeding(day: Int, level: BleedingLevel = BleedingLevel.LIGHT) = DatedCheckIn(day, checkIn(bleeding = level))

    @Test
    fun bleedingAfterFiveDryDaysIsDetected() {
        val history = listOf(bleeding(b), bleeding(b + 1), bleeding(b + 7)) // dry b+2..b+6
        assertEquals(listOf(b, b + 7), PeriodStarts.detected(history))
    }

    @Test
    fun bleedingWithinFiveDaysOfBleedingIsTheSamePeriod() {
        val history = listOf(bleeding(b), bleeding(b + 5))
        assertEquals(listOf(b), PeriodStarts.detected(history))
    }

    @Test
    fun spottingNeverStartsAPeriodNorCountsAsBleeding() {
        val history = listOf(
            bleeding(b - 2, BleedingLevel.SPOTTING),
            bleeding(b - 1, BleedingLevel.SPOTTING),
            bleeding(b, BleedingLevel.MODERATE),
            DatedCheckIn(b + 1, checkIn()),
        )
        assertEquals(listOf(b), PeriodStarts.detected(history))
    }

    @Test
    fun everyLevelFromLightUpIsBleeding() {
        listOf(BleedingLevel.LIGHT, BleedingLevel.MODERATE, BleedingLevel.HEAVY, BleedingLevel.VERY_HEAVY).forEach {
            assertEquals(listOf(b), PeriodStarts.detected(listOf(bleeding(b, it))), "level $it")
        }
        assertEquals(emptyList(), PeriodStarts.detected(listOf(bleeding(b, BleedingLevel.SPOTTING))))
    }

    @Test
    fun explicitStartWinsOverNearbyDetection() {
        val history = (0..4).map { bleeding(b + it) }
        assertEquals(listOf(b + 2), PeriodStarts.resolve(listOf(b + 2), history))
    }

    @Test
    fun detectionCloserThanFifteenDaysToAKeptStartIsDropped() {
        val history = listOf(bleeding(b), bleeding(b + 14), bleeding(b + 29), bleeding(b + 44))
        // b+14 is 14 days after b; b+29 is 15 days after b; b+44 is 15 days after b+29.
        assertEquals(listOf(b, b + 29, b + 44), PeriodStarts.resolve(emptyList(), history))
    }

    @Test
    fun explicitStartsAreAlwaysKeptSortedAndUnique() {
        assertEquals(listOf(b, b + 10), PeriodStarts.resolve(listOf(b + 10, b, b), emptyList()))
    }

    @Test
    fun detectionNearALaterExplicitStartIsDropped() {
        val history = listOf(bleeding(b + 26))
        assertEquals(listOf(b, b + 28), PeriodStarts.resolve(listOf(b, b + 28), history))
    }
}
