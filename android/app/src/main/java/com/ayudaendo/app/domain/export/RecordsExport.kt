package com.ayudaendo.app.domain.export

import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.domain.port.CheckInRepository
import com.ayudaendo.shared.export.ExportDay
import com.ayudaendo.shared.export.ExportRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/** The two files "Exportar mis registros" can make (R4). [mimeType] is what the share sheet is told. */
enum class ExportFormat(val extension: String, val mimeType: String) {
    PDF("pdf", "application/pdf"),
    CSV("csv", "text/csv"),
}

/** What an export holds: the chosen range and the stored days inside it, ascending. Nothing is computed from them. */
data class RecordsDocument(val from: LocalDate, val to: LocalDate, val rows: List<ExportDay>)

/**
 * The stored days inside [from]..[to] as the shared [ExportRules] list them: only days with a record, ascending, each
 * with the traffic light stored with it. Emits an empty list when [from] is after [to].
 */
class ObserveExportRowsUseCase(private val checkIns: CheckInRepository) {
    operator fun invoke(from: LocalDate, to: LocalDate): Flow<List<ExportDay>> {
        if (from.isAfter(to)) return flowOf(emptyList())
        return checkIns.observeRange(from, to).map { records ->
            ExportRules.rows(from.epochDay(), to.epochDay(), records.map { it.toExportDay() })
        }
    }
}

fun DailyCheckIn.toExportDay(): ExportDay = ExportDay(
    epochDay = date.epochDay(),
    checkIn = checkIn,
    trafficLight = trafficLight,
    note = note,
)

private fun LocalDate.epochDay(): Int = Math.toIntExact(toEpochDay())
