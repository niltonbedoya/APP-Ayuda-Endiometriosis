package com.ayudaendo.app.domain.workout

import com.ayudaendo.shared.workout.DoseKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What one exercise asks for: [sets] sets of [amount] seconds ([DoseKind.TIME]) or repetitions ([DoseKind.REPS]). */
data class TimerPlan(
    val exerciseId: String,
    val sets: Int,
    val doseKind: DoseKind,
    val amount: Int,
    val restSeconds: Int,
) {
    init {
        require(sets >= 1) { "sets must be >= 1, was $sets" }
        require(amount >= 1) { "amount must be >= 1, was $amount" }
        require(restSeconds >= 0) { "restSeconds must be >= 0, was $restSeconds" }
    }
}

enum class TimerPhase { WORK, REST, FINISHED }

/**
 * The set timer (P6-S5) as a pure state machine. A timed dose counts its work seconds down, then the rest; a
 * repetition dose waits for [completeSet] and then counts the rest. There is no rest after the last set.
 * [remainingSeconds] is null while nothing counts down (repetitions, or finished). [set] stays within
 * 1..[TimerPlan.sets] in every phase: finishing keeps the last set, so it can be shown as is.
 */
data class SetTimerState(
    val plan: TimerPlan,
    val set: Int,
    val phase: TimerPhase,
    val remainingSeconds: Int?,
    val paused: Boolean = false,
) {
    /** True while a countdown runs: the ticker only needs to run then. */
    val counting: Boolean get() = remainingSeconds != null && !paused && phase != TimerPhase.FINISHED

    /** One second passed. */
    fun tick(): SetTimerState {
        if (!counting) return this
        val left = requireNotNull(remainingSeconds) - 1
        if (left > 0) return copy(remainingSeconds = left)
        return when (phase) {
            TimerPhase.WORK -> afterWork()
            TimerPhase.REST -> nextSet()
            TimerPhase.FINISHED -> this
        }
    }

    /** "Serie hecha": ends the current work phase (repetitions, or a timed set the user ends early). */
    fun completeSet(): SetTimerState = if (phase == TimerPhase.WORK) afterWork() else this

    fun skipRest(): SetTimerState = if (phase == TimerPhase.REST) nextSet() else this

    fun pause(): SetTimerState = if (phase == TimerPhase.FINISHED) this else copy(paused = true)

    fun resume(): SetTimerState = copy(paused = false)

    fun finish(): SetTimerState = copy(phase = TimerPhase.FINISHED, remainingSeconds = null, paused = false)

    private fun afterWork(): SetTimerState = when {
        set >= plan.sets -> finish()
        plan.restSeconds == 0 -> nextSet()
        else -> copy(phase = TimerPhase.REST, remainingSeconds = plan.restSeconds)
    }

    private fun nextSet(): SetTimerState = work(plan, set + 1).copy(paused = paused)

    companion object {
        fun start(plan: TimerPlan): SetTimerState = work(plan, 1)

        private fun work(plan: TimerPlan, set: Int) = SetTimerState(
            plan = plan,
            set = set,
            phase = TimerPhase.WORK,
            remainingSeconds = if (plan.doseKind == DoseKind.TIME) plan.amount else null,
        )
    }
}

/**
 * Drives [SetTimerState] in [scope]: [tick] waits one second (injected, so tests run in virtual time). The ticker
 * only runs while a countdown runs, and restarts from a full second after a pause.
 */
class SetTimerController(
    private val scope: CoroutineScope,
    private val tick: suspend () -> Unit = { delay(ONE_SECOND_MS) },
) {
    private val _state = MutableStateFlow<SetTimerState?>(null)
    val state: StateFlow<SetTimerState?> = _state.asStateFlow()
    private var ticker: Job? = null

    fun start(plan: TimerPlan) = set(SetTimerState.start(plan))

    fun pause() = update(SetTimerState::pause)

    fun resume() = update(SetTimerState::resume)

    fun completeSet() = update(SetTimerState::completeSet)

    fun skipRest() = update(SetTimerState::skipRest)

    fun finish() = update(SetTimerState::finish)

    /** Closes the timer (back to the session). */
    fun close() = set(null)

    /** A transition that changes nothing (e.g. "skip rest" while working) leaves the running ticker untouched. */
    private fun update(transition: (SetTimerState) -> SetTimerState) {
        val current = _state.value ?: return
        val next = transition(current)
        if (next != current) set(next)
    }

    private fun set(next: SetTimerState?) {
        ticker?.cancel()
        ticker = null
        _state.value = next
        if (next?.counting == true) {
            ticker = scope.launch {
                while (true) {
                    tick()
                    val current = _state.value ?: break
                    val ticked = current.tick()
                    _state.value = ticked
                    if (!ticked.counting) break
                }
            }
        }
    }

    private companion object {
        const val ONE_SECOND_MS = 1_000L
    }
}
