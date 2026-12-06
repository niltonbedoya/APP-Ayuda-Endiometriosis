package com.ayudaendo.app.domain.port

import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/**
 * The quick notes the user writes for a calendar date (S4): one free-text note per date, in the encrypted database
 * only (PRIV-1). They are never sent to the edge, never part of an agent request and never enter "Exportar mis
 * registros". Not to be confused with the optional note of a check-in.
 */
interface DayNoteRepository {
    /** The note of [date], or null when the day has none; emits again on every change. */
    fun observe(date: LocalDate): Flow<String?>

    suspend fun get(date: LocalDate): String?

    /** Inserts the note of [date], or replaces the one it already has. [text] is already trimmed and not empty. */
    suspend fun save(date: LocalDate, text: String)

    /** Deletes the note of [date]; a day without one is left as it is. */
    suspend fun delete(date: LocalDate)
}
