package com.ayudaendo.shared.reminder

import com.ayudaendo.shared.export.CivilDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** S2, S3: the occurrences of a day and the alert moments, in local wall-clock time. */
class ReminderScheduleTest {
    private val monday = CivilDate.epochDay(2026, 11, 30)!!
    private val everyDay = listOf(1, 2, 3, 4, 5, 6, 7)

    private fun reminder(
        id: String,
        times: List<Int>,
        days: List<Int> = everyDay,
        offset: AlertOffset = AlertOffset.AT_TIME,
        name: String = id,
    ) = Reminder(id, name, times, days, offset)

    @Test
    fun aDayHasOneOccurrencePerTimeOnlyOnTheChosenWeekdays() {
        val r = reminder("a", listOf(1260, 480), days = listOf(1, 3))

        assertEquals(listOf(480, 1260), ReminderSchedule.occurrences(r, monday).map { it.minuteOfDay })
        assertEquals(emptyList(), ReminderSchedule.occurrences(r, monday + 1))
        assertEquals(2, ReminderSchedule.occurrences(r, monday + 2).size)
    }

    @Test
    fun theAlertIsTheScheduledMinuteMinusTheOffset() {
        val occurrence = ReminderSchedule.occurrences(reminder("a", listOf(480), offset = AlertOffset.MIN_15), monday).single()

        assertEquals(Occurrence("a", "a", monday, 480, monday, 465), occurrence)
    }

    @Test
    fun anAlertBeforeMidnightFallsOnThePreviousDay() {
        val occurrence = ReminderSchedule.occurrences(reminder("a", listOf(20), offset = AlertOffset.MIN_60), monday).single()

        assertEquals(monday, occurrence.epochDay)
        assertEquals(20, occurrence.minuteOfDay)
        assertEquals(monday - 1, occurrence.alertEpochDay)
        assertEquals(1400, occurrence.alertMinuteOfDay) // 23:20 on Sunday
    }

    @Test
    fun anAlertExactlyAtMidnightStaysOnTheSameDay() {
        val occurrence = ReminderSchedule.occurrences(reminder("a", listOf(30), offset = AlertOffset.MIN_30), monday).single()

        assertEquals(monday, occurrence.alertEpochDay)
        assertEquals(0, occurrence.alertMinuteOfDay)
    }

    @Test
    fun theOccurrenceKeyIsTheReminderIdTheDayAndTheMinute() {
        val occurrence = ReminderSchedule.occurrences(reminder("abc", listOf(480)), monday).single()

        assertEquals("abc:$monday:480", occurrence.key)
        assertEquals(occurrence.key, ReminderLog.occurrenceKey("abc", monday, 480))
    }

    @Test
    fun theDayListMergesEveryReminderByTimeThenName() {
        val day = ReminderSchedule.dayOccurrences(
            listOf(reminder("b", listOf(600), name = "Zumo"), reminder("a", listOf(600, 420), name = "Agua")),
            monday,
        )

        assertEquals(listOf("a:420", "a:600", "b:600"), day.map { "${it.reminderId}:${it.minuteOfDay}" })
    }

    @Test
    fun nextAlertsAreStrictlyAfterTheGivenMinuteInOrderAndLimited() {
        val reminders = listOf(
            reminder("a", listOf(480, 1200)),
            reminder("b", listOf(540), offset = AlertOffset.MIN_60), // alert 08:00, same moment as a's 08:00
        )

        val next = ReminderSchedule.nextAlerts(reminders, monday, 480, 4)

        assertEquals(
            listOf("a@$monday/1200", "a@${monday + 1}/480", "b@${monday + 1}/480", "a@${monday + 1}/1200"),
            next.map { "${it.reminderId}@${it.alertEpochDay}/${it.alertMinuteOfDay}" },
        )
        // A tie on the alert moment orders by the scheduled moment, then the reminder id.
        assertEquals(listOf("a", "b"), ReminderSchedule.nextAlerts(reminders, monday, 479, 2).map { it.reminderId })
    }

    @Test
    fun nextAlertsCrossMidnightWhenTheAlertMovesToThePreviousDay() {
        val reminders = listOf(reminder("late", listOf(1430)), reminder("early", listOf(10), offset = AlertOffset.MIN_30))

        val next = ReminderSchedule.nextAlerts(reminders, monday, 1380, 3)

        assertEquals(
            listOf("early@$monday/1420", "late@$monday/1430", "early@${monday + 1}/1420"),
            next.map { "${it.reminderId}@${it.alertEpochDay}/${it.alertMinuteOfDay}" },
        )
        assertEquals(monday + 1, next.first().epochDay)
    }

    @Test
    fun nextAlertsSkipWeekdaysWithoutTheReminderAndFindTheNextWeek() {
        val sundays = reminder("s", listOf(600), days = listOf(7))

        val next = ReminderSchedule.nextAlerts(listOf(sundays), monday, 0, 2)

        assertEquals(listOf(monday + 6, monday + 13), next.map { it.epochDay })
    }

    @Test
    fun nextAlertsRespectTheIosPendingLimit() {
        val busy = reminder("x", (0 until 1440 step 60).toList())

        val next = ReminderSchedule.nextAlerts(listOf(busy), monday, 0, ReminderSchedule.IOS_PENDING_LIMIT)

        assertEquals(64, next.size)
        assertEquals(next.sortedWith(compareBy({ it.alertEpochDay }, { it.alertMinuteOfDay })), next)
    }

    @Test
    fun nextAlertsAreEmptyForNoLimitOrNoSchedulableReminder() {
        val r = reminder("a", listOf(480))
        assertEquals(emptyList(), ReminderSchedule.nextAlerts(listOf(r), monday, 0, 0))
        assertEquals(emptyList(), ReminderSchedule.nextAlerts(emptyList(), monday, 0, 5))
        assertEquals(emptyList(), ReminderSchedule.nextAlerts(listOf(reminder("none", listOf(480), days = emptyList())), monday, 0, 5))
        assertEquals(emptyList(), ReminderSchedule.nextAlerts(listOf(reminder("bad", listOf(5000))), monday, 0, 5))
    }

    @Test
    fun nextAlertIsTheFirstOfOneReminder() {
        val r = reminder("a", listOf(480, 1200))

        assertEquals(1200, ReminderSchedule.nextAlert(r, monday, 480)?.minuteOfDay)
        assertNull(ReminderSchedule.nextAlert(reminder("a", emptyList()), monday, 480))
    }
}
