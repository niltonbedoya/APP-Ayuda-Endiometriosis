package com.ayudaendo.app.data.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.ayudaendo.app.domain.port.PersonalReminderRepository
import com.ayudaendo.app.domain.port.ReminderAlarms
import com.ayudaendo.app.domain.reminder.LocalMoment
import com.ayudaendo.shared.reminder.Occurrence
import com.ayudaendo.shared.reminder.Reminder
import com.ayudaendo.shared.reminder.ReminderLog
import com.ayudaendo.shared.reminder.ReminderSchedule
import java.time.Clock
import java.time.ZoneId

/**
 * The intents of the personal reminders (S3). Each one is explicit, for a receiver that is not exported, and its data
 * URI names the reminder or the occurrence, so every reminder has its own pending alarm and every notification its
 * own "Hecho" action. Request codes are stable per reminder or occurrence. They carry ids and local moments only:
 * the name is read from the encrypted database when the alert fires.
 */
object ReminderIntents {
    const val ACTION_ALERT: String = "com.ayudaendo.app.action.REMINDER_ALERT"
    const val ACTION_DONE: String = "com.ayudaendo.app.action.REMINDER_DONE"

    /** Set on the activity intent of a reminder notification: the app opens on the reminders screen. */
    const val EXTRA_OPEN_REMINDERS: String = "com.ayudaendo.app.extra.OPEN_REMINDERS"

    private const val EXTRA_REMINDER_ID = "reminder_id"
    private const val EXTRA_DAY = "scheduled_day"
    private const val EXTRA_MINUTE = "scheduled_minute"
    private const val EXTRA_ALERT_DAY = "alert_day"
    private const val EXTRA_ALERT_MINUTE = "alert_minute"

    /** One occurrence of a reminder: its scheduled day and minute, and the moment its alert fires. */
    data class Target(val reminderId: String, val epochDay: Int, val minuteOfDay: Int, val alertEpochDay: Int, val alertMinuteOfDay: Int) {
        val key: String get() = ReminderLog.occurrenceKey(reminderId, epochDay, minuteOfDay)

        companion object {
            fun of(occurrence: Occurrence) =
                Target(occurrence.reminderId, occurrence.epochDay, occurrence.minuteOfDay, occurrence.alertEpochDay, occurrence.alertMinuteOfDay)
        }
    }

    fun alert(context: Context, target: Target): Intent = Intent(context, ReminderAlarmReceiver::class.java)
        .setAction(ACTION_ALERT)
        .setData(uri("alert", target.reminderId))
        .putTarget(target)

    fun done(context: Context, target: Target): Intent = Intent(context, ReminderDoneReceiver::class.java)
        .setAction(ACTION_DONE)
        .setData(uri("done", target.key))
        .putTarget(target)

    /** The pending alarm of [reminderId]; null with [PendingIntent.FLAG_NO_CREATE] when there is none. */
    fun alertOperation(context: Context, reminderId: String, target: Target?, flags: Int): PendingIntent? {
        val intent = target?.let { alert(context, it) }
            ?: Intent(context, ReminderAlarmReceiver::class.java).setAction(ACTION_ALERT).setData(uri("alert", reminderId))
        return PendingIntent.getBroadcast(context, reminderId.hashCode(), intent, flags or PendingIntent.FLAG_IMMUTABLE)
    }

    fun reminderIdOf(intent: Intent): String? = intent.getStringExtra(EXTRA_REMINDER_ID)

    /** The occurrence an alert intent is for, or null when the intent is not a complete reminder alert. */
    fun alertOf(intent: Intent): Target? = if (intent.action == ACTION_ALERT) intent.target() else null

    /** The occurrence a "Hecho" intent marks, or null when the intent is not a complete one. */
    fun doneOf(intent: Intent): Target? = if (intent.action == ACTION_DONE) intent.target() else null

    private fun uri(kind: String, id: String): Uri = Uri.Builder().scheme("marea").authority("reminder").appendPath(kind).appendPath(id).build()

    private fun Intent.putTarget(target: Target): Intent = putExtra(EXTRA_REMINDER_ID, target.reminderId)
        .putExtra(EXTRA_DAY, target.epochDay)
        .putExtra(EXTRA_MINUTE, target.minuteOfDay)
        .putExtra(EXTRA_ALERT_DAY, target.alertEpochDay)
        .putExtra(EXTRA_ALERT_MINUTE, target.alertMinuteOfDay)

    private fun Intent.target(): Target? {
        val id = getStringExtra(EXTRA_REMINDER_ID) ?: return null
        val values = listOf(EXTRA_DAY, EXTRA_MINUTE, EXTRA_ALERT_DAY, EXTRA_ALERT_MINUTE)
        if (values.any { !hasExtra(it) }) return null
        val (day, minute, alertDay, alertMinute) = values.map { getIntExtra(it, 0) }
        if (minute !in 0 until MINUTES_PER_DAY || alertMinute !in 0 until MINUTES_PER_DAY) return null
        return Target(id, day, minute, alertDay, alertMinute)
    }

    private const val MINUTES_PER_DAY = 1_440
}

/**
 * [ReminderAlarms] on AlarmManager (S3). With exact alarms allowed (`SCHEDULE_EXACT_ALARM`, which the user may turn
 * off) an alert fires at its minute through `setExactAndAllowWhileIdle`; otherwise `setAndAllowWhileIdle` still
 * fires it, possibly a few minutes late. Each fired alert schedules the next one ([ReminderAlertHandler]). Moments are
 * turned into instants with [zone], the device's current zone, at the time of scheduling.
 */
class AlarmManagerReminderAlarms(
    private val context: Context,
    private val reminders: PersonalReminderRepository,
    private val clock: Clock,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) : ReminderAlarms {
    private val alarmManager: AlarmManager get() = context.getSystemService(AlarmManager::class.java)

    override fun exactAlarmsAllowed(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    override fun schedule(reminder: Reminder) {
        val now = LocalMoment.of(clock.instant(), zone())
        scheduleAfter(reminder, now.epochDay, now.minuteOfDay)
    }

    override fun scheduleAfter(reminder: Reminder, epochDay: Int, minuteOfDay: Int) {
        val next = ReminderSchedule.nextAlert(reminder, epochDay, minuteOfDay) ?: return cancel(reminder.id)
        val triggerAt = LocalMoment.instantOf(next.alertEpochDay, next.alertMinuteOfDay, zone()).toEpochMilli()
        val target = ReminderIntents.Target.of(next)
        val operation = ReminderIntents.alertOperation(context, reminder.id, target, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operation)
                return
            } catch (_: SecurityException) {
                // The user turned exact alarms off between the check and the call: the inexact alarm below still fires.
            }
        }
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operation)
    }

    override fun cancel(reminderId: String) {
        val operation = ReminderIntents.alertOperation(context, reminderId, null, PendingIntent.FLAG_NO_CREATE) ?: return
        alarmManager.cancel(operation)
        operation.cancel()
    }

    override suspend fun rescheduleAll() {
        reminders.getAll().forEach(::schedule)
    }

    override suspend fun cancelAll() {
        try {
            reminders.getAll().forEach { cancel(it.id) }
        } finally {
            ReminderNotifier(context).dismissAll()
        }
    }
}
