package com.ayudaendo.shared.home

import com.ayudaendo.shared.cycle.CycleForecast
import com.ayudaendo.shared.cycle.CycleInputs
import com.ayudaendo.shared.cycle.CycleProfile
import com.ayudaendo.shared.model.TrafficLight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeRingTest {
    private val today = 20_000

    private fun forecast(cycleDay: Int, cycleLength: Int = 28): CycleForecast =
        assertNotNull(CycleInputs.forecast(today, today - (cycleDay - 1), cycleLength, 5, emptyList()))

    @Test
    fun theRingHasOneSegmentPerCycleDayWithTheStoredStatuses() {
        val forecast = forecast(cycleDay = 10)
        val stored = mapOf(forecast.cycleStart to TrafficLight.RED, forecast.cycleStart + 2 to TrafficLight.GREEN)

        val state = HomeRing.state(forecast, today, stored)

        assertEquals(10, state.dayOfCycle)
        assertEquals(forecast.estimatedCycleLength, state.days.size)
        assertEquals(TrafficLight.RED, state.days[0])
        assertNull(state.days[1])
        assertEquals(TrafficLight.GREEN, state.dayStatus(2))
        assertNull(state.dayStatus(999), "an index outside the ring has no status")
        assertEquals(forecast.state.currentPhase, state.phase)
        assertEquals(forecast.state.projectedLowEnergyWindow, state.lowEnergyWindow)
        assertEquals(forecast.isOverdue, state.overdue)
        assertFalse(state.longOverdue)
    }

    @Test
    fun todayIsTheStoredStatusOrElseTheProjection() {
        val forecast = forecast(cycleDay = 10)

        val projected = HomeRing.state(forecast, today, emptyMap())
        assertEquals(forecast.state.trafficLightStatus, projected.today)
        assertTrue(projected.todayProjected)

        val observed = HomeRing.state(forecast, today, mapOf(today to TrafficLight.YELLOW))
        assertEquals(TrafficLight.YELLOW, observed.today)
        assertFalse(observed.todayProjected)
    }

    @Test
    fun anOverdueCycleGrowsTheRingButNeverPastTheLongestPlausibleCycle() {
        val overdue = HomeRing.state(forecast(cycleDay = 35), today, emptyMap())
        assertEquals(35, overdue.days.size)
        assertTrue(overdue.overdue)
        assertFalse(overdue.longOverdue)

        val stale = HomeRing.state(forecast(cycleDay = 60), today, emptyMap())
        assertEquals(CycleProfile.CYCLE_LENGTH_RANGE.last, HomeRing.MAX_RING_DAYS)
        assertEquals(HomeRing.MAX_RING_DAYS, stale.days.size)
        assertTrue(stale.longOverdue)
    }

    @Test
    fun aConfidenceBelowOneHalfIsLabelledAnInitialEstimate() {
        assertEquals(0.5, HomeRing.LOW_CONFIDENCE)
        val forecast = forecast(cycleDay = 10)
        assertEquals(forecast.state.estimateConfidence < 0.5, HomeRing.state(forecast, today, emptyMap()).lowConfidence)
        assertTrue(HomeRing.isLowConfidence(0.49))
        assertFalse(HomeRing.isLowConfidence(0.5))
    }
}
