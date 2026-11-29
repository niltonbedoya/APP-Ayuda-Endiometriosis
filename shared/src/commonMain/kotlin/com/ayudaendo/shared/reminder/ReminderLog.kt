package com.ayudaendo.shared.reminder

import com.ayudaendo.shared.export.CivilDate
import com.ayudaendo.shared.export.ExportRules

/**
 * What the log keeps when the user taps "Hecho" (S3): the reminder's name at that moment, the scheduled day and
 * minute, and the local day and minute it was marked. Both moments are local wall-clock time, as the PDF shows them;
 * no instant or time zone is stored. Deleting a reminder keeps its entries.
 */
data class ReminderLogEntry(
    val reminderId: String,
    val name: String,
    val scheduledEpochDay: Int,
    val scheduledMinute: Int,
    val markedEpochDay: Int,
    val markedMinute: Int,
) {
    /** The occurrence this entry records; the log holds at most one entry per key. */
    val key: String get() = ReminderLog.occurrenceKey(reminderId, scheduledEpochDay, scheduledMinute)
}

/** One row of the day list: an occurrence and its log entry, null until the user taps "Hecho". */
data class DayItem(val occurrence: Occurrence, val entry: ReminderLogEntry?) {
    val done: Boolean get() = entry != null
}

/**
 * The log rules (S3). An entry is written only when the user taps "Hecho", in the notification or in the day list;
 * marking an occurrence that already has an entry keeps the first one. A wrong tap can be undone on the scheduled day
 * only. The stored log should enforce the same with a unique [occurrenceKey]. Never throws.
 */
object ReminderLog {
    /** `<reminderId>:<epochDay>:<minuteOfDay>`, the identity of one occurrence and of its log entry. */
    fun occurrenceKey(reminderId: String, epochDay: Int, minuteOfDay: Int): String = "$reminderId:$epochDay:$minuteOfDay"

    /** The entry "Hecho" writes for [occurrence], marked on [markedEpochDay] at [markedMinute]. */
    fun entry(occurrence: Occurrence, markedEpochDay: Int, markedMinute: Int): ReminderLogEntry = ReminderLogEntry(
        reminderId = occurrence.reminderId,
        name = occurrence.name,
        scheduledEpochDay = occurrence.epochDay,
        scheduledMinute = occurrence.minuteOfDay,
        markedEpochDay = markedEpochDay,
        markedMinute = markedMinute,
    )

    /** [log] with [occurrence] marked done; unchanged when it already has an entry for it (idempotent). */
    fun mark(log: List<ReminderLogEntry>, occurrence: Occurrence, markedEpochDay: Int, markedMinute: Int): List<ReminderLogEntry> =
        if (log.any { it.key == occurrence.key }) log else log + entry(occurrence, markedEpochDay, markedMinute)

    /** True while [todayEpochDay] is the entry's scheduled day. */
    fun canUndo(entry: ReminderLogEntry, todayEpochDay: Int): Boolean = entry.scheduledEpochDay == todayEpochDay

    /** [log] without the entry of [key] when [canUndo] allows it on [todayEpochDay]; otherwise unchanged. */
    fun undo(log: List<ReminderLogEntry>, key: String, todayEpochDay: Int): List<ReminderLogEntry> =
        log.filterNot { it.key == key && canUndo(it, todayEpochDay) }

    /** The day list of [epochDay]: every occurrence of [reminders] that day, by time, each with its entry in [log]. */
    fun dayItems(reminders: List<Reminder>, log: List<ReminderLogEntry>, epochDay: Int): List<DayItem> {
        val byKey = log.filter { it.scheduledEpochDay == epochDay }.associateBy { it.key }
        return ReminderSchedule.dayOccurrences(reminders, epochDay).map { DayItem(it, byKey[it.key]) }
    }
}

/**
 * "Exportar recordatorios" (S4): the PDF "Mis recordatorios" lists the log entries of a range as a plain table, with
 * no summary, percentage or adherence figure. It follows the records-export file rules of M2 in each app. The column
 * keys are neutral; each app shows its own localized header. Never throws.
 */
object ReminderExportRules {
    /** The default range, the same as "Exportar mis registros": the last 90 days, today included. */
    const val DEFAULT_DAYS: Int = ExportRules.DEFAULT_DAYS

    val COLUMNS: List<String> = listOf("date", "scheduled_time", "name", "marked_time")

    fun defaultFrom(today: Int): Int = ExportRules.defaultFrom(today)

    /**
     * The entries scheduled inside [from]..[to], by scheduled day, then time, then name, then reminder id; the first
     * entry per occurrence wins. Empty when [from] is after [to].
     */
    fun rows(from: Int, to: Int, entries: List<ReminderLogEntry>): List<ReminderLogEntry> = entries
        .distinctBy { it.key }
        .filter { it.scheduledEpochDay in from..to }
        .sortedWith(compareBy({ it.scheduledEpochDay }, { it.scheduledMinute }, { it.name }, { it.reminderId }))

    /**
     * One row's cells in [COLUMNS] order: the ISO scheduled date, the `HH:mm` scheduled time, the name as it was
     * marked, and the `HH:mm` marked time, prefixed with its ISO date when it was marked on another day.
     */
    fun cells(entry: ReminderLogEntry): List<String> {
        val markedTime = ReminderRules.timeLabel(entry.markedMinute)
        return listOf(
            CivilDate.isoDate(entry.scheduledEpochDay),
            ReminderRules.timeLabel(entry.scheduledMinute),
            entry.name,
            if (entry.markedEpochDay == entry.scheduledEpochDay) markedTime else "${CivilDate.isoDate(entry.markedEpochDay)} $markedTime",
        )
    }
}
