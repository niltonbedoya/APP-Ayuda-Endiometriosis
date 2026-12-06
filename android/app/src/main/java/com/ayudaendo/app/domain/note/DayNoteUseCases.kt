package com.ayudaendo.app.domain.note

import com.ayudaendo.app.domain.port.DayNoteRepository
import com.ayudaendo.shared.note.DayNoteAction
import com.ayudaendo.shared.note.DayNoteRules
import java.time.LocalDate

/**
 * Saves the note the user wrote for [date] (S4): the shared [DayNoteRules] trim it and decide. An empty note deletes
 * the day's note, a note over the limit is refused and nothing is stored. Returns what was done.
 */
class SaveDayNoteUseCase(private val notes: DayNoteRepository) {
    suspend operator fun invoke(date: LocalDate, raw: String): DayNoteAction {
        val decision = DayNoteRules.decide(raw)
        when (decision.action) {
            DayNoteAction.SAVE -> notes.save(date, decision.text)
            DayNoteAction.DELETE -> notes.delete(date)
            DayNoteAction.TOO_LONG -> Unit
        }
        return decision.action
    }
}
