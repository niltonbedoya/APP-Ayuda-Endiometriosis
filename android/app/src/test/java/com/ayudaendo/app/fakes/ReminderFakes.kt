package com.ayudaendo.app.fakes

import com.ayudaendo.app.domain.port.PersonalReminderRepository
import com.ayudaendo.app.domain.port.ReminderAlarms
import com.ayudaendo.app.domain.port.ReminderLogRepository
import com.ayudaendo.shared.reminder.Reminder
import com.ayudaendo.shared.reminder.ReminderLogEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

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

/** In-memory [PersonalReminderRepository], ordered like the Room one. */
class FakePersonalReminderRepository : PersonalReminderRepository {
    val stored = MutableStateFlow<Map<String, Reminder>>(emptyMap())

    /** Every read fails, e.g. storage that cannot be decrypted. */
    var failOnRead = false

    private fun sorted(all: Map<String, Reminder>) = all.values.sortedWith(compareBy({ it.name.lowercase() }, { it.id }))

    override fun observeAll(): Flow<List<Reminder>> = flow {
        if (failOnRead) error("storage unreadable")
        emitAll(stored.map(::sorted))
    }

    override suspend fun getAll(): List<Reminder> = sorted(stored.value)

    override suspend fun get(id: String): Reminder? = stored.value[id]

    override suspend fun save(reminder: Reminder) {
        stored.value = stored.value + (reminder.id to reminder)
    }

    override suspend fun delete(id: String) {
        stored.value = stored.value - id
    }
}

/** In-memory [ReminderLogRepository]: the first entry of an occurrence wins, like the unique key in Room. */
class FakeReminderLogRepository : ReminderLogRepository {
    val entries = MutableStateFlow<List<ReminderLogEntry>>(emptyList())

    override fun observeDay(epochDay: Int): Flow<List<ReminderLogEntry>> = observeRange(epochDay, epochDay)

    override fun observeRange(fromEpochDay: Int, toEpochDay: Int): Flow<List<ReminderLogEntry>> =
        entries.map { all -> all.filter { it.scheduledEpochDay in fromEpochDay..toEpochDay }.sortedWith(compareBy({ it.scheduledEpochDay }, { it.scheduledMinute })) }

    override suspend fun get(key: String): ReminderLogEntry? = entries.value.firstOrNull { it.key == key }

    override suspend fun add(entry: ReminderLogEntry): Boolean {
        if (get(entry.key) != null) return false
        entries.value = entries.value + entry
        return true
    }

    override suspend fun delete(key: String) {
        entries.value = entries.value.filterNot { it.key == key }
    }
}
