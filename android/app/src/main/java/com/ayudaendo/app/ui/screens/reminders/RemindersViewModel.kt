package com.ayudaendo.app.ui.screens.reminders

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ayudaendo.app.domain.port.PersonalReminderRepository
import com.ayudaendo.app.domain.port.ReminderAlarms
import com.ayudaendo.app.domain.reminder.DeleteReminderUseCase
import com.ayudaendo.app.domain.reminder.MarkReminderDoneUseCase
import com.ayudaendo.app.domain.reminder.ObserveReminderDayUseCase
import com.ayudaendo.app.domain.reminder.SaveReminderUseCase
import com.ayudaendo.app.domain.reminder.UndoReminderUseCase
import com.ayudaendo.shared.reminder.AlertOffset
import com.ayudaendo.shared.reminder.DayItem
import com.ayudaendo.shared.reminder.Reminder
import com.ayudaendo.shared.reminder.ReminderError
import com.ayudaendo.shared.reminder.ReminderLog
import com.ayudaendo.shared.reminder.ReminderRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.util.UUID

data class RemindersUiState(
    val today: LocalDate,
    val loading: Boolean = true,
    val failed: Boolean = false,
    /** Today's occurrences by time, each with its "Hecho" entry or none. */
    val todayItems: List<DayItem> = emptyList(),
    val reminders: List<Reminder> = emptyList(),
    val exactAlarmsAllowed: Boolean = true,
) {
    private val todayEpochDay: Int get() = Math.toIntExact(today.toEpochDay())

    /** "Deshacer" is offered only on the scheduled day ([ReminderLog.canUndo]). */
    fun canUndo(item: DayItem): Boolean = item.entry?.let { ReminderLog.canUndo(it, todayEpochDay) } == true
}

/**
 * "Recordatorios" (S2, S3): today's occurrences with their "Hecho" and "Deshacer" buttons, and the list of
 * reminders. "Today" and the exact-alarm state are read again by [refresh] when the screen returns or the date
 * changes.
 */
class RemindersViewModel(
    observeDay: ObserveReminderDayUseCase,
    private val markDone: MarkReminderDoneUseCase,
    private val undo: UndoReminderUseCase,
    private val alarms: ReminderAlarms,
    private val clock: Clock,
) : ViewModel() {
    private val today = MutableStateFlow(LocalDate.now(clock))
    private val exactAllowed = MutableStateFlow(alarms.exactAlarmsAllowed())

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<RemindersUiState> = combine(
        today.flatMapLatest { day ->
            observeDay(Math.toIntExact(day.toEpochDay()))
                .map { RemindersUiState(day, loading = false, todayItems = it.items, reminders = it.reminders) }
                // Never logged: the error could describe stored content (PRIV-1).
                .catch { emit(RemindersUiState(day, loading = false, failed = true)) }
        },
        exactAllowed,
    ) { loaded, exact -> loaded.copy(exactAlarmsAllowed = exact) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, RemindersUiState(today.value, exactAlarmsAllowed = exactAllowed.value))

    fun refresh() {
        today.value = LocalDate.now(clock)
        exactAllowed.value = alarms.exactAlarmsAllowed()
    }

    fun markDone(item: DayItem) {
        viewModelScope.launch { quietly { markDone(item.occurrence.reminderId, item.occurrence.epochDay, item.occurrence.minuteOfDay) } }
    }

    fun undo(item: DayItem) {
        viewModelScope.launch { quietly { undo(item.occurrence.key) } }
    }
}

/** A failed write leaves the list as it is: the button stays and the user can tap it again. Never logged (PRIV-1). */
private suspend fun quietly(block: suspend () -> Unit) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
    }
}

data class ReminderEditorUiState(
    val isNew: Boolean,
    val loading: Boolean = false,
    val name: String = "",
    val times: List<Int> = emptyList(),
    val days: List<Int> = emptyList(),
    val alertOffset: AlertOffset = AlertOffset.AT_TIME,
    /** Every error of the last save attempt, kept up to date while the user fixes them. */
    val errors: List<ReminderError> = emptyList(),
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
) {
    /** What the name counter shows: the code points of the trimmed name, as the 60-character limit counts them. */
    val nameLength: Int get() = ReminderRules.nameLength(ReminderRules.normalizedName(name))
}

sealed interface ReminderEditorEvent {
    data object Saved : ReminderEditorEvent

    data object Deleted : ReminderEditorEvent

    /** The reminder to edit no longer exists. */
    data object Missing : ReminderEditorEvent
}

/**
 * Add or edit a reminder (S2). The fields live in [savedState], so they survive process death. Saving goes through
 * the shared validation, which reports every error at once; nothing is saved until all are fixed. The name is the
 * user's own content and is never checked against any word list (S5).
 */
