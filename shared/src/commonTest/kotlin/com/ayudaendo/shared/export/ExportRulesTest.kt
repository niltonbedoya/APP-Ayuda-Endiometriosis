package com.ayudaendo.shared.export

import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.report.CivilDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** R4 (M2): "Exportar mis registros" lists the user's own records and never interprets them. */
class ExportRulesTest {
    private val from = CivilDate.epochDay(2026, 1, 1)!!

    private fun day(offset: Int, pain: Int = 2, note: String? = null, light: TrafficLight = TrafficLight.GREEN) =
        ExportDay(from + offset, CheckIn(pain, 3, 1, BleedingLevel.LIGHT), light, note)

    @Test
    fun theHeaderIsFixedAndTheFileStartsWithABomAndEndsEveryLineWithCrLf() {
        assertEquals(listOf("date", "discomfort", "energy", "bloating", "flow_level", "traffic_light", "note"), ExportRules.CSV_COLUMNS)
        val csv = ExportRules.csv(listOf(day(0)))

        assertTrue(csv.startsWith("﻿date,discomfort,energy,bloating,flow_level,traffic_light,note\r\n"))
        assertEquals("﻿date,discomfort,energy,bloating,flow_level,traffic_light,note\r\n2026-01-01,2,3,1,LIGHT,GREEN,\r\n", csv)
    }

    @Test
    fun onlyDaysWithARecordInsideTheRangeAppearAscendingAndTheFirstEntryPerDayWins() {
        val rows = ExportRules.rows(from, from + 9, listOf(day(5, pain = 7), day(-1), day(2), day(5, pain = 1), day(10)))

        assertEquals(listOf(from + 2, from + 5), rows.map { it.epochDay })
        assertEquals(7, rows.last().checkIn.painScore)
    }

    @Test
    fun aReversedRangeHasNoRows() {
        assertEquals(emptyList(), ExportRules.rows(from, from - 1, listOf(day(0))))
    }

    @Test
    fun enumsAreWireNamesAndTheDateIsIso() {
        val row = ExportDay(CivilDate.epochDay(2024, 2, 29)!!, CheckIn(10, 1, 3, BleedingLevel.VERY_HEAVY), TrafficLight.RED, "Día suave")

        assertEquals(listOf("2024-02-29", "10", "1", "3", "VERY_HEAVY", "RED", "Día suave"), ExportRules.cells(row))
    }

    @Test
    fun fieldsAreQuotedByRfc4180() {
        assertEquals("\"uno, dos\"", ExportRules.field("uno, dos"))
        assertEquals("\"dijo \"\"basta\"\"\"", ExportRules.field("dijo \"basta\""))
        assertEquals("\"a\nb\"", ExportRules.field("a\nb"))
        assertEquals("\"a\r\nb\"", ExportRules.field("a\r\nb"))
        assertEquals("tranquila", ExportRules.field("tranquila"))
        assertEquals("", ExportRules.field(""))
    }

    @Test
    fun aCellThatStartsLikeAFormulaIsPrefixedWithAnApostrophe() {
        listOf("=1+1", "+34", "-2", "@SUMA", "\tx").forEach { raw -> assertEquals("'$raw", ExportRules.field(raw), raw) }
        assertEquals("\"'\rx\"", ExportRules.field("\rx"))
        assertEquals("\"'=1,2\"", ExportRules.field("=1,2"))
        assertEquals("a=b", ExportRules.field("a=b"))
    }

    @Test
    fun theDefaultRangeIsTheLastNinetyDaysTodayIncluded() {
        assertEquals(90, ExportRules.DEFAULT_DAYS)
        assertEquals(from - 89, ExportRules.defaultFrom(from))
    }

    @Test
    fun isoDatesRoundTripTheCivilCalendar() {
        assertEquals("1970-01-01", CivilDate.isoDate(0))
        assertEquals("2026-01-01", CivilDate.isoDate(20_454))
        assertEquals("2024-02-29", CivilDate.isoDate(19_782))
        assertEquals("2025-12-31", CivilDate.isoDate(20_453))
        assertEquals("0999-03-01", CivilDate.isoDate(CivilDate.epochDay(999, 3, 1)!!))
    }
}
