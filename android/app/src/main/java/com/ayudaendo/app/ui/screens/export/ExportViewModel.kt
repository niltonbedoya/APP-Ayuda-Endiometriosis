package com.ayudaendo.app.ui.screens.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayudaendo.app.domain.export.ExportFormat
import com.ayudaendo.app.domain.export.ObserveExportRowsUseCase
import com.ayudaendo.app.domain.export.RecordsDocument
import com.ayudaendo.app.domain.port.RecordExporter
import com.ayudaendo.shared.export.ExportDay
import com.ayudaendo.shared.export.ExportRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate

data class ExportUiState(
    val today: LocalDate,
    val from: LocalDate,
    val to: LocalDate,
    val loading: Boolean = true,
    /** The stored days inside the range, ascending: exactly what both files list. */
    val rows: List<ExportDay> = emptyList(),
    val failed: Boolean = false,
    /** The format being written, or `null`. */
    val exporting: ExportFormat? = null,
    val exportFailed: Boolean = false,
) {
    val rangeInvalid: Boolean get() = from.isAfter(to)

    /** A valid range without a single record: a calm message, and nothing to share. */
    val empty: Boolean get() = !loading && !failed && !rangeInvalid && rows.isEmpty()
}

sealed interface ExportEvent {
    /** Opens the system share sheet for [uri], a file of [mimeType]. */
    data class Share(val uri: String, val mimeType: String) : ExportEvent
}

/**
 * "Exportar mis registros" (R4). The range is the last [ExportRules.DEFAULT_DAYS] days by default; the rows come from
 * the shared rule, and a file is written only when the user taps "Exportar PDF" or "Exportar CSV". The file is kept
 * after the share sheet returns, because the app the user picked may read it later; the exporter deletes it before
 * the next export, when this screen opens again, when the app starts and on erase.
 */
class ExportViewModel(
    observeRows: ObserveExportRowsUseCase,
    private val exporter: RecordExporter,
    clock: Clock,
) : ViewModel() {
    private val today = LocalDate.now(clock)
    private val range = MutableStateFlow(LocalDate.ofEpochDay(ExportRules.defaultFrom(Math.toIntExact(today.toEpochDay())).toLong()) to today)
    private val export = MutableStateFlow(ExportState())

    init {
        // A file left from an earlier share: by now the receiving app has read it.
        exporter.discard()
    }

    private val _events = Channel<ExportEvent>(Channel.BUFFERED)
    val events: Flow<ExportEvent> = _events.receiveAsFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<ExportUiState> = combine(
        range.flatMapLatest { (from, to) ->
            observeRows(from, to)
                .map { rows -> ExportUiState(today, from, to, loading = false, rows = rows) }
                // Never logged: the error could describe stored content (PRIV-1).
                .catch { emit(ExportUiState(today, from, to, loading = false, failed = true)) }
        },
        export,
    ) { loaded, exporting -> loaded.copy(exporting = exporting.running, exportFailed = exporting.failed) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ExportUiState(today, range.value.first, range.value.second))

    fun setFrom(date: LocalDate) {
        export.value = ExportState()
        range.update { it.copy(first = date) }
    }

    fun setTo(date: LocalDate) {
        export.value = ExportState()
        range.update { it.copy(second = date) }
    }

    /** Writes the shown rows as [format]. An empty or invalid range, or a write in progress, shares nothing. */
    fun export(format: ExportFormat) {
        val current = state.value
        if (current.loading || current.failed || current.rangeInvalid || current.rows.isEmpty() || current.exporting != null) return
        export.value = ExportState(running = format)
        viewModelScope.launch {
            val uri = try {
                exporter.export(RecordsDocument(current.from, current.to, current.rows), format)
            } catch (e: CancellationException) {
                exporter.discard()
                throw e
            } catch (_: Exception) {
                // Never logged: the message could name the file. Nothing half-written is left behind.
                exporter.discard()
                export.value = ExportState(failed = true)
                return@launch
            }
            export.value = ExportState()
            _events.send(ExportEvent.Share(uri, format.mimeType))
        }
    }

    private data class ExportState(val running: ExportFormat? = null, val failed: Boolean = false)
}
