package com.ayudaendo.shared.reminder

import com.ayudaendo.shared.export.CivilDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** S2: a reminder has a trimmed, required name of at most 60 characters, one or more times and one or more days. */
class ReminderRulesTest {
    private fun validate(
        name: String = "Agua",
        times: List<Int> = listOf(480),
        days: List<Int> = listOf(1),
        offset: AlertOffset = AlertOffset.AT_TIME,
    ) = ReminderRules.validate("r1", name, times, days, offset)

    @Test
    fun aValidReminderKeepsItsIdOffsetAndTrimmedName() {
        val result = validate(name = "  Paseo corto \n", offset = AlertOffset.MIN_15)

        assertTrue(result.isValid)
        assertEquals(emptyList(), result.errors)
        assertEquals(Reminder("r1", "Paseo corto", listOf(480), listOf(1), AlertOffset.MIN_15), result.reminder)
    }

    @Test
    fun anEmptyOrBlankNameIsRequired() {
        for (blank in listOf("", "   ", "\t\n")) {
            val result = validate(name = blank)
            assertFalse(result.isValid)
            assertNull(result.reminder)
            assertEquals(listOf(ReminderError.NAME_REQUIRED), result.errors)
        }
    }

    @Test
    fun theNameAllowsSixtyCharactersAfterTrimmingAndNotSixtyOne() {
        assertTrue(validate(name = "  " + "a".repeat(60) + "  ").isValid)
        assertEquals(listOf(ReminderError.NAME_TOO_LONG), validate(name = "a".repeat(61)).errors)
    }

    @Test
    fun theNameLengthCountsCodePointsSoAnEmojiIsOneCharacter() {
        val sixty = "🌿".repeat(60) // 60 herb emoji, 120 UTF-16 units
        assertEquals(60, ReminderRules.nameLength(sixty))
        assertTrue(validate(name = sixty).isValid)
        assertEquals(listOf(ReminderError.NAME_TOO_LONG), validate(name = sixty + "a").errors)
    }

    @Test
    fun theNameIsUserContentAndIsNeverCheckedForWords() {
        // S5: the typed name is shown only on the device and is never checked or rewritten.
        assertEquals("Pastilla de las 9", validate(name = "Pastilla de las 9").reminder?.name)
    }

    @Test
    fun timesAreDeduplicatedAndSorted() {
        assertEquals(listOf(60, 480, 1439), validate(times = listOf(1439, 480, 60, 480)).reminder?.times)
        assertEquals(listOf(0, 1439), ReminderRules.normalizedTimes(listOf(1439, 0, 0)))
    }

    @Test
    fun atLeastOneTimeIsRequiredAndEveryTimeMustBeAMinuteOfTheDay() {
        assertEquals(listOf(ReminderError.NO_TIMES), validate(times = emptyList()).errors)
        assertEquals(listOf(ReminderError.TIME_OUT_OF_RANGE), validate(times = listOf(480, 1440)).errors)
        assertEquals(listOf(ReminderError.TIME_OUT_OF_RANGE), validate(times = listOf(-1)).errors)
    }

    @Test
    fun daysAreIsoWeekdaysDeduplicatedAndSortedAndAtLeastOneIsRequired() {
        assertEquals(listOf(1, 3, 7), validate(days = listOf(7, 3, 1, 3)).reminder?.days)
        assertEquals(listOf(ReminderError.NO_DAYS), validate(days = emptyList()).errors)
        assertEquals(listOf(ReminderError.DAY_OUT_OF_RANGE), validate(days = listOf(0, 1)).errors)
        assertEquals(listOf(ReminderError.DAY_OUT_OF_RANGE), validate(days = listOf(8)).errors)
    }

    @Test
    fun everyErrorIsReportedAtOnceInAFixedOrder() {
        val result = ReminderRules.validate("r1", " ", listOf(2000), emptyList(), AlertOffset.AT_TIME)

        assertEquals(listOf(ReminderError.NAME_REQUIRED, ReminderError.TIME_OUT_OF_RANGE, ReminderError.NO_DAYS), result.errors)
    }

    @Test
    fun theAlertIsAtTheTimeOrFiveTenFifteenThirtyOrSixtyMinutesBefore() {
        assertEquals(listOf(0, 5, 10, 15, 30, 60), AlertOffset.entries.map { it.minutesBefore })
        assertEquals(AlertOffset.MIN_30, AlertOffset.fromMinutes(30))
        assertNull(AlertOffset.fromMinutes(20))
    }

    @Test
    fun weekdaysAreIsoMondayOneToSundaySeven() {
        assertEquals(4, ReminderRules.isoDayOfWeek(0)) // 1970-01-01 was a Thursday
        assertEquals(1, ReminderRules.isoDayOfWeek(CivilDate.epochDay(2026, 11, 30)!!))
        assertEquals(7, ReminderRules.isoDayOfWeek(CivilDate.epochDay(2026, 11, 29)!!))
        assertEquals(3, ReminderRules.isoDayOfWeek(-1)) // 1969-12-31, a Wednesday
    }

    @Test
    fun aTimeLabelIsTwentyFourHourHoursAndMinutes() {
        assertEquals("00:00", ReminderRules.timeLabel(0))
        assertEquals("08:05", ReminderRules.timeLabel(485))
        assertEquals("23:59", ReminderRules.timeLabel(1439))
    }
}
