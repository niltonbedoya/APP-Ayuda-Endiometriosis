package com.ayudaendo.app.data.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.ayudaendo.app.AppContainerOwner
import com.ayudaendo.app.MainActivity
import com.ayudaendo.app.R
import com.ayudaendo.app.domain.port.PersonalReminderRepository
import com.ayudaendo.app.domain.port.ReminderAlarms
import com.ayudaendo.app.domain.port.ReminderLogRepository
import com.ayudaendo.app.domain.reminder.LocalMoment
import com.ayudaendo.app.domain.reminder.MarkReminderDoneUseCase
import com.ayudaendo.shared.reminder.ReminderRules
import com.ayudaendo.shared.reminder.ReminderSchedule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.ZoneId

/**
 * The notifications of the personal reminders (S3), on their own channel "Recordatorios", apart from the daily
 * check-in reminder. The title is the name the user typed and the text its scheduled time; the "Hecho" action writes
 * the log entry. On a locked screen only the neutral public version shows, because the name is the user's own words.
 */
class ReminderNotifier(private val context: Context) {
    fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.reminders_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply { description = context.getString(R.string.reminders_channel_description) }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /** Shows the alert of [target], named [name]. Does nothing without notification permission. */
    fun show(target: ReminderIntents.Target, name: String) {
        if (!ReminderNotifications.canNotify(context)) return
        val time = ReminderRules.timeLabel(target.minuteOfDay)
        val open = PendingIntent.getActivity(
            context,
            OPEN_REQUEST_CODE,
            Intent(context, MainActivity::class.java)
                .putExtra(ReminderIntents.EXTRA_OPEN_REMINDERS, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val done = PendingIntent.getBroadcast(
            context,
            target.key.hashCode(),
            ReminderIntents.done(context, target),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val public = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.reminders_notification_public))
            .build()
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(name)
            .setContentText(context.getString(R.string.reminders_notification_text, time))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.reminders_done), done)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(target.key, NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission revoked between the check and the call: skip this alert silently.
        }
    }

    fun dismiss(key: String) = NotificationManagerCompat.from(context).cancel(key, NOTIFICATION_ID)

    /** Removes every reminder notification on screen (erase). The daily check-in reminder has its own id. */
    fun dismissAll() {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.activeNotifications.filter { it.id == NOTIFICATION_ID }.forEach { manager.cancel(it.tag, it.id) }
    }

    companion object {
        const val CHANNEL_ID: String = "personal_reminders"
        private const val NOTIFICATION_ID = 2
        private const val OPEN_REQUEST_CODE = 2
    }
}

/**
 * A fired alert (S3): shows the notification of its occurrence, unless the reminder is gone, the occurrence no longer
 * exists after an edit, or the user already marked it "Hecho" in the app; then schedules the reminder's next alert.
 * The next one starts from the fired alert, so an alert delivered late does not skip the ones of the last
 * [CATCH_UP_MINUTES] minutes, and never further back.
 */
class ReminderAlertHandler(
    private val reminders: PersonalReminderRepository,
    private val log: ReminderLogRepository,
    private val alarms: ReminderAlarms,
    private val notifier: ReminderNotifier,
    private val clock: Clock,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    suspend fun onAlert(intent: Intent) {
        val target = ReminderIntents.alertOf(intent) ?: return
        val reminder = reminders.get(target.reminderId) ?: return alarms.cancel(target.reminderId)
        val stillScheduled = ReminderSchedule.occurrences(reminder, target.epochDay).any { it.minuteOfDay == target.minuteOfDay }
        if (stillScheduled && log.get(target.key) == null) notifier.show(target, reminder.name)

        val now = LocalMoment.of(clock.instant(), zone())
        val fired = target.alertEpochDay.toLong() * MINUTES_PER_DAY + target.alertMinuteOfDay
        val from = maxOf(fired, now.epochDay.toLong() * MINUTES_PER_DAY + now.minuteOfDay - CATCH_UP_MINUTES)
        alarms.scheduleAfter(reminder, Math.floorDiv(from, MINUTES_PER_DAY.toLong()).toInt(), Math.floorMod(from, MINUTES_PER_DAY.toLong()).toInt())
    }

    companion object {
        const val CATCH_UP_MINUTES: Int = 15
        private const val MINUTES_PER_DAY = 1_440
    }
}

/** "Hecho" in a notification (S3): writes the entry once (a second tap writes nothing) and dismisses the notification. */
class ReminderDoneHandler(private val markDone: MarkReminderDoneUseCase, private val notifier: ReminderNotifier) {
    /** True when an entry was written. */
    suspend fun onDone(intent: Intent): Boolean {
        val target = ReminderIntents.doneOf(intent) ?: return false
        return try {
            markDone(target.reminderId, target.epochDay, target.minuteOfDay)
        } finally {
            notifier.dismiss(target.key)
        }
    }
}

/**
 * Runs [work] off the main thread with the app's container, keeping the broadcast alive until it ends ([goAsync]).
 * Failures are dropped without logging: a message could describe stored content (PRIV-1). Encrypted storage that
 * cannot be opened (a locked key) simply does nothing.
 */
private fun BroadcastReceiver.runWithContainer(context: Context, work: suspend (AppContainerOwner) -> Unit) {
    val owner = context.applicationContext as? AppContainerOwner ?: return
    val pending = goAsync()
    receiverScope.launch {
        try {
            work(owner)
        } catch (_: Exception) {
            // Nothing to show: the next save, reboot or time change schedules again.
        } finally {
            pending.finish()
        }
    }
}

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** A reminder alert fired. Not exported: only this app's own pending alarm reaches it. */
class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = runWithContainer(context) { owner ->
        val c = owner.container
        ReminderAlertHandler(c.reminders, c.reminderLog, c.reminderAlarms, ReminderNotifier(context), c.clock).onAlert(intent)
    }
}

/** "Hecho" in a reminder notification. Not exported: only this app's own notification action reaches it. */
class ReminderDoneReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = runWithContainer(context) { owner ->
        val c = owner.container
        ReminderDoneHandler(MarkReminderDoneUseCase(c.reminders, c.reminderLog, c.clock), ReminderNotifier(context)).onDone(intent)
    }
}

/**
 * Reschedules every reminder's next alert after a reboot, an app update, a clock or time zone change, or a change of
 * the exact-alarm permission (S3). Pending alarms do not survive a reboot, and a moment's instant depends on the zone.
 */
class ReminderRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        runWithContainer(context) { owner -> owner.container.reminderAlarms.rescheduleAll() }
    }

    private companion object {
        val ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            // AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED (API 31); never sent on older versions.
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
        )
    }
}