class ReminderEditorViewModel(
    private val reminderId: String?,
    reminders: PersonalReminderRepository,
    private val save: SaveReminderUseCase,
    private val delete: DeleteReminderUseCase,
    private val savedState: SavedStateHandle = SavedStateHandle(),
    newId: () -> String = { UUID.randomUUID().toString() },
) : ViewModel() {
    private val id: String = reminderId ?: savedState.get<String>(ID) ?: newId().also { savedState[ID] = it }
    private val attempted = MutableStateFlow(savedState.get<Boolean>(ATTEMPTED) == true)
    private val _state = MutableStateFlow(restored())
    val state: StateFlow<ReminderEditorUiState> = _state.asStateFlow()

    private val _events = Channel<ReminderEditorEvent>(Channel.BUFFERED)
    val events: Flow<ReminderEditorEvent> = _events.receiveAsFlow()

    init {
        if (reminderId != null && savedState.get<Boolean>(LOADED) != true) {
            _state.update { it.copy(loading = true) }
            viewModelScope.launch {
                val stored = try {
                    reminders.get(reminderId)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (stored == null) {
                    _events.send(ReminderEditorEvent.Missing)
                    return@launch
                }
                savedState[LOADED] = true
                edit { it.copy(loading = false, name = stored.name, times = stored.times, days = stored.days, alertOffset = stored.alertOffset) }
            }
        }
    }

    /** Ignored when the trimmed name would pass [ReminderRules.NAME_MAX_LENGTH] code points. */
    fun setName(raw: String) {
        if (ReminderRules.nameLength(ReminderRules.normalizedName(raw)) > ReminderRules.NAME_MAX_LENGTH) return
        edit { it.copy(name = raw) }
    }

    fun addTime(minuteOfDay: Int) = edit { it.copy(times = (it.times + minuteOfDay).distinct().sorted()) }

    fun changeTime(old: Int, new: Int) = edit { it.copy(times = (it.times - old + new).distinct().sorted()) }

    fun removeTime(minuteOfDay: Int) = edit { it.copy(times = it.times - minuteOfDay) }

    fun toggleDay(isoDay: Int) = edit { it.copy(days = if (isoDay in it.days) it.days - isoDay else (it.days + isoDay).sorted()) }

    fun setAlert(offset: AlertOffset) = edit { it.copy(alertOffset = offset) }

    fun save() {
        val current = _state.value
        if (current.loading || current.saving) return
        attempted.value = true
        savedState[ATTEMPTED] = true
        edit { it.copy(saving = true, saveFailed = false) }
        viewModelScope.launch {
            val validation = try {
                save(id, current.name, current.times, current.days, current.alertOffset)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Never logged: the message could carry the name (PRIV-1).
                edit { it.copy(saving = false, saveFailed = true) }
                return@launch
            }
            edit { it.copy(saving = false) }
            if (validation.isValid) _events.send(ReminderEditorEvent.Saved)
        }
    }

    /** Call only after the user confirmed. Its past "Hecho" entries stay. */
    fun delete() {
        if (reminderId == null) return
        viewModelScope.launch {
            try {
                delete(reminderId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                edit { it.copy(saveFailed = true) }
                return@launch
            }
            _events.send(ReminderEditorEvent.Deleted)
        }
    }

    private fun edit(change: (ReminderEditorUiState) -> ReminderEditorUiState) {
        val next = change(_state.value).let { it.copy(errors = if (attempted.value) validate(it) else emptyList()) }
        _state.value = next
        savedState[NAME] = next.name
        savedState[TIMES] = ArrayList(next.times)
        savedState[DAYS] = ArrayList(next.days)
        savedState[ALERT] = next.alertOffset.name
    }

    private fun validate(s: ReminderEditorUiState): List<ReminderError> = ReminderRules.validate(id, s.name, s.times, s.days, s.alertOffset).errors

    private fun restored(): ReminderEditorUiState {
        val base = ReminderEditorUiState(
            isNew = reminderId == null,
            name = savedState.get<String>(NAME).orEmpty(),
            times = savedState.get<ArrayList<Int>>(TIMES).orEmpty(),
            days = savedState.get<ArrayList<Int>>(DAYS).orEmpty(),
            alertOffset = savedState.get<String>(ALERT)?.let { name -> AlertOffset.entries.firstOrNull { it.name == name } } ?: AlertOffset.AT_TIME,
        )
        return base.copy(errors = if (attempted.value) validate(base) else emptyList())
    }

    private companion object {
        const val ID = "reminder_id"
        const val LOADED = "reminder_loaded"
        const val ATTEMPTED = "reminder_attempted"
        const val NAME = "reminder_name"
        const val TIMES = "reminder_times"
        const val DAYS = "reminder_days"
        const val ALERT = "reminder_alert"
    }
}
