package com.ayudaendo.app.domain.reminder

import com.ayudaendo.app.domain.port.ReminderLogRepository
import com.ayudaendo.shared.reminder.ReminderExportRules
import com.ayudaendo.shared.reminder.ReminderLogEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/** What "Mis recordatorios" lists (S4): the chosen range and its entries, in the shared [ReminderExportRules] order. */
data class ReminderLogDocument(val from: LocalDate, val to: LocalDate, val rows: List<ReminderLogEntry>)

/** The log entries scheduled inside a range, in the shared order; none when the range is inverted. */
class ObserveReminderExportRowsUseCase(private val log: ReminderLogRepository) {
    operator fun invoke(from: LocalDate, to: LocalDate): Flow<List<ReminderLogEntry>> {
        if (from.isAfter(to)) return flowOf(emptyList())
        val first = Math.toIntExact(from.toEpochDay())
        val last = Math.toIntExact(to.toEpochDay())
        return log.observeRange(first, last).map { entries -> ReminderExportRules.rows(first, last, entries) }
    }
}
