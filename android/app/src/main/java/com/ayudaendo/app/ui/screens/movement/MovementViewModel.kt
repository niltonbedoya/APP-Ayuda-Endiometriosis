package com.ayudaendo.app.ui.screens.movement

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayudaendo.app.domain.workout.DefaultSessionUseCase
import com.ayudaendo.app.domain.workout.MovementDay
import com.ayudaendo.app.domain.workout.ObserveMovementDayUseCase
import com.ayudaendo.app.domain.workout.RequestWorkoutUseCase
import com.ayudaendo.app.domain.port.AvatarStore
import com.ayudaendo.app.domain.workout.SetTimerController
import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.workout.ExerciseCatalog
import com.ayudaendo.shared.workout.MovementRules
import com.ayudaendo.shared.workout.PersonalizeNotice
import com.ayudaendo.shared.workout.SessionExercise
import com.ayudaendo.shared.workout.SetTimerState
import com.ayudaendo.shared.workout.WorkoutOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.InputStream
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
    val timer: SetTimerState? = null,
    /** The user's own avatar photo (JPEG bytes), or null to show the illustrated figure (S8). */
    val avatar: ByteArray? = null,
    /** True when the last picked photo could not be used. */
    val avatarFailed: Boolean = false,
)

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

    /** S8: saves the picked image (read from [open]) as the avatar, downscaled, in app-private storage only. */
    fun savePhoto(open: () -> InputStream?)

    fun removePhoto()

    fun dismissPhotoFailure()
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

    override fun savePhoto(open: () -> InputStream?) = Unit

    override fun removePhoto() = Unit

    override fun dismissPhotoFailure() = Unit
}

/** An accepted answer belongs to the day and the status it was checked for; anything else drops it. */
private data class Personal(val date: LocalDate, val status: TrafficLight, val session: List<SessionExercise>)

/** [fromSession]: started from the day's session (it must stay on screen) or from "Explorar por tipo" (only WEL-2 decides). */
private data class TimerOwner(val status: TrafficLight, val modality: Modality, val fromSession: Boolean)

private data class LocalState(
    val personal: Personal? = null,
    val working: Boolean = false,
    val notice: PersonalizeNotice? = null,
    val avatarFailed: Boolean = false,
)

class MovementViewModel(
    observeDay: ObserveMovementDayUseCase,
    private val defaultSession: DefaultSessionUseCase,
    private val requestWorkout: RequestWorkoutUseCase,
    private val clock: Clock,
    private val avatarStore: AvatarStore,
    private val catalog: ExerciseCatalog = ExerciseCatalog.DEFAULT,
) : ViewModel(), MovementActions {
    /** Follows the clock: the screen calls [refreshToday] when it resumes and when the date changes. */
    private val today = MutableStateFlow(LocalDate.now(clock))
    private val local = MutableStateFlow(LocalState())
    private val timer = SetTimerController(viewModelScope)

    /** The status and modality the running timer was started for. */
    private var timerFor: TimerOwner? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<MovementUiState> = combine(
        today.flatMapLatest { observeDay(it) },
        local,
        timer.state,
        avatarStore.photo,
    ) { day, s, timerState, avatar ->
        // WEL-2: a personalized session is shown only for the exact day and status the client gate checked.
        val personal = s.personal?.takeIf { it.date == day.date && it.status == day.checkIn }
        val session = personal?.session ?: defaultSession(day)
        // WEL-2: a timer never outlives the session it was started from (e.g. strength after the day turns RED).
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
            timer = shownTimer,
            avatar = avatar,
            avatarFailed = s.avatarFailed,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), MovementUiState())

    private fun SetTimerState.belongsTo(day: MovementDay, session: List<SessionExercise>): Boolean =
        timerFor?.let { it.status == day.status && it.modality == day.modality } == true &&
            if (timerFor?.fromSession == true) {
                session.any { it.exerciseId == plan.exerciseId }
            } else {
                catalog.byId(plan.exerciseId)?.let { MovementRules.canStart(it, day.checkIn) } == true
            }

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

    /**
     * An exercise of the session on screen, or any catalog exercise "Explorar por tipo" lists, as long as WEL-2 allows
     * it today: no strength exercise on a RED day or without a check-in ([MovementRules.canStart]).
     */
    override fun startTimer(exerciseId: String) {
        val current = state.value
        val day = current.day ?: return
        val fromSession = current.session.firstOrNull { it.exerciseId == exerciseId }
        val item = fromSession ?: catalog.byId(exerciseId)
            ?.takeIf { MovementRules.canStart(it, day.checkIn) }
            ?.let { SessionExercise(it.id, it.defaultSets, it.dose, it.restSeconds, it.modality, it.loadTags) }
            ?: return
        timerFor = TimerOwner(day.status, day.modality, fromSession = fromSession != null)
        timer.start(item.timerPlan)
    }

    override fun pauseTimer() = timer.pause()

    override fun resumeTimer() = timer.resume()

    override fun completeSet() = timer.completeSet()

    override fun skipRest() = timer.skipRest()

    override fun finishTimer() = timer.finish()

    override fun closeTimer() = timer.close()

    override fun savePhoto(open: () -> InputStream?) {
        viewModelScope.launch {
            val saved = try {
                avatarStore.save(open)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            local.update { it.copy(avatarFailed = !saved) }
        }
    }

    override fun removePhoto() {
        viewModelScope.launch {
            try {
                avatarStore.remove()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Not logged (PRIV-1); the photo is still shown, so the user can try again.
            }
        }
    }

    override fun dismissPhotoFailure() = local.update { it.copy(avatarFailed = false) }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
