package com.ayudaendo.app.data

import com.ayudaendo.app.data.db.Converters
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/**
 * The text stored on the device is a persisted format: these literals must only change together with a
 * Room migration.
 */
class ConvertersFormatTest {
    private val converters = Converters()

    @Test
    fun datesAreStoredAsIsoText() {
        assertEquals("2026-11-28", converters.dateToText(LocalDate.of(2026, 11, 28)))
        assertEquals(LocalDate.of(2026, 1, 5), converters.textToDate("2026-01-05"))
    }
}
