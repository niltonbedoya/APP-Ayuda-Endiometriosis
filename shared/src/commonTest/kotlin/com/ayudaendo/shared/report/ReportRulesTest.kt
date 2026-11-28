package com.ayudaendo.shared.report

import com.ayudaendo.shared.checkIn
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.TrafficLight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReportRulesTest {
    private val from = CivilDate.epochDay(2026, 1, 1)!!

    private fun day(offset: Int, pain: Int = 0, light: TrafficLight = TrafficLight.GREEN, bleeding: BleedingLevel = BleedingLevel.NONE, emergency: Boolean = false) =
        ReportDay(from + offset, checkIn(pain = pain, bleeding = bleeding), light, emergency)

    @Test
    fun anEmptyPeriodHasZeroAdherenceAndEmptyWeeks() {
        val summary = ReportRules.summarize(from, from + 9, lastPeriodStart = null, days = emptyList())!!
        assertEquals(10, summary.totalDays)
        assertEquals(0, summary.checkInDays)
        assertEquals(0, summary.adherencePercent)
        assertEquals(listOf(PainWeek(from, 0, null, null), PainWeek(from + 7, 0, null, null)), summary.painWeeks)
    }

    @Test
    fun aReversedPeriodIsNull() {
        assertNull(ReportRules.summarize(from, from - 1, null, emptyList()))
    }

    @Test
    fun countsAdherenceAndWeeksOnlyInsideThePeriodWithTheFirstEntryPerDay() {
        val days = listOf(
            day(-1, pain = 9, light = TrafficLight.RED),
            day(0, pain = 3, light = TrafficLight.YELLOW),
            day(0, pain = 10, light = TrafficLight.RED),
            day(1, pain = 4, light = TrafficLight.YELLOW),
            day(6, pain = 8, light = TrafficLight.RED, emergency = true),
            day(7, pain = 1),
            day(10, pain = 9, light = TrafficLight.RED),
        )
        val summary = ReportRules.summarize(from, from + 9, null, days)!!
        assertEquals(4, summary.checkInDays)
        assertEquals(40, summary.adherencePercent)
        assertEquals(Triple(1, 2, 1), Triple(summary.red, summary.yellow, summary.green))
        assertEquals(listOf(from + 6), summary.emergencyDays)
        // Week 1: 3, 4, 8 -> mean 5.0; week 2: 1.
        assertEquals(listOf(PainWeek(from, 3, 50, 8), PainWeek(from + 7, 1, 10, 1)), summary.painWeeks)
    }

    @Test
    fun theWeeklyMeanRoundsHalfUpToTenths() {
        val summary = ReportRules.summarize(from, from + 6, null, listOf(day(0, pain = 1), day(1, pain = 1), day(2, pain = 2), day(3, pain = 2), day(4, pain = 2), day(5, pain = 2)))!!
        // 10 / 6 = 1.666 -> 1.7
        assertEquals(17, summary.painWeeks.single().meanPainTenths)
        val half = ReportRules.summarize(from, from + 6, null, listOf(day(0, pain = 1), day(1, pain = 2), day(2, pain = 2), day(3, pain = 2)))!!
        // 7 / 4 = 1.75 -> 1.8
        assertEquals(18, half.painWeeks.single().meanPainTenths)
    }

    @Test
    fun periodStartsComeFromTheProfileAndBleedingAndCyclesFromConsecutiveStarts() {
        val days = listOf(
            day(2, bleeding = BleedingLevel.MODERATE),
            day(3, bleeding = BleedingLevel.HEAVY),
            day(30, bleeding = BleedingLevel.LIGHT),
            day(31, bleeding = BleedingLevel.SPOTTING),
        )
        val summary = ReportRules.summarize(from, from + 59, lastPeriodStart = from + 58, days = days)!!
        assertEquals(listOf(from + 2, from + 30, from + 58), summary.periodStarts)
        assertEquals(listOf(28, 28), summary.cycleLengths)
    }

    @Test
    fun aProfileStartOutsideThePeriodIsLeftOut() {
        val summary = ReportRules.summarize(from, from + 20, lastPeriodStart = from + 40, days = listOf(day(5, bleeding = BleedingLevel.LIGHT)))!!
        assertEquals(listOf(from + 5), summary.periodStarts)
        assertEquals(emptyList(), summary.cycleLengths)
    }

    @Test
    fun theDefaultPeriodIsTheLastNinetyDaysTodayIncluded() {
        assertEquals(from - 89, ReportRules.defaultFrom(from))
    }

    @Test
    fun civilDatesMatchTheEpochAndRejectImpossibleDays() {
        assertEquals(0, CivilDate.epochDay(1970, 1, 1))
        assertEquals(20_454, CivilDate.epochDay(2026, 1, 1))
        assertEquals(19_782, CivilDate.epochDay(2024, 2, 29))
        assertNull(CivilDate.epochDay(2025, 2, 29))
        assertNull(CivilDate.epochDay(2026, 13, 1))
        assertNull(CivilDate.epochDay(2026, 4, 31))
    }
}
