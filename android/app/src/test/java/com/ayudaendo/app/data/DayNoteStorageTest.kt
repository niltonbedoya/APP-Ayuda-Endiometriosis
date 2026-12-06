package com.ayudaendo.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.ayudaendo.app.data.db.AppDatabase
import com.ayudaendo.app.data.db.RoomDayNoteRepository
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** S4: one note per calendar date in the encrypted database; a note can be written, read, edited and deleted. */
@RunWith(AndroidJUnit4::class)
class DayNoteStorageTest {
    private lateinit var db: AppDatabase
    private lateinit var notes: RoomDayNoteRepository
    private val day = LocalDate.of(2026, 11, 28)

    @Before
    fun setUp() {
        db = AppDatabase.create(ApplicationProvider.getApplicationContext<Context>(), name = null, openHelperFactory = null)
        notes = RoomDayNoteRepository(db.dayNoteDao(), Clock.fixed(Instant.ofEpochMilli(7_000), ZoneOffset.UTC))
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun aDayWithoutANoteReadsNull() = runTest {
        assertNull(notes.get(day))
    }

    @Test
    fun aNoteRoundTripsItsTextIncludingLineBreaksAndEmoji() = runTest {
        val text = "Primera línea\nSegunda \uD83C\uDF3F"

        notes.save(day, text)

        assertEquals(text, notes.get(day))
    }

    @Test
    fun savingAgainEditsTheSameDaysNoteInsteadOfAddingAnother() = runTest {
        notes.save(day, "antes")
        notes.save(day, "después")

        assertEquals("después", notes.get(day))
        assertEquals(1, db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM day_notes").use { it.moveToFirst(); it.getInt(0) })
    }

    @Test
    fun eachDateKeepsItsOwnNote() = runTest {
        notes.save(day, "hoy")
        notes.save(day.plusDays(1), "mañana")

        assertEquals("hoy", notes.get(day))
        assertEquals("mañana", notes.get(day.plusDays(1)))
    }

    @Test
    fun deletingRemovesOnlyThatDaysNote() = runTest {
        notes.save(day, "hoy")
        notes.save(day.plusDays(1), "mañana")

        notes.delete(day)

        assertNull(notes.get(day))
        assertEquals("mañana", notes.get(day.plusDays(1)))
    }

    @Test
    fun observingADayFollowsEveryChange() = runTest {
        notes.observe(day).test {
            assertNull(awaitItem())
            notes.save(day, "uno")
            assertEquals("uno", awaitItem())
            notes.save(day, "dos")
            assertEquals("dos", awaitItem())
            notes.delete(day)
            assertNull(awaitItem())
        }
    }

    @Test
    fun theUpdateTimeIsTheClockInstantInEpochMilliseconds() = runTest {
        notes.save(day, "uno")

        val stored = db.openHelper.readableDatabase.query("SELECT updated_at FROM day_notes").use { it.moveToFirst(); it.getLong(0) }
        assertEquals(7_000L, stored)
    }
}
