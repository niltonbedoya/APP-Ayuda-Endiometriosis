package com.ayudaendo.app.ui.screens.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.domain.port.CheckInRepository
import com.ayudaendo.app.domain.port.DayNoteRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth

data class CalendarUiState(
    val month: YearMonth,
    val today: LocalDate,
    val days: Map<LocalDate, DailyCheckIn> = emptyMap(),
    val selected: LocalDate? = null,
    /** The note the user wrote for [selected], or null when the day has none (S4). */
    val selectedNote: String? = null,
) {
    /** Future months hold no data yet, so navigation stops at the current month. */
    val canGoNext: Boolean get() = month < YearMonth.from(today)
}

class CalendarViewModel(checkIns: CheckInRepository, notes: DayNoteRepository, clock: Clock) : ViewModel(), CalendarActions {
    private val today = LocalDate.now(clock)
    private val month = MutableStateFlow(YearMonth.from(today))
    private val selected = MutableStateFlow<LocalDate?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val monthDays = month.flatMapLatest { m ->
        checkIns.observeRange(m.atDay(1), m.atEndOfMonth()).map { rows -> m to rows.associateBy { it.date } }
    }

    /** The selected day with its note; the note follows every edit made from the sheet. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val selectedWithNote = selected.flatMapLatest { sel ->
        if (sel == null) flowOf(null to null) else notes.observe(sel).map { sel to it }
    }

    val state: StateFlow<CalendarUiState> =
        combine(month, monthDays, selectedWithNote) { m, (loadedMonth, days), (sel, note) ->
            CalendarUiState(month = m, today = today, days = if (loadedMonth == m) days else emptyMap(), selected = sel, selectedNote = note)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, CalendarUiState(month = month.value, today = today))

    override fun previousMonth() {
        month.update { it.minusMonths(1) }
        selected.value = null
    }

    override fun nextMonth() {
        if (month.value >= YearMonth.from(today)) return
        month.update { it.plusMonths(1) }
        selected.value = null
    }

    override fun select(date: LocalDate) {
        selected.value = date
    }
}
