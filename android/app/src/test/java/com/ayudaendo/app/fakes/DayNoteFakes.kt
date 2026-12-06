package com.ayudaendo.app.fakes

import com.ayudaendo.app.domain.port.DayNoteRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/** In-memory [DayNoteRepository]. */
class FakeDayNoteRepository : DayNoteRepository {
    val stored = MutableStateFlow<Map<LocalDate, String>>(emptyMap())

    /** Every write fails, e.g. storage that cannot be written. */
    var failOnWrite = false

    override fun observe(date: LocalDate): Flow<String?> = stored.map { it[date] }

    override suspend fun get(date: LocalDate): String? = stored.value[date]

    override suspend fun save(date: LocalDate, text: String) {
        if (failOnWrite) error("storage unwritable")
        stored.value += (date to text)
    }

    override suspend fun delete(date: LocalDate) {
        if (failOnWrite) error("storage unwritable")
        stored.value -= date
    }
}
