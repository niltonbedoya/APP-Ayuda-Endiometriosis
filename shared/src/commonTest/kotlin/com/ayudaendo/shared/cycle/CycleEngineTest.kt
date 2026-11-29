package com.ayudaendo.shared.cycle

import com.ayudaendo.shared.checkIn
import com.ayudaendo.shared.model.FlowLevel
import com.ayudaendo.shared.model.CyclePhase
import com.ayudaendo.shared.model.Intensity
import com.ayudaendo.shared.model.LowEnergyWindow
import com.ayudaendo.shared.model.TrafficLight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** cycle-engine-v1 §1, §4, §5 and §6 end to end. */
class CycleEngineTest {
    private val b = 20_454 // 2026-01-01
    private val profile = CycleProfile(averageCycleLength = 28, periodLength = 5)

    private fun forecast(today: Int, starts: List<Int>, checkIns: List<DatedCheckIn> = emptyList()): CycleForecast =
        assertNotNull(CycleEngine.forecast(CycleInput(today, profile, starts, checkIns)))

    @Test
    fun noKnownPeriodStartGivesNoForecast() {
        assertNull(CycleEngine.forecast(CycleInput(b, profile)))
        assertNull(CycleEngine.forecast(CycleInput(b, profile, periodStarts = listOf(b + 1))))
    }

    @Test
    fun coldStartUsesTheProfileAndThePriorOnly() {
        val result = forecast(today = b + 9, starts = listOf(b))
        assertEquals(10, result.state.cycleDay)
        assertEquals(CyclePhase.FOLLICULAR, result.state.currentPhase)
        assertEquals(0.2, result.state.estimateConfidence)
        assertEquals(28, result.estimatedCycleLength)
        assertEquals(0, result.completeCycles)
        assertEquals(TrafficLight.GREEN, result.state.trafficLightStatus)
        assertFalse(result.trafficLightObserved)
        assertEquals((11..24).toList(), result.projection.map { it.cycleDay })
        assertEquals(LowEnergyWindow(1, 14, Intensity.LOW), result.state.projectedLowEnergyWindow)
    }

    @Test
    fun projectionWrapsIntoTheNextExpectedCycle() {
        val result = forecast(today = b + 24, starts = listOf(b))
        assertEquals(listOf(26, 27, 28) + (1..11).toList(), result.projection.map { it.cycleDay })
        assertEquals((1..14).toList(), result.projection.map { it.offset })
        assertEquals((b + 25..b + 38).toList(), result.projection.map { it.epochDay })
        assertEquals(LowEnergyWindow(4, 8, Intensity.HIGH), result.state.projectedLowEnergyWindow)
        assertEquals(Intensity.MEDIUM, result.projection.first().intensity)
    }

    @Test
    fun lastExpectedDayIsNotOverdueAndWrapsOnTheNextOffset() {
        val result = forecast(today = b + 27, starts = listOf(b))
        assertEquals(28, result.state.cycleDay)
        assertFalse(result.isOverdue)
        assertEquals((1..14).toList(), result.projection.map { it.cycleDay })
    }

    @Test
    fun firstDayAfterTheExpectedLengthIsOverdueAndCountsStraightThrough() {
        val result = forecast(today = b + 28, starts = listOf(b))
        assertEquals(29, result.state.cycleDay)
        assertTrue(result.isOverdue)
        assertEquals((30..43).toList(), result.projection.map { it.cycleDay })
    }

    @Test
    fun overdueCycleKeepsCountingInTheLutealPhaseWithLowerConfidence() {
        val result = forecast(today = b + 84 + 32, starts = listOf(b, b + 28, b + 56, b + 84))
        assertEquals(33, result.state.cycleDay)
        assertTrue(result.isOverdue)
        assertEquals(CyclePhase.LUTEAL, result.state.currentPhase)
        assertEquals(0.38, result.state.estimateConfidence)
        assertEquals((34..47).toList(), result.projection.map { it.cycleDay })
        assertTrue(result.projection.all { it.phase == CyclePhase.LUTEAL })
        assertEquals(LowEnergyWindow(1, 14, Intensity.MEDIUM), result.state.projectedLowEnergyWindow)
        assertEquals(TrafficLight.YELLOW, result.state.trafficLightStatus)
    }

    @Test
    fun todaysCheckInDecidesTheTrafficLight() {
        val result = forecast(today = b + 9, starts = listOf(b), checkIns = listOf(DatedCheckIn(b + 9, checkIn(pain = 8))))
        assertEquals(TrafficLight.RED, result.state.trafficLightStatus)
        assertTrue(result.trafficLightObserved)
    }

    @Test
    fun withoutACheckInTodayTheStatusIsProjected() {
        val result = forecast(today = b + 1, starts = listOf(b), checkIns = listOf(DatedCheckIn(b, checkIn(pain = 0))))
        // Day 2: menstrual prior 600 blended with one calm cycle: (1·0 + 3·600·1) / 4 = 450 → MEDIUM.
        assertEquals(450, result.today.riskScore)
        assertEquals(0, result.today.offset)
        assertEquals(TrafficLight.YELLOW, result.state.trafficLightStatus)
        assertFalse(result.trafficLightObserved)
    }

    @Test
    fun periodStartIsDetectedFromCheckIns() {
        val history = listOf(DatedCheckIn(b + 3, checkIn(bleeding = FlowLevel.MODERATE)))
        val result = forecast(today = b + 5, starts = emptyList(), checkIns = history)
        assertEquals(b + 3, result.cycleStart)
        assertEquals(3, result.state.cycleDay)
        assertEquals(listOf(b + 3), result.periodStarts)
    }

    @Test
    fun entriesAfterTodayAreIgnored() {
        val future = listOf(DatedCheckIn(b + 12, checkIn(pain = 9, bleeding = FlowLevel.HEAVY)))
        val result = forecast(today = b + 9, starts = listOf(b, b + 11), checkIns = future)
        assertEquals(listOf(b), result.periodStarts)
        assertEquals(10, result.state.cycleDay)
        assertEquals(forecast(today = b + 9, starts = listOf(b)), result)
    }

    @Test
    fun duplicateCheckInDaysAreRejected() {
        assertFailsWith<IllegalArgumentException> {
            CycleInput(b, profile, checkIns = listOf(DatedCheckIn(b, checkIn()), DatedCheckIn(b, checkIn(pain = 3))))
        }
    }

    @Test
    fun profileRanges() {
        CycleProfile(21, 2)
        CycleProfile(45, 10)
        assertFailsWith<IllegalArgumentException> { CycleProfile(20, 5) }
        assertFailsWith<IllegalArgumentException> { CycleProfile(46, 5) }
        assertFailsWith<IllegalArgumentException> { CycleProfile(28, 1) }
        assertFailsWith<IllegalArgumentException> { CycleProfile(28, 11) }
    }
}
