package com.ayudaendo.app.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayudaendo.app.domain.cycle.ObserveCycleForecastUseCase
import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.domain.port.CheckInRepository
import com.ayudaendo.shared.cycle.CycleForecast
import com.ayudaendo.shared.cycle.CycleProfile
import com.ayudaendo.shared.model.CyclePhase
import com.ayudaendo.shared.model.RiskWindow
import com.ayudaendo.shared.model.TrafficLight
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

/**
 * [days] has one entry per cycle day since the current cycle start (index 0 = day 1); `null` = not
 * logged. [today] is the stored status when there is a check-in today, otherwise the engine's
 * projection, and then [todayProjected] is true. [riskWindow] days are offsets from today.
 */
data class HomeUiState(
    val dayOfCycle: Int,
    val days: List<TrafficLight?>,
    val today: TrafficLight,
    val todayProjected: Boolean,
    val phase: CyclePhase,
    val riskWindow: RiskWindow,
    val lowConfidence: Boolean,
    val overdue: Boolean,
    /** The cycle runs past the longest plausible length, so the recorded last period is likely stale. */
    val longOverdue: Boolean = false,
)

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
                    uiState(forecast, cycleStart, today, records.associateBy { it.date })
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** Re-reads the date; a no-op unless the day changed. */
    fun refreshToday() {
        today.value = LocalDate.now(clock)
    }

    private fun uiState(
        forecast: CycleForecast,
        cycleStart: LocalDate,
        today: LocalDate,
        byDate: Map<LocalDate, DailyCheckIn>,
    ): HomeUiState {
        val cycleDay = forecast.state.cycleDay
        // An overdue cycle is longer than the estimate: the ring grows so today keeps its segment, but
        // never past the longest plausible cycle (a stale last period must not draw hundreds of segments).
        val ringLength = minOf(maxOf(forecast.estimatedCycleLength, cycleDay), MAX_RING_DAYS)
        // The stored status also covers what the engine cannot see (e.g. a note-only emergency is RED).
        val observed = byDate[today]?.trafficLight
        return HomeUiState(
            dayOfCycle = cycleDay,
            days = (0 until ringLength).map { index -> byDate[cycleStart.plusDays(index.toLong())]?.trafficLight },
            today = observed ?: forecast.state.trafficLightStatus,
            todayProjected = observed == null,
            phase = forecast.state.currentPhase,
            riskWindow = forecast.state.projectedRiskWindow,
            lowConfidence = forecast.state.confidenceScore < LOW_CONFIDENCE,
            overdue = forecast.isOverdue,
            longOverdue = cycleDay > MAX_RING_DAYS,
        )
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L

        /** Below this the forecast is labelled as an initial estimate. */
        const val LOW_CONFIDENCE = 0.5

        /** Longest cycle the engine accepts as plausible. */
        val MAX_RING_DAYS = CycleProfile.CYCLE_LENGTH_RANGE.last
    }
}
