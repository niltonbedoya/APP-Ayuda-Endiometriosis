package com.ayudaendo.shared.reminder

import com.ayudaendo.shared.export.CivilDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** S3: a log entry is written only on "Hecho", once per occurrence, and can be undone the same day. S4: the PDF rows. */
class ReminderLogTest {
    private val monday = CivilDate.epochDay(2026, 11, 30)!!
    private val agua = Reminder("a", "Agua", listOf(480, 1200), listOf(1, 2, 3, 4, 5, 6, 7), AlertOffset.MIN_10)
    private val morning = ReminderSchedule.occurrences(agua, monday).first()

    private fun entry(id: String, day: Int, minute: Int, name: String = id, markedDay: Int = day, markedMinute: Int = minute) =
        ReminderLogEntry(id, name, day, minute, markedDay, markedMinute)

    @Test
    fun anEntryKeepsTheNameAtThatMomentTheScheduledMomentAndTheMarkedMoment() {
        val e = ReminderLog.entry(morning, monday, 487)

        assertEquals(ReminderLogEntry("a", "Agua", monday, 480, monday, 487), e)
        assertEquals(morning.key, e.key)
    }

    @Test
    fun markingTheSameOccurrenceTwiceKeepsTheFirstEntry() {
        val once = ReminderLog.mark(emptyList(), morning, monday, 481)
        val twice = ReminderLog.mark(once, morning, monday, 500)

        assertEquals(once, twice)
        assertEquals(481, twice.single().markedMinute)
    }

    @Test
    fun anEntryCanBeUndoneOnlyOnItsScheduledDay() {
        val e = ReminderLog.entry(morning, monday, 481)

        assertTrue(ReminderLog.canUndo(e, monday))
        assertFalse(ReminderLog.canUndo(e, monday + 1))
        assertFalse(ReminderLog.canUndo(e, monday - 1))
    }

    @Test
    fun undoRemovesTheEntrySameDayAndKeepsItLater() {
        val log = ReminderLog.mark(emptyList(), morning, monday, 481)

        assertEquals(emptyList(), ReminderLog.undo(log, morning.key, monday))
        assertEquals(log, ReminderLog.undo(log, morning.key, monday + 1))
        assertEquals(log, ReminderLog.undo(log, "other:1:1", monday))
    }

    @Test
    fun theDayListPairsEachOccurrenceWithItsEntry() {
        val log = ReminderLog.mark(emptyList(), morning, monday, 481)

        val items = ReminderLog.dayItems(listOf(agua), log, monday)

        assertEquals(listOf(480, 1200), items.map { it.occurrence.minuteOfDay })
        assertEquals(log.single(), items[0].entry)
        assertNull(items[1].entry)
        assertTrue(items[0].done)
        assertFalse(items[1].done)
    }

    @Test
    fun theExportDefaultsToTheLastNinetyDaysTodayIncluded() {
        assertEquals(90, ReminderExportRules.DEFAULT_DAYS)
        assertEquals(monday - 89, ReminderExportRules.defaultFrom(monday))
    }

    @Test
    fun exportRowsAreInsideTheRangeSortedByDateThenTimeOneRowPerOccurrence() {
        val rows = ReminderExportRules.rows(
            monday,
            monday + 1,
            listOf(
                entry("b", monday + 1, 480),
                entry("a", monday, 1200),
                entry("z", monday - 1, 480),
                entry("b", monday, 480, name = "Zumo"),
                entry("a", monday, 480, name = "Agua"),
                entry("a", monday, 1200, markedMinute = 1300),
                entry("c", monday + 2, 0),
            ),
        )

        assertEquals(
            listOf("a:$monday:480", "b:$monday:480", "a:$monday:1200", "b:${monday + 1}:480"),
            rows.map { it.key },
        )
        assertEquals(1200, rows[2].markedMinute) // the first entry of an occurrence wins
        assertEquals(emptyList(), ReminderExportRules.rows(monday + 1, monday, rows))
    }

    @Test
    fun theColumnsAreDateScheduledTimeNameAndMarkedTimeWithNoAggregate() {
        assertEquals(listOf("date", "scheduled_time", "name", "marked_time"), ReminderExportRules.COLUMNS)
        assertEquals(
            listOf("2026-11-30", "08:00", "Agua", "08:07"),
            ReminderExportRules.cells(entry("a", monday, 480, name = "Agua", markedMinute = 487)),
        )
    }

    @Test
    fun aMarkedTimeOnAnotherDayCarriesItsDate() {
        val lateMark = entry("a", monday, 1430, name = "Agua", markedDay = monday + 1, markedMinute = 15)

        assertEquals(listOf("2026-11-30", "23:50", "Agua", "2026-12-01 00:15"), ReminderExportRules.cells(lateMark))
    }
}
