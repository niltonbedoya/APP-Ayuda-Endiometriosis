package com.ayudaendo.app.fakes

import com.ayudaendo.app.domain.port.ReminderAlarms
import com.ayudaendo.shared.reminder.Reminder

/** Records what would be scheduled instead of touching AlarmManager. */
class FakeReminderAlarms(private val stored: suspend () -> List<Reminder> = { emptyList() }) : ReminderAlarms {
    /** The reminders with a pending alarm, by id. */
    val scheduled = mutableMapOf<String, Reminder>()
    var exactAllowed = true

    override fun exactAlarmsAllowed(): Boolean = exactAllowed

    override fun schedule(reminder: Reminder) {
        scheduled[reminder.id] = reminder
    }

    override fun scheduleAfter(reminder: Reminder, epochDay: Int, minuteOfDay: Int) = schedule(reminder)

    override fun cancel(reminderId: String) {
        scheduled.remove(reminderId)
    }

    override suspend fun rescheduleAll() {
        stored().forEach(::schedule)
    }

    override suspend fun cancelAll() {
        scheduled.clear()
    }
}
