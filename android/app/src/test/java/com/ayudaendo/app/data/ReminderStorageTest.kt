package com.ayudaendo.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.data.db.AppDatabase
import com.ayudaendo.app.data.db.RoomPersonalReminderRepository
import com.ayudaendo.app.data.db.RoomReminderLogRepository
import com.ayudaendo.shared.reminder.AlertOffset
import com.ayudaendo.shared.reminder.Reminder
import com.ayudaendo.shared.reminder.ReminderLogEntry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** S2, S3, S6: personal reminders and their log live in the encrypted database, one log row per occurrence. */
@RunWith(AndroidJUnit4::class)
class ReminderStorageTest {
    private lateinit var db: AppDatabase
    private lateinit var reminders: RoomPersonalReminderRepository
    private lateinit var log: RoomReminderLogRepository

    @Before
    fun setUp() {
        db = AppDatabase.create(ApplicationProvider.getApplicationContext<Context>(), name = null, openHelperFactory = null)
        reminders = RoomPersonalReminderRepository(db.personalReminderDao())
        log = RoomReminderLogRepository(db.reminderLogDao())
    }

    @After
    fun tearDown() = db.close()

    private fun entry(id: String, day: Int, minute: Int, name: String = "Paseo", markedDay: Int = day, markedMinute: Int = minute + 5) =
        ReminderLogEntry(id, name, day, minute, markedDay, markedMinute)

    @Test
    fun aReminderRoundTripsEveryFieldAndTheListKeepsTheOrderOfCreation() = runTest {
        val walk = Reminder("r-2", "Paseo 🌿", listOf(510, 1200), listOf(1, 3, 5), AlertOffset.MIN_10)
        val water = Reminder("r-1", "agua", listOf(0), listOf(7), AlertOffset.MIN_60)

        reminders.save(walk)
        reminders.save(water)

        assertEquals(walk, reminders.get("r-2"))
        assertEquals(listOf(walk, water), reminders.observeAll().first())
        assertEquals(listOf(walk, water), reminders.getAll())
    }

    /** As on iOS: `alert_offset` holds the shared entry name and `position` the order of creation, kept on edit. */
    @Test
    fun theStoredRowsMirrorTheIosColumns() = runTest {
        reminders.save(Reminder("r-1", "Paseo", listOf(510), listOf(1), AlertOffset.AT_TIME))
        reminders.save(Reminder("r-2", "Agua", listOf(600), listOf(2), AlertOffset.MIN_10))
        reminders.save(Reminder("r-1", "Paseo largo", listOf(480), listOf(6), AlertOffset.MIN_60))

        val rows = db.openHelper.readableDatabase.query("SELECT id, alert_offset, position FROM reminders ORDER BY id").use { c ->
            buildList { while (c.moveToNext()) add(listOf(c.getString(0), c.getString(1), c.getInt(2).toString())) }
        }
        assertEquals(listOf(listOf("r-1", "MIN_60", "1"), listOf("r-2", "MIN_10", "2")), rows)
        assertEquals(listOf("r-1", "r-2"), reminders.getAll().map { it.id })
    }

    @Test
    fun savingAgainReplacesTheReminderWithTheSameId() = runTest {
        reminders.save(Reminder("r-1", "Paseo", listOf(510), listOf(1), AlertOffset.AT_TIME))
        val edited = Reminder("r-1", "Paseo largo", listOf(480, 1140), listOf(6, 7), AlertOffset.MIN_15)

        reminders.save(edited)

        assertEquals(listOf(edited), reminders.getAll())
    }

    @Test
    fun deletingAReminderKeepsItsLogEntries() = runTest {
        reminders.save(Reminder("r-1", "Paseo", listOf(510), listOf(1), AlertOffset.AT_TIME))
        log.add(entry("r-1", 20_000, 510))

        reminders.delete("r-1")

        assertNull(reminders.get("r-1"))
        assertEquals(listOf(entry("r-1", 20_000, 510)), log.observeRange(19_999, 20_001).first())
    }

    @Test
    fun theFirstEntryOfAnOccurrenceWinsAndASecondOneIsIgnored() = runTest {
        assertTrue(log.add(entry("r-1", 20_000, 510, markedMinute = 515)))
        assertFalse(log.add(entry("r-1", 20_000, 510, name = "Otro nombre", markedMinute = 600)))

        assertEquals(listOf(entry("r-1", 20_000, 510, markedMinute = 515)), log.observeDay(20_000).first())
        assertEquals(entry("r-1", 20_000, 510, markedMinute = 515), log.get("r-1:20000:510"))
    }

    @Test
    fun dayAndRangeQueriesUseTheScheduledDay() = runTest {
        val before = entry("r-1", 19_999, 1_430, markedDay = 20_000, markedMinute = 10)
        val today = entry("r-1", 20_000, 510)
        val later = entry("r-2", 20_002, 600)
        listOf(later, today, before).forEach { log.add(it) }

        assertEquals(listOf(today), log.observeDay(20_000).first())
        assertEquals(listOf(before, today), log.observeRange(19_999, 20_001).first())
    }

    @Test
    fun deletingAnEntryRemovesOnlyThatOccurrence() = runTest {
        log.add(entry("r-1", 20_000, 510))
        log.add(entry("r-1", 20_000, 1_200))

        log.delete("r-1:20000:510")

        assertEquals(listOf(entry("r-1", 20_000, 1_200)), log.observeDay(20_000).first())
    }
}
