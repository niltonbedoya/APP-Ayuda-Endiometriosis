package com.ayudaendo.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import com.ayudaendo.app.domain.port.DayNoteRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.LocalDate

/**
 * The note of one calendar date (S4). [date] is the ISO local date (the key, like `check_ins`), [text] the trimmed
 * note and [updatedAt] the epoch milliseconds of the last save. The column names mirror the iOS table.
 */
@Entity(tableName = "day_notes")
data class DayNoteEntity(
    @PrimaryKey val date: LocalDate,
    val text: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Dao
interface DayNoteDao {
    @Upsert
    suspend fun upsert(entity: DayNoteEntity)

    @Query("SELECT text FROM day_notes WHERE date = :date")
    fun observe(date: LocalDate): Flow<String?>

    @Query("SELECT text FROM day_notes WHERE date = :date")
    suspend fun get(date: LocalDate): String?

    @Query("DELETE FROM day_notes WHERE date = :date")
    suspend fun delete(date: LocalDate)
}

class RoomDayNoteRepository(private val dao: DayNoteDao, private val clock: Clock) : DayNoteRepository {
    override fun observe(date: LocalDate): Flow<String?> = dao.observe(date).map { it }.distinctUntilChanged()

    override suspend fun get(date: LocalDate): String? = dao.get(date)

    override suspend fun save(date: LocalDate, text: String) = dao.upsert(DayNoteEntity(date, text, clock.millis()))

    override suspend fun delete(date: LocalDate) = dao.delete(date)
}
