package com.ayudaendo.app.domain.port

import com.ayudaendo.app.domain.reminder.ReminderLogDocument
import com.ayudaendo.shared.reminder.Reminder
import com.ayudaendo.shared.reminder.ReminderLogEntry
import kotlinx.coroutines.flow.Flow

/**
 * The personal reminders the user created (S2), in the encrypted database only (PRIV-1, S6). They are never sent to
 * the edge and never enter "Exportar mis registros". Not to be confused with the daily check-in reminder
 * ([ReminderSettings], [ReminderScheduler]).
 */
interface PersonalReminderRepository {
    /** Every reminder, by name (case-insensitive), then id. */
    fun observeAll(): Flow<List<Reminder>>

    suspend fun getAll(): List<Reminder>

    suspend fun get(id: String): Reminder?

    /** Inserts [reminder], or replaces the one with the same id. */
    suspend fun save(reminder: Reminder)

    /** Deletes the reminder. Its log entries stay (S3). */
    suspend fun delete(id: String)
}

/** What the user marked "Hecho" (S3): at most one entry per occurrence key, kept after its reminder is deleted. */
interface ReminderLogRepository {
    /** The entries scheduled on [epochDay]. */
    fun observeDay(epochDay: Int): Flow<List<ReminderLogEntry>>

    /** The entries scheduled inside [fromEpochDay]..[toEpochDay], by scheduled day and minute. */
    fun observeRange(fromEpochDay: Int, toEpochDay: Int): Flow<List<ReminderLogEntry>>

    suspend fun get(key: String): ReminderLogEntry?

    /** Writes [entry] unless its occurrence already has one: the first entry wins. True when it was written. */
    suspend fun add(entry: ReminderLogEntry): Boolean

    suspend fun delete(key: String)
}

/**
 * The alerts of the personal reminders (S3): one pending system alarm per reminder, for its next alert. Alerts are
 * local wall-clock moments, turned into instants with the device's current time zone each time they are scheduled,
 * so every reschedule (after a save, a delete, a reboot, a time zone or clock change) follows the device.
 */
interface ReminderAlarms {
    /** True when alerts fire at their exact minute; otherwise they still fire, possibly a few minutes late. */
    fun exactAlarmsAllowed(): Boolean

    /** Replaces the pending alarm of [reminder] with its next alert after the current minute. */
    fun schedule(reminder: Reminder)

    /**
     * Replaces the pending alarm of [reminder] with its next alert strictly after the local moment [epochDay]
     * [minuteOfDay]; cancels it when the reminder has no alert left.
     */
    fun scheduleAfter(reminder: Reminder, epochDay: Int, minuteOfDay: Int)

    /** Cancels the pending alarm of the reminder [reminderId]. */
    fun cancel(reminderId: String)

    /** Schedules the next alert of every stored reminder. */
    suspend fun rescheduleAll()

    /** Cancels the alarm of every stored reminder and removes every reminder notification on screen. */
    suspend fun cancelAll()
}

/**
 * Writes "Mis recordatorios" (S4) into a temporary file the user can share, with the records-export file rules of M2.
 * Nothing is uploaded, and reminders never enter "Exportar mis registros".
 */
interface ReminderLogExporter {
    /** Deletes every earlier export, writes [document] as a PDF to a fresh cache file and returns its shareable content URI. Throws when writing fails. */
    suspend fun export(document: ReminderLogDocument): String

    /** Deletes every exported file. Never throws. */
    fun discard()
}
