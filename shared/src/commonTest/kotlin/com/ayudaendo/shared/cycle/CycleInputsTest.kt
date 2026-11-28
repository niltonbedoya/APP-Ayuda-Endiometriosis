package com.ayudaendo.shared.cycle

import com.ayudaendo.shared.checkIn
import com.ayudaendo.shared.model.BleedingLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class CycleInputsTest {
    private val today = 20_000

    @Test
    fun theProfileLastPeriodAndCheckInsBecomeTheEngineInput() {
        val bleeding = DatedCheckIn(today - 2, checkIn(bleeding = BleedingLevel.MODERATE))
        val calm = DatedCheckIn(today, checkIn())

        val input = CycleInputs.fromProfile(today, lastPeriodStart = today - 10, cycleLength = 30, periodLength = 4, checkIns = listOf(bleeding, calm))

        assertEquals(CycleInput(today, CycleProfile(30, 4), listOf(today - 10), listOf(bleeding, calm)), input)
    }

    @Test
    fun profileValuesOutsideTheEngineRangesAreClampedInsteadOfThrowing() {
        val input = CycleInputs.fromProfile(today, today - 3, cycleLength = 99, periodLength = 0, checkIns = emptyList())
        assertEquals(CycleProfile(CycleProfile.CYCLE_LENGTH_RANGE.last, CycleProfile.PERIOD_LENGTH_RANGE.first), input.profile)

        val low = CycleInputs.fromProfile(today, today - 3, cycleLength = 1, periodLength = 50, checkIns = emptyList())
        assertEquals(CycleProfile(CycleProfile.CYCLE_LENGTH_RANGE.first, CycleProfile.PERIOD_LENGTH_RANGE.last), low.profile)
    }

    @Test
    fun aDuplicatedDayKeepsTheFirstCheckInInsteadOfThrowing() {
        val first = DatedCheckIn(today, checkIn(pain = 1))
        val second = DatedCheckIn(today, checkIn(pain = 9))

        assertEquals(listOf(first), CycleInputs.fromProfile(today, today - 3, 28, 5, listOf(first, second)).checkIns)
    }

    @Test
    fun theForecastIsNullWithoutAPeriodStartOnOrBeforeToday() {
        assertNull(CycleInputs.forecast(today, lastPeriodStart = today + 1, cycleLength = 28, periodLength = 5, checkIns = emptyList()))
        val forecast = assertNotNull(CycleInputs.forecast(today, lastPeriodStart = today - 4, cycleLength = 28, periodLength = 5, checkIns = emptyList()))
        assertEquals(5, forecast.state.cycleDay)
    }

    @Test
    fun theLookbackCoversAboutSixCycles() {
        assertEquals(180, CycleInputs.LOOKBACK_DAYS)
    }
}
