package com.ayudaendo.app.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayudaendo.app.domain.model.UserProfile
import com.ayudaendo.app.domain.port.LocalDataEraser
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.app.domain.port.ReminderScheduler
import com.ayudaendo.app.domain.port.ReminderSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val profile: UserProfile? = null,
    val reminderEnabled: Boolean = false,
    val erasing: Boolean = false,
    val eraseFailed: Boolean = false,
)

sealed interface SettingsEvent {
    data object Erased : SettingsEvent
}

class SettingsViewModel(
    profiles: ProfileRepository,
    private val reminderSettings: ReminderSettings,
    private val reminderScheduler: ReminderScheduler,
    private val eraser: LocalDataEraser,
) : ViewModel() {
    private val erase = MutableStateFlow(EraseState())

    val state: StateFlow<SettingsUiState> =
        combine(profiles.observe(), reminderSettings.enabled, erase) { profile, reminder, e ->
            SettingsUiState(profile, reminder, e.running, e.failed)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, SettingsUiState())

    private val _events = Channel<SettingsEvent>(Channel.BUFFERED)
    val events: Flow<SettingsEvent> = _events.receiveAsFlow()

    /** Turning the reminder on assumes notification permission was already handled by the screen. */
    fun setReminder(enabled: Boolean) {
        viewModelScope.launch {
            reminderSettings.setEnabled(enabled)
            if (enabled) reminderScheduler.schedule() else reminderScheduler.cancel()
        }
    }

    fun eraseAll() {
        if (erase.value.running) return
        erase.value = EraseState(running = true)
        viewModelScope.launch {
            try {
                eraser.eraseAll()
                _events.send(SettingsEvent.Erased)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                erase.value = EraseState(failed = true)
            }
        }
    }

    private data class EraseState(val running: Boolean = false, val failed: Boolean = false)
}
