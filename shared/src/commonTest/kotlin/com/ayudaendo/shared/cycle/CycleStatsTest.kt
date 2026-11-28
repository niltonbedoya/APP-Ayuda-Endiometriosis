package com.ayudaendo.shared.cycle

import com.ayudaendo.shared.model.CyclePhase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** cycle-engine-v1 §3, §4 and §8. */
class CycleStatsTest {
    private fun startsFromLengths(vararg lengths: Int): List<Int> =
        lengths.runningFold(20_454) { day, length -> day + length }

    @Test
    fun lengthsAreDifferencesBetweenConsecutiveStarts() {
        assertEquals(listOf(28, 30, 27), CycleStats.completeCycleLengths(startsFromLengths(28, 30, 27)))
    }

    @Test
    fun implausibleLengthsAreIgnoredAtBothBoundaries() {
        assertEquals(listOf(15, 60), CycleStats.completeCycleLengths(startsFromLengths(14, 15, 60, 61)))
    }

    @Test
    fun onlyTheSixMostRecentPlausibleLengthsCount() {
        assertEquals(List(6) { 30 }, CycleStats.completeCycleLengths(startsFromLengths(20, 30, 30, 30, 10, 30, 30, 30)))
    }

    @Test
    fun medianOfOddCount() {
        assertEquals(28, CycleStats.estimatedLength(listOf(35, 26, 28), fallback = 30))
    }

    @Test
    fun medianOfEvenCountRoundsHalfUp() {
        assertEquals(29, CycleStats.estimatedLength(listOf(30, 28), fallback = 21))
        assertEquals(29, CycleStats.estimatedLength(listOf(29, 28), fallback = 21))
        assertEquals(29, CycleStats.estimatedLength(listOf(26, 28, 30, 31), fallback = 21))
    }

    @Test
    fun noCompleteCycleFallsBackToTheProfile() {
        assertEquals(31, CycleStats.estimatedLength(emptyList(), fallback = 31))
    }

    @Test
    fun phaseBoundaries() {
        val expected = mapOf(
            1 to CyclePhase.MENSTRUAL, 5 to CyclePhase.MENSTRUAL,
            6 to CyclePhase.FOLLICULAR, 12 to CyclePhase.FOLLICULAR,
            13 to CyclePhase.OVULATORY, 14 to CyclePhase.OVULATORY, 15 to CyclePhase.OVULATORY,
            16 to CyclePhase.LUTEAL, 28 to CyclePhase.LUTEAL, 40 to CyclePhase.LUTEAL,
        )
        expected.forEach { (day, phase) -> assertEquals(phase, CycleStats.phaseOf(day, cycleLength = 28, periodLength = 5), "day $day") }
    }

    @Test
    fun menstruationTakesPrecedenceOverAnEarlyOvulation() {
        assertEquals(CyclePhase.MENSTRUAL, CycleStats.phaseOf(2, cycleLength = 15, periodLength = 10))
        assertEquals(CyclePhase.LUTEAL, CycleStats.phaseOf(11, cycleLength = 15, periodLength = 10))
    }

    @Test
    fun confidenceDocumentedExamples() {
        assertEquals(0.2, CycleStats.confidence(emptyList(), overdueDays = 0))
        assertEquals(0.5, CycleStats.confidence(listOf(28, 28, 28), overdueDays = 0))
        assertEquals(0.42, CycleStats.confidence(listOf(24, 32, 28, 36), overdueDays = 0))
        assertEquals(0.38, CycleStats.confidence(listOf(28, 28, 28), overdueDays = 5))
    }

    @Test
    fun coldStartConfidenceIsAtMostPointThree() {
        assertTrue(CycleStats.confidence(emptyList(), 0) <= 0.3)
        assertTrue(CycleStats.confidence(listOf(28), 0) <= 0.3)
    }

    @Test
    fun confidenceGrowsWithEveryRegularCycleAndNeverExceedsPointEight() {
        val scores = (0..6).map { n -> CycleStats.confidence(List(n) { 28 }, overdueDays = 0) }
        scores.zipWithNext().forEach { (a, b) -> assertTrue(b > a, "confidence must grow: $scores") }
        assertEquals(0.8, scores.last())
    }

    @Test
    fun confidenceFallsWithIrregularityDownToHalf() {
        val regular = CycleStats.confidence(listOf(28, 28, 28, 28), 0)
        val mild = CycleStats.confidence(listOf(26, 30, 27, 29), 0)
        val wild = CycleStats.confidence(listOf(15, 60, 15, 60), 0)
        assertTrue(regular > mild && mild > wild, "$regular > $mild > $wild")
        assertEquals(0.3, wild) // 0.6 × 0.5
    }

    @Test
    fun confidenceFallsWithEveryOverdueDayDownToHalf() {
        val scores = (0..12).map { CycleStats.confidence(listOf(28, 28, 28), overdueDays = it) }
        scores.zipWithNext().forEach { (a, b) -> assertTrue(b <= a, "confidence must not grow: $scores") }
        assertEquals(0.25, scores[10])
        assertEquals(0.25, scores[12])
    }
}
