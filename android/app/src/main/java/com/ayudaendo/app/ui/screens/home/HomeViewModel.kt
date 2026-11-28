package com.ayudaendo.app.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayudaendo.app.domain.cycle.CycleCalculator
import com.ayudaendo.app.domain.port.CheckInRepository
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.shared.model.TrafficLight
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.LocalDate

/** [days] has one entry per cycle day (index 0 = day 1); `null` = not logged. */
data class HomeUiState(
    val dayOfCycle: Int,
    val days: List<TrafficLight?>,
    val today: TrafficLight?,
)

class HomeViewModel(
    profiles: ProfileRepository,
    checkIns: CheckInRepository,
    private val clock: Clock,
) : ViewModel() {
    /** Follows the clock: the screen calls [refreshToday] when it resumes and when the date changes. */
    private val today = MutableStateFlow(LocalDate.now(clock))

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<HomeUiState?> = combine(profiles.observe(), today, ::Pair)
        .flatMapLatest { (profile, today) ->
            val window = profile?.let { CycleCalculator.windowFor(it, today) } ?: return@flatMapLatest flowOf(null)
            checkIns.observeRange(window.start, window.end).map { records ->
                val byDate = records.associateBy { it.date }
                HomeUiState(
                    dayOfCycle = window.dayOfCycle,
                    days = (1..window.length).map { day -> byDate[window.dateOfDay(day)]?.trafficLight },
                    today = byDate[today]?.trafficLight,
                )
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
