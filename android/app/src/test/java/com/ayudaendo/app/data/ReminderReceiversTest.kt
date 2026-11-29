package com.ayudaendo.app.data

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.data.db.AppDatabase
import com.ayudaendo.app.data.db.RoomPersonalReminderRepository
import com.ayudaendo.app.data.db.RoomReminderLogRepository
import com.ayudaendo.app.data.reminder.AlarmManagerReminderAlarms
import com.ayudaendo.app.data.reminder.ReminderAlarmReceiver
import com.ayudaendo.app.data.reminder.ReminderAlertHandler
import com.ayudaendo.app.data.reminder.ReminderDoneHandler
import com.ayudaendo.app.data.reminder.ReminderDoneReceiver
import com.ayudaendo.app.data.reminder.ReminderIntents
import com.ayudaendo.app.data.reminder.ReminderNotifier
import com.ayudaendo.app.data.reminder.ReminderRescheduleReceiver
import com.ayudaendo.app.domain.reminder.MarkReminderDoneUseCase
import com.ayudaendo.app.fakes.MutableClock
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.shared.reminder.AlertOffset
import com.ayudaendo.shared.reminder.Reminder
import com.ayudaendo.shared.reminder.ReminderLogEntry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import java.time.ZoneId
import java.time.ZonedDateTime

/** S3: the alert notification, its "Hecho" action and the system broadcasts that reschedule every alert. */
@RunWith(AndroidJUnit4::class)
class ReminderReceiversTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = MutableClock()
    private val utc = ZoneId.of("UTC")
    private lateinit var db: AppDatabase
    private lateinit var reminders: RoomPersonalReminderRepository
    private lateinit var log: RoomReminderLogRepository
    private lateinit var alarms: AlarmManagerReminderAlarms
    private lateinit var alerts: ReminderAlertHandler
    private lateinit var done: ReminderDoneHandler
    private val notifier = ReminderNotifier(context)
    private val today = Math.toIntExact(TODAY.toEpochDay())
    private val notifications get() = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications
    private val scheduled get() = shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.map { it.triggerAtMs }

    @Before
    fun setUp() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        notifier.createChannel()
        db = AppDatabase.create(context, name = null, openHelperFactory = null)
        reminders = RoomPersonalReminderRepository(db.personalReminderDao())
        log = RoomReminderLogRepository(db.reminderLogDao())
        alarms = AlarmManagerReminderAlarms(context, reminders, clock) { utc }
        alerts = ReminderAlertHandler(reminders, log, alarms, notifier, clock) { utc }
        done = ReminderDoneHandler(MarkReminderDoneUseCase(reminders, log, clock), notifier)
    }

    @After
    fun tearDown() {
        db.close()
        ShadowAlarmManager.reset()
    }

    private fun at(time: String, date: String = "2026-11-28"): Long = ZonedDateTime.parse("${date}T$time:00Z").toInstant().toEpochMilli()

    private suspend fun fire(minute: Int, reminderId: String = "r-1", alertMinute: Int = minute) =
        alerts.onAlert(ReminderIntents.alert(context, ReminderIntents.Target(reminderId, today, minute, today, alertMinute)))

    private fun Notification.doneIntent(): Intent = shadowOf(actions.single().actionIntent).savedIntent

    @Test
    fun aFiredAlertShowsTheNameAndTheTimeWithAHechoActionAndSchedulesTheNextAlert() = runTest {
        reminders.save(Reminder("r-1", "Paseo 🌿", listOf(600, 1_200), (1..7).toList(), AlertOffset.MIN_15))

        fire(600, alertMinute = 585)

        val notification = notifications.single()
        assertEquals("Paseo 🌿", notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals("Previsto a las 10:00", notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals(ReminderNotifier.CHANNEL_ID, notification.channelId)
        assertEquals("Hecho", notification.actions.single().title.toString())
        assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
        assertTrue(notification.contentIntent.isActivity)
        // Next: 20:00 minus 15 minutes.
        assertEquals(listOf(at("19:45")), scheduled)
    }

    @Test
    fun theChannelIsCalledRecordatorios() {
        val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(ReminderNotifier.CHANNEL_ID)
        assertEquals("Recordatorios", channel.name.toString())
    }

    @Test
    fun aLateAlertCatchesUpOnTheAlertsOfTheLastMinutesOnly() = runTest {
        // Fired at 10:00 for 08:00: 09:50 is within the catch-up window and fires next, 09:00 is not.
        reminders.save(Reminder("r-1", "Paseo", listOf(480, 540, 590, 1_200), (1..7).toList(), AlertOffset.AT_TIME))

        fire(480)

        assertEquals(listOf(at("09:50")), scheduled)
    }

    @Test
    fun anAlertOfADeletedReminderShowsNothingAndSchedulesNothing() = runTest {
        fire(600)

        assertEquals(emptyList<Notification>(), notifications)
        assertEquals(emptyList<Long>(), scheduled)
    }

    @Test
    fun anOccurrenceAlreadyMarkedInTheAppShowsNoNotificationButTheNextAlertIsScheduled() = runTest {
        reminders.save(Reminder("r-1", "Paseo", listOf(600, 1_200), (1..7).toList(), AlertOffset.AT_TIME))
        log.add(ReminderLogEntry("r-1", "Paseo", today, 600, today, 590))

        fire(600)

        assertEquals(emptyList<Notification>(), notifications)
        assertEquals(listOf(at("20:00")), scheduled)
    }

    @Test
    fun hechoWritesExactlyOneEntryAndASecondTapDoesNotDuplicateIt() = runTest {
        reminders.save(Reminder("r-1", "Paseo", listOf(600), (1..7).toList(), AlertOffset.AT_TIME))
        fire(600)
        val action = notifications.single().doneIntent()
        clock.current = clock.current.plusSeconds(4 * 60)

        assertTrue(done.onDone(action))
        assertFalse(done.onDone(action))

        assertEquals(listOf(ReminderLogEntry("r-1", "Paseo", today, 600, today, 604)), log.observeDay(today).first())
        assertEquals("the notification is dismissed", emptyList<Notification>(), notifications)
    }

    @Test
    fun theReceiversAreDeclaredNotExportedAndRescheduleOnEverySystemChange() {
        val packageManager = context.packageManager
        listOf(ReminderAlarmReceiver::class.java, ReminderDoneReceiver::class.java, ReminderRescheduleReceiver::class.java).forEach { type ->
            val info = packageManager.getReceiverInfo(ComponentName(context, type), PackageManager.ComponentInfoFlags.of(0))
            assertFalse("${type.simpleName} must not be exported", info.exported)
        }
        listOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        ).forEach { action ->
            val receivers = packageManager.queryBroadcastReceivers(Intent(action).setPackage(context.packageName), PackageManager.ResolveInfoFlags.of(0))
            assertTrue("$action is not handled", receivers.any { it.activityInfo.name == ReminderRescheduleReceiver::class.java.name })
        }
    }
}
