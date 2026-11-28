package com.ayudaendo.app.ui.screens.checkin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayudaendo.app.domain.checkin.SubmitCheckInUseCase
import com.ayudaendo.app.domain.checkin.SubmitResult
import com.ayudaendo.app.domain.model.toDraft
import com.ayudaendo.app.domain.port.CheckInRepository
import com.ayudaendo.shared.checkin.CheckInDraft
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.PainOnset
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.Symptom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate

data class CheckInUiState(
    val draft: CheckInDraft = CheckInDraft(),
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
)

sealed interface CheckInEvent {
    /** SAF-1: emitted before anything else when triage redirects. */
    data class Emergency(val reasons: List<EmergencyReason>) : CheckInEvent

    data object Saved : CheckInEvent
}

class CheckInViewModel(
    private val submit: SubmitCheckInUseCase,
    checkIns: CheckInRepository,
    clock: Clock,
) : ViewModel(), CheckInActions {
    private val _state = MutableStateFlow(CheckInUiState())
    val state: StateFlow<CheckInUiState> = _state.asStateFlow()

    private val _events = Channel<CheckInEvent>(Channel.BUFFERED)
    val events: Flow<CheckInEvent> = _events.receiveAsFlow()

    private var edited = false

    init {
        viewModelScope.launch {
            val existing = checkIns.observe(LocalDate.now(clock)).first()
            if (existing != null && !edited) _state.update { it.copy(draft = existing.toDraft()) }
        }
    }

    private fun edit(change: (CheckInDraft) -> CheckInDraft) {
        edited = true
        _state.update { it.copy(draft = change(it.draft), saveFailed = false) }
    }

    override fun setPain(score: Int) = edit { it.copy(painScore = score) }

    override fun setOnset(onset: PainOnset) = edit { it.copy(painOnset = onset) }

    override fun setEnergy(level: Int) = edit { it.copy(energy = level) }

    override fun setBloating(level: Int) = edit { it.copy(bloating = level) }

    override fun setBleeding(level: BleedingLevel) = edit { it.copy(bleedingLevel = level) }

    override fun toggleSymptom(symptom: Symptom) = edit { draft ->
        draft.copy(symptoms = if (symptom in draft.symptoms) draft.symptoms - symptom else draft.symptoms + symptom)
    }

    override fun setNote(note: String) = edit { it.copy(note = note.take(CheckInDraft.NOTE_MAX_LENGTH)) }

    override fun save() {
        val current = _state.value
        if (current.saving || !current.draft.isComplete) return
        _state.update { it.copy(saving = true, saveFailed = false) }
        viewModelScope.launch {
            var routedToEmergency = false
            val result = try {
                submit(current.draft) { reasons ->
                    // SAF-1: the emergency route goes out before anything that could fail afterwards.
                    _events.send(CheckInEvent.Emergency(reasons))
                    routedToEmergency = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Not logged: the failure may carry the draft (PRIV-1). The emergency screen, if any, already took over.
                _state.update { it.copy(saving = false, saveFailed = !routedToEmergency) }
                return@launch
            }
            val emergency = result.evaluation.status == SafetyStatus.EMERGENCY_REDIRECT
            _state.update { it.copy(saving = false, saveFailed = !emergency && result is SubmitResult.NotSaved) }
            if (!emergency && result is SubmitResult.Saved) _events.send(CheckInEvent.Saved)
        }
    }
}
