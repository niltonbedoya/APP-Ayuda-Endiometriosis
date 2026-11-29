package com.ayudaendo.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import com.ayudaendo.app.domain.port.PersonalReminderRepository
import com.ayudaendo.app.domain.port.ReminderLogRepository
import com.ayudaendo.shared.reminder.AlertOffset
import com.ayudaendo.shared.reminder.Reminder
import com.ayudaendo.shared.reminder.ReminderLogEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * A personal reminder (S2). [times] are minutes of the day and [days] ISO weekdays, both as comma-separated numbers
 * (`510,1200`, `1,3,5`); [alertOffset] is the [AlertOffset] entry name and [position] the order of creation, kept
 * when the reminder is edited. Local wall-clock values only: no instant or time zone is stored. The column names mirror
 * the iOS table.
 */
@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val times: String,
    val days: String,
    @ColumnInfo(name = "alert_offset") val alertOffset: String,
    val position: Int,
)

/**
 * One "Hecho" (S3). The primary key is the shared occurrence key (`<reminderId>:<epochDay>:<minuteOfDay>`), so the
 * stored log holds at most one entry per occurrence. [name] is the reminder's name when it was marked.
 */
@Entity(tableName = "reminder_log", indices = [Index(value = ["scheduled_day"])])
data class ReminderLogEntity(
    @PrimaryKey @ColumnInfo(name = "occurrence_key") val occurrenceKey: String,
    @ColumnInfo(name = "reminder_id") val reminderId: String,
    val name: String,
    @ColumnInfo(name = "scheduled_day") val scheduledDay: Int,
    @ColumnInfo(name = "scheduled_minute") val scheduledMinute: Int,
    @ColumnInfo(name = "marked_day") val markedDay: Int,
    @ColumnInfo(name = "marked_minute") val markedMinute: Int,
)

@Dao
interface PersonalReminderDao {
    @Insert
    suspend fun insert(entity: ReminderEntity)

    @Query("UPDATE reminders SET name = :name, times = :times, days = :days, alert_offset = :alertOffset WHERE id = :id")
    suspend fun update(id: String, name: String, times: String, days: String, alertOffset: String): Int

    @Query("SELECT COALESCE(MAX(position), 0) FROM reminders")
    suspend fun lastPosition(): Int

    /** Edits keep their place in the list; a new reminder goes last. */
    @Transaction
    suspend fun save(entity: ReminderEntity) {
        if (update(entity.id, entity.name, entity.times, entity.days, entity.alertOffset) == 0) {
            insert(entity.copy(position = lastPosition() + 1))
        }
    }

    @Query("SELECT * FROM reminders ORDER BY position, id")
    fun observeAll(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders ORDER BY position, id")
    suspend fun getAll(): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun get(id: String): ReminderEntity?

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface ReminderLogDao {
    /** Returns -1 when the occurrence already has an entry, which is kept. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: ReminderLogEntity): Long

    @Query("SELECT * FROM reminder_log WHERE scheduled_day BETWEEN :from AND :to ORDER BY scheduled_day, scheduled_minute, name, reminder_id")
    fun observeRange(from: Int, to: Int): Flow<List<ReminderLogEntity>>

    @Query("SELECT * FROM reminder_log WHERE occurrence_key = :key")
    suspend fun get(key: String): ReminderLogEntity?

    @Query("DELETE FROM reminder_log WHERE occurrence_key = :key")
    suspend fun delete(key: String)
}

class RoomPersonalReminderRepository(private val dao: PersonalReminderDao) : PersonalReminderRepository {
    override fun observeAll(): Flow<List<Reminder>> = dao.observeAll().map { rows -> rows.map { it.toReminder() } }.distinctUntilChanged()

    override suspend fun getAll(): List<Reminder> = dao.getAll().map { it.toReminder() }

    override suspend fun get(id: String): Reminder? = dao.get(id)?.toReminder()

    override suspend fun save(reminder: Reminder) = dao.save(
        ReminderEntity(
            id = reminder.id,
            name = reminder.name,
            times = reminder.times.joinToString(","),
            days = reminder.days.joinToString(","),
            alertOffset = reminder.alertOffset.name,
            position = 0,
        ),
    )

    override suspend fun delete(id: String) = dao.delete(id)

    // An unknown offset (never written by this app) alerts at the time itself rather than failing the whole list.
    private fun ReminderEntity.toReminder() = Reminder(
        id = id,
        name = name,
        times = numbers(times),
        days = numbers(days),
        alertOffset = AlertOffset.entries.firstOrNull { it.name == alertOffset } ?: AlertOffset.AT_TIME,
    )

    private fun numbers(text: String): List<Int> = text.split(',').mapNotNull { it.trim().toIntOrNull() }
}

class RoomReminderLogRepository(private val dao: ReminderLogDao) : ReminderLogRepository {
    override fun observeDay(epochDay: Int): Flow<List<ReminderLogEntry>> = observeRange(epochDay, epochDay)

    override fun observeRange(fromEpochDay: Int, toEpochDay: Int): Flow<List<ReminderLogEntry>> =
        dao.observeRange(fromEpochDay, toEpochDay).map { rows -> rows.map { it.toEntry() } }.distinctUntilChanged()

    override suspend fun get(key: String): ReminderLogEntry? = dao.get(key)?.toEntry()

    override suspend fun add(entry: ReminderLogEntry): Boolean = dao.insert(
        ReminderLogEntity(
            occurrenceKey = entry.key,
            reminderId = entry.reminderId,
            name = entry.name,
            scheduledDay = entry.scheduledEpochDay,
            scheduledMinute = entry.scheduledMinute,
            markedDay = entry.markedEpochDay,
            markedMinute = entry.markedMinute,
        ),
    ) != -1L

    override suspend fun delete(key: String) = dao.delete(key)

    private fun ReminderLogEntity.toEntry() = ReminderLogEntry(reminderId, name, scheduledDay, scheduledMinute, markedDay, markedMinute)
}
