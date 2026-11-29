package com.ayudaendo.app.ui.screens.reminders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayudaendo.app.domain.port.ReminderLogExporter
import com.ayudaendo.app.domain.reminder.ObserveReminderExportRowsUseCase
import com.ayudaendo.app.domain.reminder.ReminderLogDocument
import com.ayudaendo.shared.reminder.ReminderExportRules
import com.ayudaendo.shared.reminder.ReminderLogEntry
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

data class ReminderExportUiState(
    val today: LocalDate,
    val from: LocalDate,
    val to: LocalDate,
    val loading: Boolean = true,
    /** The entries inside the range, in the shared order: exactly what the PDF lists. */
    val rows: List<ReminderLogEntry> = emptyList(),
    val failed: Boolean = false,
    val exporting: Boolean = false,
    val exportFailed: Boolean = false,
) {
    val rangeInvalid: Boolean get() = from.isAfter(to)

    /** A valid range without a single entry: a calm message, and nothing to share. */
    val empty: Boolean get() = !loading && !failed && !rangeInvalid && rows.isEmpty()
}

sealed interface ReminderExportEvent {
    /** Opens the system share sheet for the PDF at [uri]. */
    data class Share(val uri: String) : ReminderExportEvent
}

/**
 * "Exportar recordatorios" (S4), as "Exportar mis registros": the last [ReminderExportRules.DEFAULT_DAYS] days by
 * default, the shared rows, and a PDF written only when the user taps "Exportar PDF". The file stays for the app the
 * user shares it with; the exporter deletes it before the next export, when this screen opens again, when the app
 * starts and on erase.
 */
class ReminderExportViewModel(
    observeRows: ObserveReminderExportRowsUseCase,
    private val exporter: ReminderLogExporter,
    clock: Clock,
) : ViewModel() {
    private val today = LocalDate.now(clock)
    private val range = MutableStateFlow(LocalDate.ofEpochDay(ReminderExportRules.defaultFrom(Math.toIntExact(today.toEpochDay())).toLong()) to today)
    private val export = MutableStateFlow(ExportState())

    init {
        // A file left from an earlier share: by now the receiving app has read it.
        exporter.discard()
    }

    private val _events = Channel<ReminderExportEvent>(Channel.BUFFERED)
    val events: Flow<ReminderExportEvent> = _events.receiveAsFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<ReminderExportUiState> = combine(
        range.flatMapLatest { (from, to) ->
            observeRows(from, to)
                .map { rows -> ReminderExportUiState(today, from, to, loading = false, rows = rows) }
                // Never logged: the error could carry a reminder name (PRIV-1).
                .catch { emit(ReminderExportUiState(today, from, to, loading = false, failed = true)) }
        },
        export,
    ) { loaded, exporting -> loaded.copy(exporting = exporting.running, exportFailed = exporting.failed) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ReminderExportUiState(today, range.value.first, range.value.second))

    fun setFrom(date: LocalDate) {
        export.value = ExportState()
        range.update { it.copy(first = date) }
    }

    fun setTo(date: LocalDate) {
        export.value = ExportState()
        range.update { it.copy(second = date) }
    }

    /** Writes the shown rows. An empty or invalid range, or a write in progress, shares nothing. */
    fun export() {
        val current = state.value
        if (current.loading || current.failed || current.rangeInvalid || current.rows.isEmpty() || current.exporting) return
        export.value = ExportState(running = true)
        viewModelScope.launch {
            val uri = try {
                exporter.export(ReminderLogDocument(current.from, current.to, current.rows))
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
            _events.send(ReminderExportEvent.Share(uri))
        }
    }

    private data class ExportState(val running: Boolean = false, val failed: Boolean = false)
}
