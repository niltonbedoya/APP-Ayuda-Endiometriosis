package com.ayudaendo.app.data

import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.data.db.AppDatabase
import com.ayudaendo.app.data.db.RoomPersonalReminderRepository
import com.ayudaendo.app.data.db.RoomReminderLogRepository
import com.ayudaendo.app.data.reminder.AlarmManagerReminderAlarms
import com.ayudaendo.app.data.reminder.ReminderIntents
import com.ayudaendo.app.domain.reminder.DeleteReminderUseCase
import com.ayudaendo.app.domain.reminder.SaveReminderUseCase
import com.ayudaendo.app.fakes.MutableClock
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.shared.reminder.AlertOffset
import com.ayudaendo.shared.reminder.Reminder
import com.ayudaendo.shared.reminder.ReminderError
import com.ayudaendo.shared.reminder.ReminderLogEntry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import java.time.ZoneId
import java.time.LocalDateTime

/**
 * S3 scheduling: one pending alarm per reminder, for its next alert, at the local wall-clock moment in the device's
 * current zone. The clock is fixed at Saturday 2026-11-28 10:00.
 */
@RunWith(AndroidJUnit4::class)
class ReminderAlarmsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = MutableClock()
    private var zone: ZoneId = ZoneId.of("UTC")
    private lateinit var db: AppDatabase
    private lateinit var reminders: RoomPersonalReminderRepository
    private lateinit var alarms: AlarmManagerReminderAlarms
    private val shadow get() = shadowOf(context.getSystemService(AlarmManager::class.java))
    private val today = Math.toIntExact(TODAY.toEpochDay())

    @Before
    fun setUp() {
        db = AppDatabase.create(context, name = null, openHelperFactory = null)
        reminders = RoomPersonalReminderRepository(db.personalReminderDao())
        alarms = AlarmManagerReminderAlarms(context, reminders, clock) { zone }
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @After
    fun tearDown() {
        db.close()
        ShadowAlarmManager.reset()
    }

    private fun at(date: String, time: String, zoneId: String = "UTC"): Long =
        LocalDateTime.parse("${date}T$time").atZone(ZoneId.of(zoneId)).toInstant().toEpochMilli()

    private fun reminder(id: String = "r-1", times: List<Int> = listOf(510), days: List<Int> = (1..7).toList(), offset: AlertOffset = AlertOffset.AT_TIME) =
        Reminder(id, "Paseo", times, days, offset)

    @Test
    fun theNextAlertIsScheduledAtItsLocalMomentMinusTheOffset() {
        alarms.schedule(reminder(offset = AlertOffset.MIN_10))

        // 08:30 today has passed at 10:00, so tomorrow at 08:20.
        assertEquals(listOf(at("2026-11-29", "08:20")), shadow.scheduledAlarms.map { it.triggerAtMs })
        assertEquals(AlarmManager.RTC_WAKEUP, shadow.scheduledAlarms.single().type)
    }

    @Test
    fun anAlertThatCrossesMidnightFiresOnThePreviousDay() {
        // Sunday 00:20 with a one-hour alert: Saturday (today) at 23:20.
        alarms.schedule(reminder(times = listOf(20), days = listOf(7), offset = AlertOffset.MIN_60))

        assertEquals(listOf(at("2026-11-28", "23:20")), shadow.scheduledAlarms.map { it.triggerAtMs })
    }

    @Test
    fun theAlertFollowsTheDeviceTimeZone() {
        zone = ZoneId.of("Europe/Madrid")
        // 10:00 UTC is 11:00 in Madrid; 12:00 Madrid time today is 11:00 UTC.
        alarms.schedule(reminder(times = listOf(720)))

        assertEquals(listOf(at("2026-11-28", "12:00", "Europe/Madrid")), shadow.scheduledAlarms.map { it.triggerAtMs })
    }

    @Test
    fun exactAlarmsAreUsedWhenAllowedAndTheAlertStillFiresWhenTheyAreNot() {
        alarms.schedule(reminder())
        val exact = shadow.scheduledAlarms.single()
        assertTrue(alarms.exactAlarmsAllowed())
        assertEquals(ShadowAlarmManager.WINDOW_EXACT, exact.windowLengthMs)
        assertTrue(exact.isAllowWhileIdle)

        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        alarms.schedule(reminder())
        val inexact = shadow.scheduledAlarms.single()
        assertFalse(alarms.exactAlarmsAllowed())
        assertNotEquals(ShadowAlarmManager.WINDOW_EXACT, inexact.windowLengthMs)
        assertTrue(inexact.isAllowWhileIdle)
        assertEquals(exact.triggerAtMs, inexact.triggerAtMs)
    }

    @Test
    fun eachReminderKeepsOnePendingAlarmThatCarriesItsOccurrence() {
        alarms.schedule(reminder("r-1"))
        alarms.schedule(reminder("r-1", times = listOf(1_200)))
        alarms.schedule(reminder("r-2", times = listOf(660)))

        val byId = shadow.scheduledAlarms.associateBy { ReminderIntents.reminderIdOf(shadowOf(it.operation).savedIntent) }
        assertEquals(setOf("r-1", "r-2"), byId.keys)
        assertEquals(at("2026-11-28", "20:00"), byId.getValue("r-1").triggerAtMs)
        val intent = shadowOf(byId.getValue("r-2").operation).savedIntent
        assertEquals(ReminderIntents.Target("r-2", today, 660, today, 660), ReminderIntents.alertOf(intent))
    }

    @Test
    fun scheduleAfterStartsStrictlyAfterTheGivenMoment() {
        alarms.scheduleAfter(reminder(times = listOf(510, 1_200)), today, 510)

        assertEquals(listOf(at("2026-11-28", "20:00")), shadow.scheduledAlarms.map { it.triggerAtMs })
    }

    @Test
    fun savingSchedulesAndDeletingCancelsAndKeepsTheLog() = runTest {
        val log = RoomReminderLogRepository(db.reminderLogDao())
        val save = SaveReminderUseCase(reminders, alarms)
        val delete = DeleteReminderUseCase(reminders, alarms)

        assertTrue(save("r-1", "  Paseo  ", listOf(1_200, 510, 510), listOf(5, 1), AlertOffset.MIN_5).isValid)
        assertEquals(Reminder("r-1", "Paseo", listOf(510, 1_200), listOf(1, 5), AlertOffset.MIN_5), reminders.get("r-1"))
        // Saturday: the next one is Monday 08:25.
        assertEquals(listOf(at("2026-11-30", "08:25")), shadow.scheduledAlarms.map { it.triggerAtMs })

        save("r-1", "Paseo", listOf(1_200), listOf(6), AlertOffset.AT_TIME)
        assertEquals(listOf(at("2026-11-28", "20:00")), shadow.scheduledAlarms.map { it.triggerAtMs })

        log.add(ReminderLogEntry("r-1", "Paseo", today - 1, 1_200, today - 1, 1_201))
        delete("r-1")
        assertEquals(emptyList<Any>(), shadow.scheduledAlarms)
        assertEquals(1, log.observeDay(today - 1).first().size)
    }

    @Test
    fun anInvalidReminderIsNeitherSavedNorScheduled() = runTest {
        val validation = SaveReminderUseCase(reminders, alarms)("r-1", "   ", emptyList(), emptyList(), AlertOffset.AT_TIME)

        assertEquals(listOf(ReminderError.NAME_REQUIRED, ReminderError.NO_TIMES, ReminderError.NO_DAYS), validation.errors)
        assertEquals(emptyList<Reminder>(), reminders.getAll())
        assertEquals(emptyList<Any>(), shadow.scheduledAlarms)
    }

    @Test
    fun rescheduleAllFollowsAClockChangeAndCancelAllRemovesEveryAlarm() = runTest {
        reminders.save(reminder("r-1"))
        reminders.save(reminder("r-2", times = listOf(1_200)))
        alarms.rescheduleAll()
        assertEquals(setOf(at("2026-11-29", "08:30"), at("2026-11-28", "20:00")), shadow.scheduledAlarms.map { it.triggerAtMs }.toSet())

        clock.advanceDays(1)
        zone = ZoneId.of("America/Bogota")
        alarms.rescheduleAll()
        // 2026-11-29 10:00 UTC is 05:00 in Bogotá: today's 08:30 and 20:00 there.
        assertEquals(
            setOf(at("2026-11-29", "08:30", "America/Bogota"), at("2026-11-29", "20:00", "America/Bogota")),
            shadow.scheduledAlarms.map { it.triggerAtMs }.toSet(),
        )

        alarms.cancelAll()
        assertEquals(emptyList<Any>(), shadow.scheduledAlarms)
    }
}
