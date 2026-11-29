package com.ayudaendo.shared.export

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CivilDateTest {
    @Test
    fun civilDatesMatchTheEpochAndRejectImpossibleDays() {
        assertEquals(0, CivilDate.epochDay(1970, 1, 1))
        assertEquals(20_454, CivilDate.epochDay(2026, 1, 1))
        assertEquals(19_782, CivilDate.epochDay(2024, 2, 29))
        assertNull(CivilDate.epochDay(2025, 2, 29))
        assertNull(CivilDate.epochDay(2026, 13, 1))
        assertNull(CivilDate.epochDay(2026, 4, 31))
    }

    @Test
    fun isoDatesRoundTripTheCivilCalendar() {
        assertEquals("1970-01-01", CivilDate.isoDate(0))
        assertEquals("2026-01-01", CivilDate.isoDate(20_454))
        assertEquals("2024-02-29", CivilDate.isoDate(19_782))
        assertEquals("2025-12-31", CivilDate.isoDate(20_453))
        assertEquals("0999-03-01", CivilDate.isoDate(CivilDate.epochDay(999, 3, 1)!!))
        (-1_000..80_000 step 37).forEach { day ->
            val (y, m, d) = CivilDate.isoDate(day).split('-').map(String::toInt)
            assertEquals(day, CivilDate.epochDay(y, m, d), "round trip of $day")
        }
    }
}
