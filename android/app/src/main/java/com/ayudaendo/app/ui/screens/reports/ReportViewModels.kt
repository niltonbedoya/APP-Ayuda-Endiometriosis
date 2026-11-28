package com.ayudaendo.app.ui.screens.reports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayudaendo.app.domain.port.MedicalReportRepository
import com.ayudaendo.app.domain.port.ReportExporter
import com.ayudaendo.app.domain.port.ScanImage
import com.ayudaendo.app.domain.report.MedicalReport
import com.ayudaendo.app.domain.report.ObserveReportSummaryUseCase
import com.ayudaendo.app.domain.report.ReportDocument
import com.ayudaendo.app.domain.report.ReportEntry
import com.ayudaendo.app.domain.report.ReportInputError
import com.ayudaendo.app.domain.report.SaveMedicalReportUseCase
import com.ayudaendo.app.domain.report.SaveReportResult
import com.ayudaendo.app.domain.report.ScanReportUseCase
import com.ayudaendo.app.domain.report.entry
import com.ayudaendo.shared.report.ReportRules
import com.ayudaendo.shared.report.ReportSummary
import com.ayudaendo.shared.scan.ReportTitle
import com.ayudaendo.shared.scan.ScanResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

/** The "Escanear informe" steps: choose a photo, read it, then either ask for a clearer one or review and save. */
enum class ScanStep { CHOOSE, READING, ILLEGIBLE, REVIEW }

/** [date] is only pre-filled from a date found in the text; the user confirms or changes it. */
data class ScanUiState(
    val today: LocalDate,
    val step: ScanStep = ScanStep.CHOOSE,
    val text: String = "",
    val title: String = "",
    val date: LocalDate? = null,
    val suggestedDate: LocalDate? = null,
    val errors: Set<ReportInputError> = emptySet(),
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
)

sealed interface ScanEvent {
    data object Saved : ScanEvent
}

/**
 * P9-S1/S2. The recognized text lives only in this view model's memory until the user saves it; an illegible scan
 * keeps nothing and the user can try another photo. Nothing here is logged or sent (PRIV-1, PRIV-2).
 */
class ScanReportViewModel(
    private val scan: ScanReportUseCase,
    private val save: SaveMedicalReportUseCase,
    private val clock: Clock,
) : ViewModel() {
    private val _state = MutableStateFlow(ScanUiState(today = LocalDate.now(clock)))
    val state: StateFlow<ScanUiState> = _state.asStateFlow()

    private val _events = Channel<ScanEvent>(Channel.BUFFERED)
    val events: Flow<ScanEvent> = _events.receiveAsFlow()

    /** The legible result under review; `null` in every other step. */
    private var result: ScanResult? = null

    fun onImage(image: ScanImage) {
        result = null
        _state.value = ScanUiState(today = LocalDate.now(clock), step = ScanStep.READING)
        viewModelScope.launch {
            val scanned = scan(image)
            val today = LocalDate.now(clock)
            _state.value = if (scanned.isLegible) {
                result = scanned
                val suggested = scanned.detectedDate?.let { LocalDate.ofEpochDay(it.toLong()) }
                ScanUiState(today, ScanStep.REVIEW, text = scanned.text, date = suggested, suggestedDate = suggested)
            } else {
                ScanUiState(today, ScanStep.ILLEGIBLE)
            }
        }
    }

    /** The camera returned without a photo: its empty capture file is deleted and nothing else changes. */
    fun onCaptureCancelled(image: ScanImage) = scan.discard(image)

    fun retry() {
        result = null
        _state.value = ScanUiState(today = LocalDate.now(clock))
    }

    /** P10-S2: one line of at most 120 characters while the user types (a pasted block of scan text included). */
    fun setTitle(title: String) = _state.update {
        it.copy(title = ReportTitle.input(title), errors = it.errors - ReportInputError.TITLE_BLANK, saveFailed = false)
    }

    fun setDate(date: LocalDate) = _state.update {
        it.copy(date = date, errors = it.errors - ReportInputError.DATE_MISSING - ReportInputError.DATE_IN_FUTURE, saveFailed = false)
    }

    fun save() {
        val current = _state.value
        val scanned = result
        if (current.step != ScanStep.REVIEW || current.saving || scanned == null) return
        _state.value = current.copy(saving = true, saveFailed = false)
        viewModelScope.launch {
            when (val outcome = save(scanned, current.title, current.date)) {
                // `saving` stays on, so nothing can be tapped while the screen closes.
                SaveReportResult.Saved -> {
                    result = null
                    _events.send(ScanEvent.Saved)
                }
                is SaveReportResult.Invalid -> _state.update { it.copy(saving = false, errors = outcome.errors) }
                SaveReportResult.Failed -> _state.update { it.copy(saving = false, saveFailed = true) }
            }
        }
    }
}

