package com.ayudaendo.shared.scan

import com.ayudaendo.shared.report.CivilDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScanRulesTest {
    private val today = CivilDate.epochDay(2026, 11, 28)!!
    private val body = "Ecografía transvaginal sin hallazgos relevantes en anejos"

    @Test
    fun enoughConfidentTextIsLegibleAndKeepsTheTrimmedLines() {
        val result = ScanRules.evaluate(listOf(RecognizedLine("  Informe  ", 0.9), RecognizedLine(" ", 0.1), RecognizedLine(body, 0.8)), today)
        assertTrue(result.isLegible)
        assertEquals("Informe\n$body", result.text)
    }

    @Test
    fun tooLittleTextIsIllegibleAndCarriesNothing() {
        val result = ScanRules.evaluate(listOf(RecognizedLine("12/03/2026 CA-125", 0.99)), today)
        assertFalse(result.isLegible)
        assertEquals("", result.text)
        assertNull(result.detectedDate)
    }

    @Test
    fun lowConfidenceIsIllegibleEvenWithEnoughText() {
        // The mean is weighted by characters: two equal lines at 0.59 and 0.6 average 0.595, below the threshold.
        assertFalse(ScanRules.evaluate(listOf(RecognizedLine(body, 0.59), RecognizedLine(body, 0.6)), today).isLegible)
        assertTrue(ScanRules.evaluate(listOf(RecognizedLine(body, ScanRules.MIN_CONFIDENCE)), today).isLegible)
        // A short confident line does not lift a long unreadable one.
        assertFalse(ScanRules.evaluate(listOf(RecognizedLine("Informe", 1.0), RecognizedLine(body, 0.5)), today).isLegible)
    }

    @Test
    fun aNotANumberConfidenceIsIllegible() {
        assertFalse(ScanRules.evaluate(listOf(RecognizedLine(body, Double.NaN)), today).isLegible)
    }

    @Test
    fun theFirstValidPastDateIsDetected() {
        val text = "$body\nFecha: 31/02/2026 · revisión 12-03-2026 · cita 2027-01-01"
        val result = ScanRules.evaluate(listOf(RecognizedLine(text, 0.9)), today)
        assertEquals(CivilDate.epochDay(2026, 3, 12), result.detectedDate)
    }

    @Test
    fun anIsoDateIsDetectedAndAFutureDateIsIgnored() {
        assertEquals(CivilDate.epochDay(2025, 6, 9), ScanRules.evaluate(listOf(RecognizedLine("$body 2025-06-09", 0.9)), today).detectedDate)
        assertNull(ScanRules.evaluate(listOf(RecognizedLine("$body 01/01/2027", 0.9)), today).detectedDate)
    }
}
