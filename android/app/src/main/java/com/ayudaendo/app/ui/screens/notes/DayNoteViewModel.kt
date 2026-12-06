package com.ayudaendo.app.ui.screens.notes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayudaendo.app.domain.note.SaveDayNoteUseCase
import com.ayudaendo.app.domain.port.DayNoteRepository
import com.ayudaendo.shared.note.DayNoteAction
import com.ayudaendo.shared.note.DayNoteRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/** The sheet of one day's note (S4): closed while [date] is null. [draft] is what the user typed, not yet saved. */
data class DayNoteUiState(
    val date: LocalDate? = null,
    val loading: Boolean = false,
    /** The day already has a stored note, so "Borrar nota" is offered. */
    val hasSaved: Boolean = false,
    val draft: String = "",
    /** The last save or delete failed; the draft is kept. */
    val failed: Boolean = false,
) {
    /** The characters the 500 limit counts: the trimmed draft, in code points. */
    val length: Int get() = DayNoteRules.length(DayNoteRules.normalized(draft))

    val tooLong: Boolean get() = length > DayNoteRules.MAX_LENGTH
}

/** What the screens do with the sheet: open a day, type, save, delete or dismiss. */
interface DayNoteActions {
    fun open(date: LocalDate)
    fun setDraft(text: String)
    fun save()
    fun delete()
    fun close()
}

/**
 * The note sheet shared by "Hoy" and "Calendario" (S4). Saving applies the shared [DayNoteRules] through
 * [SaveDayNoteUseCase]: trimmed, at most 500 characters, an empty note deletes the day's note. On success or delete
 * the sheet closes; a note that is too long or a failed write keeps it open with the draft.
 */
class DayNoteViewModel(
    private val notes: DayNoteRepository,
    private val saveNote: SaveDayNoteUseCase,
) : ViewModel(), DayNoteActions {
    private val mutableState = MutableStateFlow(DayNoteUiState())
    val state: StateFlow<DayNoteUiState> = mutableState.asStateFlow()
    private var loadJob: Job? = null

    override fun open(date: LocalDate) {
        loadJob?.cancel()
        mutableState.value = DayNoteUiState(date = date, loading = true)
        loadJob = viewModelScope.launch {
            val saved = try {
                notes.get(date)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            // A day opened meanwhile owns the sheet.
            mutableState.update { if (it.date == date) it.copy(loading = false, hasSaved = saved != null, draft = saved ?: "") else it }
        }
    }

    override fun setDraft(text: String) = mutableState.update { it.copy(draft = text, failed = false) }

    override fun save() {
        val current = mutableState.value
        val date = current.date ?: return
        if (current.loading) return
        viewModelScope.launch {
            try {
                if (saveNote(date, current.draft) != DayNoteAction.TOO_LONG) mutableState.value = DayNoteUiState()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.update { it.copy(failed = true) }
            }
        }
    }

    override fun delete() {
        val date = mutableState.value.date ?: return
        viewModelScope.launch {
            try {
                notes.delete(date)
                mutableState.value = DayNoteUiState()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.update { it.copy(failed = true) }
            }
        }
    }

    override fun close() {
        loadJob?.cancel()
        mutableState.value = DayNoteUiState()
    }
}
