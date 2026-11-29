package com.ayudaendo.shared.reminder

import com.ayudaendo.shared.reminder.ReminderRules.MINUTES_PER_DAY

/**
 * One scheduled occurrence of a reminder: the time it is for ([epochDay], [minuteOfDay]) and the moment its alert
 * fires ([alertEpochDay], [alertMinuteOfDay]), which is the day before when the offset crosses midnight. [name] is the
 * reminder's name now; a log entry copies it when the user taps "Hecho".
 */
data class Occurrence(
    val reminderId: String,
    val name: String,
    val epochDay: Int,
    val minuteOfDay: Int,
    val alertEpochDay: Int,
    val alertMinuteOfDay: Int,
) {
    /** The stable identity of this occurrence, shared with its log entry: see [ReminderLog.occurrenceKey]. */
    val key: String get() = ReminderLog.occurrenceKey(reminderId, epochDay, minuteOfDay)
}

/**
 * The alert schedule (S3), in local wall-clock time: days are epoch days and moments are minutes of the day. Each app
 * turns a moment into an instant with the device's current time zone, and reschedules from these rules after a
 * reboot, a time zone change or a clock change. iOS keeps at most [IOS_PENDING_LIMIT] pending notifications, so it
 * schedules `nextAlerts(all, now, IOS_PENDING_LIMIT)`; Android schedules `nextAlert` of each reminder and the next one
 * when it fires. Out-of-range times and days of a stored reminder are skipped. Never throws.
 */
object ReminderSchedule {
    const val IOS_PENDING_LIMIT: Int = 64

    /** The occurrences of [reminder] scheduled on [epochDay], by time; empty when [epochDay] is not one of its weekdays. */
    fun occurrences(reminder: Reminder, epochDay: Int): List<Occurrence> {
        if (ReminderRules.isoDayOfWeek(epochDay) !in ReminderRules.normalizedDays(reminder.days)) return emptyList()
        return ReminderRules.normalizedTimes(reminder.times).map { minute ->
            val alert = epochDay.toLong() * MINUTES_PER_DAY + minute - reminder.alertOffset.minutesBefore
            Occurrence(
                reminderId = reminder.id,
                name = reminder.name,
                epochDay = epochDay,
                minuteOfDay = minute,
                alertEpochDay = alert.floorDiv(MINUTES_PER_DAY.toLong()).toInt(),
                alertMinuteOfDay = alert.mod(MINUTES_PER_DAY.toLong()).toInt(),
            )
        }
    }

    /** Every reminder's occurrences scheduled on [epochDay] (the day list with its "Hecho" buttons), by time, name, id. */
    fun dayOccurrences(reminders: List<Reminder>, epochDay: Int): List<Occurrence> =
        reminders.flatMap { occurrences(it, epochDay) }.sortedWith(compareBy({ it.minuteOfDay }, { it.name }, { it.reminderId }))

    /**
     * The next [limit] alerts of [reminders] whose alert moment is strictly after [fromEpochDay] [fromMinute], by alert
     * moment, then scheduled moment, then reminder id. Pass the current minute: an alert of this very minute has
     * already fired or is being handled.
     */
    fun nextAlerts(reminders: List<Reminder>, fromEpochDay: Int, fromMinute: Int, limit: Int): List<Occurrence> {
        val schedulable = reminders.filter { ReminderRules.normalizedTimes(it.times).isNotEmpty() && ReminderRules.normalizedDays(it.days).isNotEmpty() }
        if (limit <= 0 || schedulable.isEmpty()) return emptyList()
        val from = fromEpochDay.toLong() * MINUTES_PER_DAY + fromMinute
        val found = mutableListOf<Occurrence>()
        // An alert is never after its scheduled moment, so every later alert is scheduled on fromEpochDay or later.
        // Every schedulable reminder fires at least once a week, so [limit] alerts lie within limit weeks (+1 day).
        val lastDay = fromEpochDay.toLong() + 7L * limit + 1
        var day = fromEpochDay.toLong()
        while (day <= lastDay) {
            schedulable.flatMap { occurrences(it, day.toInt()) }.filterTo(found) { alertMoment(it) > from }
            found.sortWith(ORDER)
            // Alerts of later scheduled days start at (day + 1) * 1440 - 60 at the earliest.
            val earliestLater = (day + 1) * MINUTES_PER_DAY - AlertOffset.MIN_60.minutesBefore
            if (found.size >= limit && alertMoment(found[limit - 1]) < earliestLater) break
            day++
        }
        return found.take(limit)
    }

    /** The next alert of one [reminder] strictly after [fromEpochDay] [fromMinute], or null when it has none. */
    fun nextAlert(reminder: Reminder, fromEpochDay: Int, fromMinute: Int): Occurrence? =
        nextAlerts(listOf(reminder), fromEpochDay, fromMinute, 1).firstOrNull()

    private fun alertMoment(o: Occurrence): Long = o.alertEpochDay.toLong() * MINUTES_PER_DAY + o.alertMinuteOfDay

    private fun scheduledMoment(o: Occurrence): Long = o.epochDay.toLong() * MINUTES_PER_DAY + o.minuteOfDay

    private val ORDER: Comparator<Occurrence> = compareBy({ alertMoment(it) }, { scheduledMoment(it) }, { it.reminderId })
}
