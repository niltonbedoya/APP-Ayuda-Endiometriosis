package com.ayudaendo.app.domain

import com.ayudaendo.app.domain.cycle.CycleCalculator
import com.ayudaendo.app.domain.cycle.CycleWindow
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.fakes.sampleProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CycleCalculatorTest {
    private val start = TODAY.minusDays(22)
    private val profile = sampleProfile(lastPeriodStart = start)

    @Test
    fun firstDayIsDayOne() {
        assertEquals(CycleWindow(start, 1, 28), CycleCalculator.windowFor(profile, start))
    }

    @Test
    fun countsDaysWithinTheCycle() {
        val window = CycleCalculator.windowFor(profile, TODAY)
        assertEquals(CycleWindow(start, 23, 28), window)
        assertEquals(start.plusDays(27), window?.end)
        assertEquals(TODAY, window?.dateOfDay(23))
    }

    @Test
    fun rollsOverIntoTheNextEstimatedCycle() {
        assertEquals(CycleWindow(start.plusDays(28), 1, 28), CycleCalculator.windowFor(profile, start.plusDays(28)))
        assertEquals(CycleWindow(start.plusDays(56), 3, 28), CycleCalculator.windowFor(profile, start.plusDays(58)))
    }

    @Test
    fun datesBeforeTheLastPeriodHaveNoWindow() {
        assertNull(CycleCalculator.windowFor(profile, start.minusDays(1)))
    }
}