data class ReportsUiState(
    val loading: Boolean = true,
    val reports: List<MedicalReport> = emptyList(),
    val failed: Boolean = false,
    val deleteFailed: Boolean = false,
)

/** The saved reports, newest first. A failed read shows a calm message, never a crash. Not logged. */
class ReportsViewModel(private val reports: MedicalReportRepository) : ViewModel() {
    private val deleteFailed = MutableStateFlow(false)

    val state: StateFlow<ReportsUiState> = combine(
        reports.observeAll().map { ReportsUiState(loading = false, reports = it) }.catch { emit(ReportsUiState(loading = false, failed = true)) },
        deleteFailed,
    ) { listed, failedDelete -> listed.copy(deleteFailed = failedDelete) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ReportsUiState())

    /** Call only after the user confirmed. */
    fun delete(id: String) {
        viewModelScope.launch {
            deleteFailed.value = try {
                reports.delete(id)
                false
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                true
            }
        }
    }
}

data class GynecologistReportUiState(
    val today: LocalDate,
    val from: LocalDate,
    val to: LocalDate,
    val loading: Boolean = true,
    val summary: ReportSummary? = null,
    val reports: List<ReportEntry> = emptyList(),
    val rangeInvalid: Boolean = false,
    val failed: Boolean = false,
    val exporting: Boolean = false,
    val exportFailed: Boolean = false,
)

sealed interface GynecologistReportEvent {
    /** Opens the system share sheet for [uri]. */
    data class Share(val uri: String) : GynecologistReportEvent
}

/**
 * P9-S4/S5. The summary for the chosen period (by default the last [ReportRules.DEFAULT_DAYS] days) comes from the
 * shared rule; the PDF is written only when the user taps share. The file is kept after the share sheet returns,
 * because the app the user picked may read it later; it is deleted the next time this screen opens or exports, and on
 * erase.
 */
class GynecologistReportViewModel(
    observeSummary: ObserveReportSummaryUseCase,
    reports: MedicalReportRepository,
    private val exporter: ReportExporter,
    clock: Clock,
) : ViewModel() {
    private val today = LocalDate.now(clock)
    private val range = MutableStateFlow(LocalDate.ofEpochDay(ReportRules.defaultFrom(Math.toIntExact(today.toEpochDay())).toLong()) to today)
    private val export = MutableStateFlow(ExportState())

    init {
        // A file left from an earlier share: by now the receiving app has read it.
        exporter.discard()
    }

    private val _events = Channel<GynecologistReportEvent>(Channel.BUFFERED)
    val events: Flow<GynecologistReportEvent> = _events.receiveAsFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<GynecologistReportUiState> = combine(
        range.flatMapLatest { (from, to) ->
            combine(observeSummary(from, to), reports.observeAll()) { summary, saved ->
                GynecologistReportUiState(
                    today = today,
                    from = from,
                    to = to,
                    loading = false,
                    summary = summary,
                    reports = saved.map { it.entry() },
                    rangeInvalid = from.isAfter(to),
                )
            }.catch { emit(GynecologistReportUiState(today, from, to, loading = false, rangeInvalid = from.isAfter(to), failed = true)) }
        },
        export,
    ) { loaded, exporting -> loaded.copy(exporting = exporting.running, exportFailed = exporting.failed) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, GynecologistReportUiState(today, range.value.first, range.value.second))

    fun setFrom(date: LocalDate) {
        export.value = ExportState()
        range.update { it.copy(first = date) }
    }

    fun setTo(date: LocalDate) {
        export.value = ExportState()
        range.update { it.copy(second = date) }
    }

    fun share() {
        val current = state.value
        val summary = current.summary ?: return
        if (current.exporting) return
        export.value = ExportState(running = true)
        viewModelScope.launch {
            val uri = try {
                exporter.export(ReportDocument(summary, current.reports, today))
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
            _events.send(GynecologistReportEvent.Share(uri))
        }
    }

    private data class ExportState(val running: Boolean = false, val failed: Boolean = false)
}
