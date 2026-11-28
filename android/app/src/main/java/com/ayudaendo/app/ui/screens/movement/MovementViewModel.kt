package com.ayudaendo.app.ui.screens.movement

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayudaendo.app.domain.safety.ObserveProfileDisclaimersUseCase
import com.ayudaendo.app.domain.workout.DefaultSessionUseCase
import com.ayudaendo.app.domain.workout.MovementDay
import com.ayudaendo.app.domain.workout.ObserveMovementDayUseCase
import com.ayudaendo.app.domain.workout.PersonalizeNotice
import com.ayudaendo.app.domain.workout.RequestWorkoutUseCase
import com.ayudaendo.app.domain.workout.SessionExercise
import com.ayudaendo.app.domain.workout.SetTimerController
import com.ayudaendo.app.domain.workout.SetTimerState
import com.ayudaendo.app.domain.workout.WorkoutOutcome
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.TrafficLight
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
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate

data class MovementUiState(
    /** True until the day has been read once. */
    val loading: Boolean = true,
    val day: MovementDay? = null,
    /** The default session for the day, or the accepted personalized one. Catalog data only. */
    val session: List<SessionExercise> = emptyList(),
    val personalized: Boolean = false,
    val working: Boolean = false,
    val notice: PersonalizeNotice? = null,
    /** SAF-5: pregnancy, breastfeeding or anticoagulant disclaimers from the local profile. */
    val disclaimers: List<Disclaimer> = emptyList(),
    val timer: SetTimerState? = null,
)

sealed interface MovementEvent {
    /** SAF-1: the emergency screen replaces this one. */
    data class Emergency(val reasons: List<EmergencyReason>) : MovementEvent
}

interface MovementActions {
    fun personalize()

    fun useDefault()

    fun dismissNotice()

    fun startTimer(exerciseId: String)

    fun pauseTimer()

    fun resumeTimer()

    fun completeSet()

    fun skipRest()

    fun finishTimer()

    fun closeTimer()
}

/** For previews and layout tests. */
object NoMovementActions : MovementActions {
    override fun personalize() = Unit

    override fun useDefault() = Unit

    override fun dismissNotice() = Unit

    override fun startTimer(exerciseId: String) = Unit

    override fun pauseTimer() = Unit

    override fun resumeTimer() = Unit

    override fun completeSet() = Unit

    override fun skipRest() = Unit

    override fun finishTimer() = Unit

    override fun closeTimer() = Unit
}

/** An accepted answer belongs to the day and the status it was checked for; anything else drops it. */
private data class Personal(val date: LocalDate, val status: TrafficLight, val session: List<SessionExercise>)

private data class TimerOwner(val status: TrafficLight, val modality: Modality)

private data class LocalState(
    val personal: Personal? = null,
    val working: Boolean = false,
    val notice: PersonalizeNotice? = null,
)

class MovementViewModel(
    observeDay: ObserveMovementDayUseCase,
    private val defaultSession: DefaultSessionUseCase,
    private val requestWorkout: RequestWorkoutUseCase,
    observeDisclaimers: ObserveProfileDisclaimersUseCase,
    private val clock: Clock,
) : ViewModel(), MovementActions {
    /** Follows the clock: the screen calls [refreshToday] when it resumes and when the date changes. */
    private val today = MutableStateFlow(LocalDate.now(clock))
    private val local = MutableStateFlow(LocalState())
    private val timer = SetTimerController(viewModelScope)

    /** The status and modality the running timer was started for. */
    private var timerFor: TimerOwner? = null
    private val _events = Channel<MovementEvent>(Channel.BUFFERED)
    val events: Flow<MovementEvent> = _events.receiveAsFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<MovementUiState> = combine(
        today.flatMapLatest { observeDay(it) },
        // A failed profile read is treated like an empty profile, the same rule as the menu screen.
        observeDisclaimers().catch { emit(emptyList()) },
        local,
        timer.state,
    ) { day, disclaimers, s, timerState ->
        // SAF-3: a personalized session is shown only for the exact day and status the client gate checked.
        val personal = s.personal?.takeIf { it.date == day.date && it.status == day.checkIn }
        val session = personal?.session ?: defaultSession(day)
        // SAF-3: a timer never outlives the session it was started from (e.g. strength after the day turns RED).
        // It is closed, not just hidden, so it cannot come back; closing re-runs this block with no timer.
        val shownTimer = timerState?.takeIf { it.belongsTo(day, session) }
        if (timerState != null && shownTimer == null) timer.close()
        MovementUiState(
            loading = false,
            day = day,
            session = session,
            personalized = personal != null,
            working = s.working,
            notice = s.notice,
            disclaimers = disclaimers,
            timer = shownTimer,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), MovementUiState())

    private fun SetTimerState.belongsTo(day: MovementDay, session: List<SessionExercise>): Boolean =
        timerFor == TimerOwner(day.status, day.modality) && session.any { it.exerciseId == plan.exerciseId }

    /** Re-reads the date; a no-op unless the day changed. */
    fun refreshToday() {
        today.value = LocalDate.now(clock)
    }

    override fun personalize() {
        if (local.value.working || state.value.day?.canPersonalize != true) return
        val date = today.value
        local.update { it.copy(working = true, notice = null) }
        viewModelScope.launch {
            val outcome = try {
                requestWorkout()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Any unexpected failure while asking. Not logged (PRIV-1); the default session stays.
                WorkoutOutcome.Kept(PersonalizeNotice.KEPT_DEFAULT)
            }
            when (outcome) {
                is WorkoutOutcome.Emergency -> {
                    local.update { it.copy(working = false) }
                    _events.send(MovementEvent.Emergency(outcome.reasons))
                }
                is WorkoutOutcome.Personalized -> local.update {
                    it.copy(working = false, personal = Personal(date, outcome.status, outcome.session))
                }
                is WorkoutOutcome.Kept -> local.update { it.copy(working = false, notice = outcome.notice) }
                WorkoutOutcome.Unavailable -> local.update { it.copy(working = false) }
            }
        }
    }

    override fun useDefault() = local.update { it.copy(personal = null) }

    override fun dismissNotice() = local.update { it.copy(notice = null) }

    /** Only an exercise of the session on screen can be started. */
    override fun startTimer(exerciseId: String) {
        val current = state.value
        val day = current.day ?: return
        val item = current.session.firstOrNull { it.exerciseId == exerciseId } ?: return
        timerFor = TimerOwner(day.status, day.modality)
        timer.start(item.timerPlan)
    }

    override fun pauseTimer() = timer.pause()

    override fun resumeTimer() = timer.resume()

    override fun completeSet() = timer.completeSet()

    override fun skipRest() = timer.skipRest()

    override fun finishTimer() = timer.finish()

    override fun closeTimer() = timer.close()

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
