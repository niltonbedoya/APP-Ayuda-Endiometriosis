package com.ayudaendo.app.domain.reminder

import com.ayudaendo.app.domain.port.PersonalReminderRepository
import com.ayudaendo.app.domain.port.ReminderAlarms
import com.ayudaendo.app.domain.port.ReminderLogRepository
import com.ayudaendo.shared.reminder.AlertOffset
import com.ayudaendo.shared.reminder.DayItem
import com.ayudaendo.shared.reminder.Occurrence
import com.ayudaendo.shared.reminder.Reminder
import com.ayudaendo.shared.reminder.ReminderLog
import com.ayudaendo.shared.reminder.ReminderRules
import com.ayudaendo.shared.reminder.ReminderValidation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** A local wall-clock moment, as the shared reminder rules count it: an epoch day and a minute of that day. */
data class LocalMoment(val epochDay: Int, val minuteOfDay: Int) {
    companion object {
        /** [instant] in [zone], to the minute. */
        fun of(instant: Instant, zone: ZoneId): LocalMoment {
            val local = LocalDateTime.ofInstant(instant, zone)
            return LocalMoment(Math.toIntExact(local.toLocalDate().toEpochDay()), local.hour * 60 + local.minute)
        }

        /** The current minute of [clock], in the clock's zone. */
        fun now(clock: Clock): LocalMoment = of(clock.instant(), clock.zone)

        /** The instant of [epochDay] [minuteOfDay] in [zone]; a time inside a daylight-saving gap moves forward. */
        fun instantOf(epochDay: Int, minuteOfDay: Int, zone: ZoneId): Instant = ZonedDateTime.of(
            java.time.LocalDate.ofEpochDay(epochDay.toLong()),
            LocalTime.of(minuteOfDay / 60, minuteOfDay % 60),
            zone,
        ).toInstant()
    }
}

/**
 * Saves a reminder the user edited (S2): the shared [ReminderRules.validate] checks it and reports every error at
 * once; a valid one is stored normalized and its next alert replaces the pending one.
 */
class SaveReminderUseCase(private val reminders: PersonalReminderRepository, private val alarms: ReminderAlarms) {
    suspend operator fun invoke(id: String, name: String, times: List<Int>, days: List<Int>, alertOffset: AlertOffset): ReminderValidation {
        val validation = ReminderRules.validate(id, name, times, days, alertOffset)
        val reminder = validation.reminder ?: return validation
        reminders.save(reminder)
        alarms.schedule(reminder)
        return validation
    }
}

/** Deletes a reminder and cancels its alerts. What was already marked "Hecho" stays in the log (S3). */
class DeleteReminderUseCase(private val reminders: PersonalReminderRepository, private val alarms: ReminderAlarms) {
    suspend operator fun invoke(id: String) {
        reminders.delete(id)
        alarms.cancel(id)
    }
}

/**
 * "Hecho" (S3), from the notification or the day list: writes the log entry of the occurrence of [reminderId] on
 * [epochDay] at [minuteOfDay], with the reminder's name now and the current local minute. The first entry of an
 * occurrence wins, so a second tap writes nothing. A reminder that no longer exists writes nothing. Returns true
 * when an entry was written.
 */
class MarkReminderDoneUseCase(
    private val reminders: PersonalReminderRepository,
    private val log: ReminderLogRepository,
    private val clock: Clock,
) {
    suspend operator fun invoke(reminderId: String, epochDay: Int, minuteOfDay: Int): Boolean {
        val reminder = reminders.get(reminderId) ?: return false
        val now = LocalMoment.now(clock)
        // The alert moment is not part of an entry; the occurrence is identified by its scheduled day and minute.
        val occurrence = Occurrence(reminder.id, reminder.name, epochDay, minuteOfDay, epochDay, minuteOfDay)
        return log.add(ReminderLog.entry(occurrence, now.epochDay, now.minuteOfDay))
    }
}

/** What the reminders screen lists for one day: every reminder, and that day's occurrences with their entries. */
data class ReminderDay(val reminders: List<Reminder>, val items: List<DayItem>)

/** The "Hoy" list (S3): the occurrences of [epochDay] by time, each with its "Hecho" entry or none, from [ReminderLog.dayItems]. */
class ObserveReminderDayUseCase(private val reminders: PersonalReminderRepository, private val log: ReminderLogRepository) {
    operator fun invoke(epochDay: Int): Flow<ReminderDay> = combine(reminders.observeAll(), log.observeDay(epochDay)) { all, entries ->
        ReminderDay(all, ReminderLog.dayItems(all, entries, epochDay))
    }
}

/** "Deshacer" (S3): removes the entry of [key] only while [ReminderLog.canUndo] allows it, on its scheduled day. */
class UndoReminderUseCase(private val log: ReminderLogRepository, private val clock: Clock) {
    suspend operator fun invoke(key: String): Boolean {
        val entry = log.get(key) ?: return false
        if (!ReminderLog.canUndo(entry, LocalMoment.now(clock).epochDay)) return false
        log.delete(key)
        return true
    }
}
