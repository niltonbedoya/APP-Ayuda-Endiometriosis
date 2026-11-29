package com.ayudaendo.app.domain.port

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
