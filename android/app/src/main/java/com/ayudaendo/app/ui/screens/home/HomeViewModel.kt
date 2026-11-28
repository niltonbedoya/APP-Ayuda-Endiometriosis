package com.ayudaendo.app.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayudaendo.app.domain.cycle.ObserveCycleForecastUseCase
import com.ayudaendo.app.domain.port.CheckInRepository
import com.ayudaendo.shared.home.HomeRing
import com.ayudaendo.shared.home.HomeRingState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.LocalDate

/** Home state: the shared [HomeRingState] built by [HomeRing.state], so both apps derive the same ring. */
typealias HomeUiState = HomeRingState

class HomeViewModel(
    observeForecast: ObserveCycleForecastUseCase,
    checkIns: CheckInRepository,
    private val clock: Clock,
) : ViewModel() {
    /** Follows the clock: the screen calls [refreshToday] when it resumes and when the date changes. */
    private val today = MutableStateFlow(LocalDate.now(clock))

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<HomeUiState?> = today
        .flatMapLatest { today ->
            observeForecast(today).flatMapLatest { forecast ->
                if (forecast == null) return@flatMapLatest flowOf(null)
                val cycleStart = LocalDate.ofEpochDay(forecast.cycleStart.toLong())
                checkIns.observeRange(cycleStart, today).map { records ->
                    HomeRing.state(forecast, today.epochDay(), records.associate { it.date.epochDay() to it.trafficLight })
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** Re-reads the date; a no-op unless the day changed. */
    fun refreshToday() {
        today.value = LocalDate.now(clock)
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

private fun LocalDate.epochDay(): Int = Math.toIntExact(toEpochDay())
