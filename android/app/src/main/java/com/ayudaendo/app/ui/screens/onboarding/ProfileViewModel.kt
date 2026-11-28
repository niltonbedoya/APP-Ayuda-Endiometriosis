package com.ayudaendo.app.ui.screens.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.app.domain.profile.ProfileError
import com.ayudaendo.app.domain.profile.ProfileInput
import com.ayudaendo.app.domain.profile.ProfileSaveResult
import com.ayudaendo.app.domain.profile.SaveProfileUseCase
import com.ayudaendo.shared.model.RiskProfile
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate

data class ProfileUiState(
    val input: ProfileInput = ProfileInput(),
    val errors: Set<ProfileError> = emptySet(),
    val today: LocalDate,
)

interface ProfileActions {
    fun setLastPeriodStart(date: LocalDate)
    fun setCycleLength(days: Int)
    fun setPeriodLength(days: Int)
    fun setRisk(risk: RiskProfile)
    fun save()
}

class ProfileViewModel(
    profiles: ProfileRepository,
    private val saveProfile: SaveProfileUseCase,
    clock: Clock,
) : ViewModel(), ProfileActions {
    private val _state = MutableStateFlow(ProfileUiState(today = LocalDate.now(clock)))
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    private val _saved = Channel<Unit>(Channel.CONFLATED)
    val saved: Flow<Unit> = _saved.receiveAsFlow()

    init {
        viewModelScope.launch {
            profiles.get()?.let { existing -> _state.update { it.copy(input = ProfileInput.from(existing)) } }
        }
    }

    private fun edit(change: (ProfileInput) -> ProfileInput) = _state.update { it.copy(input = change(it.input), errors = emptySet()) }

    override fun setLastPeriodStart(date: LocalDate) = edit { it.copy(lastPeriodStart = date) }

    override fun setCycleLength(days: Int) = edit { it.copy(cycleLength = days) }

    override fun setPeriodLength(days: Int) = edit { it.copy(periodLength = days) }

    override fun setRisk(risk: RiskProfile) = edit { it.copy(risk = risk) }

    override fun save() {
        viewModelScope.launch {
            when (val result = saveProfile(_state.value.input)) {
                is ProfileSaveResult.Invalid -> _state.update { it.copy(errors = result.errors) }
                is ProfileSaveResult.Saved -> _saved.send(Unit)
            }
        }
    }
}
