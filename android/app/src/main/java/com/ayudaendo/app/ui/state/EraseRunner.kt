package com.ayudaendo.app.ui.state

import com.ayudaendo.app.domain.port.LocalDataEraser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** [running] stays true after a complete erase, so nothing can be tapped while the app restarts. */
data class EraseState(val running: Boolean = false, val failed: Boolean = false)

/**
 * The one way screens erase local data: at most one erase at a time, a failure stays visible
 * (and can be retried), and [start]'s callback runs only after everything was erased.
 */
class EraseRunner(private val eraser: LocalDataEraser, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(EraseState())
    val state: StateFlow<EraseState> = _state.asStateFlow()

    fun start(onErased: suspend () -> Unit) {
        if (_state.value.running) return
        _state.value = EraseState(running = true)
        scope.launch {
            try {
                eraser.eraseAll()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.value = EraseState(failed = true)
                return@launch
            }
            onErased()
        }
    }
}
