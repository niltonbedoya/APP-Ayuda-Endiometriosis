package com.ayudaendo.app.domain.workout

import com.ayudaendo.shared.workout.SetTimerState
import com.ayudaendo.shared.workout.TimerPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Drives the shared [SetTimerState] machine in [scope]: [tick] waits one second (injected, so tests run in virtual
 * time). The ticker only runs while a countdown runs, and restarts from a full second after a pause.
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
