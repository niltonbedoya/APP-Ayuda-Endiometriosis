package com.ayudaendo.app.data

import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.ayudaendo.app.data.crypto.KeyWrapper
import com.ayudaendo.app.data.crypto.PassphraseManager
import com.ayudaendo.app.data.db.AppDatabase
import org.robolectric.Shadows.shadowOf
import com.ayudaendo.app.fakes.MutableClock
import com.ayudaendo.app.data.reminder.AlarmManagerReminderAlarms
import com.ayudaendo.app.data.db.clearAndClose
import com.ayudaendo.app.data.db.RoomCheckInRepository
import com.ayudaendo.app.data.db.RoomConsentRepository
import com.ayudaendo.app.data.db.RoomInstallTokenStore
import com.ayudaendo.app.data.db.RoomNutritionPlanRepository
import com.ayudaendo.app.data.db.RoomProfileRepository
import com.ayudaendo.app.data.db.RoomDayNoteRepository
import com.ayudaendo.app.data.db.RoomPersonalReminderRepository
import com.ayudaendo.app.data.db.RoomReminderLogRepository
import com.ayudaendo.shared.reminder.AlertOffset
import com.ayudaendo.shared.reminder.Reminder
import com.ayudaendo.shared.reminder.ReminderLogEntry
import com.ayudaendo.app.domain.model.ConsentRecord
import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.fakes.FakeReminderScheduler
import com.ayudaendo.app.fakes.FakeReminderSettings
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.fakes.samplePlan
import com.ayudaendo.app.fakes.sampleProfile
import com.ayudaendo.shared.model.FlowLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.TrafficLight
import kotlinx.coroutines.flow.first
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.time.Instant
import javax.crypto.AEADBadTagException

@RunWith(AndroidJUnit4::class)
class RoomRepositoriesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var checkIns: RoomCheckInRepository
    private lateinit var profiles: RoomProfileRepository
    private lateinit var consents: RoomConsentRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // Plain in-memory SQLite: the open-helper factory is injectable, so JVM tests skip SQLCipher.
        db = AppDatabase.create(context, name = null, openHelperFactory = null)
        checkIns = RoomCheckInRepository(db.checkInDao())
        profiles = RoomProfileRepository(db.profileDao())
        consents = RoomConsentRepository(db.consentDao())
    }

    @After
    fun tearDown() {
        if (db.isOpen) db.close()
    }

    private fun record(
        date: java.time.LocalDate,
        pain: Int = 3,
        light: TrafficLight = TrafficLight.YELLOW,
    ) = DailyCheckIn(
        date = date,
        checkIn = CheckIn(pain, 3, 1, FlowLevel.LIGHT),
        note = "nota",
        trafficLight = light,
    )

    @Test
    fun upsertKeepsOneCheckInPerDateAndRoundTripsEveryField() = runTest {
        val hardDay = record(TODAY, pain = 10, light = TrafficLight.RED)
        checkIns.save(record(TODAY))
        checkIns.save(hardDay)

        assertEquals(hardDay, checkIns.observe(TODAY).first())
        assertEquals(listOf(hardDay), checkIns.observeRange(TODAY, TODAY).first())
    }

    @Test
    fun monthQueryReturnsOnlyDaysInRangeOrderedByDate() = runTest {
        val first = TODAY.withDayOfMonth(1)
        val last = TODAY.withDayOfMonth(TODAY.lengthOfMonth())
        listOf(last, first.minusDays(1), first, TODAY, last.plusDays(1)).forEach { checkIns.save(record(it)) }

        assertEquals(listOf(first, TODAY, last), checkIns.observeRange(first, last).first().map { it.date })
    }

    @Test
    fun profileAndConsentAreSingletonsThatEmitUpdates() = runTest {
        profiles.observe().test {
            assertNull(awaitItem())
            profiles.save(sampleProfile())
            assertEquals(sampleProfile(), awaitItem())
            val updated = sampleProfile().copy(cycleLength = 35)
            profiles.save(updated)
            assertEquals(updated, awaitItem())
            assertEquals(updated, profiles.get())
        }

        consents.save(ConsentRecord(1, Instant.ofEpochMilli(1_000)))
        consents.save(ConsentRecord(2, Instant.ofEpochMilli(2_000)))
        assertEquals(ConsentRecord(2, Instant.ofEpochMilli(2_000)), consents.observe().first())
    }

    @Test
    fun eraseAllWipesEveryTableIncludingTheMenuAndInstallTokenPassphrasePreferencesRemindersAndDayNotes() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // A file-backed database proves the rows are cleared even if deleting the file were to fail.
        val fileDb = AppDatabase.create(context, name = "erase-test.db", openHelperFactory = null)
        RoomCheckInRepository(fileDb.checkInDao()).save(record(TODAY))
        RoomProfileRepository(fileDb.profileDao()).save(sampleProfile())
        RoomConsentRepository(fileDb.consentDao()).save(ConsentRecord(1, Instant.EPOCH))
        RoomNutritionPlanRepository(fileDb.nutritionPlanDao()).saveActive(samplePlan())
        RoomInstallTokenStore(fileDb.installTokenDao()).save("tok-1")
        RoomPersonalReminderRepository(fileDb.personalReminderDao()).save(Reminder("r-1", "Paseo", listOf(510), listOf(1), AlertOffset.AT_TIME))
        RoomReminderLogRepository(fileDb.reminderLogDao()).add(ReminderLogEntry("r-1", "Paseo", 20_000, 510, 20_000, 512))
        RoomDayNoteRepository(fileDb.dayNoteDao(), MutableClock()).save(TODAY, "nota sintética")
        val alarms = AlarmManagerReminderAlarms(context, RoomPersonalReminderRepository(fileDb.personalReminderDao()), MutableClock())
        alarms.rescheduleAll()
        val alarmManager = shadowOf(context.getSystemService(AlarmManager::class.java))
        assertEquals(1, alarmManager.scheduledAlarms.size)
        val passphraseFile = tmp.root.resolve("db_passphrase.bin")
        val passphrases = PassphraseManager(passphraseFile, IdentityKeyWrapper(), { ByteArray(it) })
        passphrases.getOrCreate()
        val settings = FakeReminderSettings().apply { setEnabled(true) }
        val scheduler = FakeReminderScheduler().apply { schedule() }
        var deleteRequested = false

        DeviceDataEraser(
            clearDatabase = { fileDb.clearAndClose() },
            passphrases = passphrases,
            reminderSettings = settings,
            reminderScheduler = scheduler,
            cancelReminderAlarms = { alarms.cancelAll() },
            deleteDatabaseFiles = { deleteRequested = true },
            deleteCachedFiles = {},
            deleteAvatar = {},
        ).eraseAll()

        assertFalse(fileDb.isOpen)
        assertEquals(0, alarmManager.scheduledAlarms.size)
        assertTrue(deleteRequested)
        assertFalse(passphraseFile.exists())
        assertFalse(settings.enabled.first())
        assertFalse(scheduler.scheduled)
        val reopened = AppDatabase.create(context, name = "erase-test.db", openHelperFactory = null)
        try {
            assertNull(RoomProfileRepository(reopened.profileDao()).get())
            assertNull(RoomConsentRepository(reopened.consentDao()).observe().first())
            assertEquals(emptyList<DailyCheckIn>(), RoomCheckInRepository(reopened.checkInDao()).observeRange(TODAY.minusYears(1), TODAY).first())
            assertNull(RoomNutritionPlanRepository(reopened.nutritionPlanDao()).getActive())
            assertNull(RoomInstallTokenStore(reopened.installTokenDao()).get())
            assertEquals(emptyList<Reminder>(), RoomPersonalReminderRepository(reopened.personalReminderDao()).getAll())
            assertEquals(emptyList<ReminderLogEntry>(), RoomReminderLogRepository(reopened.reminderLogDao()).observeRange(0, Int.MAX_VALUE).first())
            assertNull(RoomDayNoteRepository(reopened.dayNoteDao(), MutableClock()).get(TODAY))
        } finally {
            reopened.close()
            context.deleteDatabase("erase-test.db")
        }
    }

    @Test
    fun eraseAllStillStartsOverWhenTheDatabaseCannotBeUnlocked() = runTest {
        // The stored passphrase no longer unwraps (Keystore key invalidated), so the database cannot open.
        val passphraseFile = tmp.root.resolve("db_passphrase.bin")
        val wrapper = LostKeyWrapper()
        val passphrases = PassphraseManager(passphraseFile, wrapper, { ByteArray(it) })
        passphrases.getOrCreate()
        wrapper.lost = true
        val settings = FakeReminderSettings().apply { setEnabled(true) }
        val scheduler = FakeReminderScheduler().apply { schedule() }
        var deleteRequested = false

        DeviceDataEraser(
            clearDatabase = { AppDatabase.create(ApplicationProvider.getApplicationContext(), "locked.db", SupportOpenHelperFactory(passphrases.getOrCreate())).clearAndClose() },
            passphrases = passphrases,
            reminderSettings = settings,
            reminderScheduler = scheduler,
            cancelReminderAlarms = {},
            deleteDatabaseFiles = { deleteRequested = true },
            deleteCachedFiles = {},
            deleteAvatar = {},
        ).eraseAll()

        assertTrue(deleteRequested)
        assertFalse(passphraseFile.exists())
        assertEquals(1, wrapper.deletions)
        assertFalse(settings.enabled.first())
        assertFalse(scheduler.scheduled)
        // A fresh passphrase can be created afterwards: the app starts over at the consent gate.
        wrapper.lost = false
        assertEquals(PassphraseManager.PASSPHRASE_BYTES, passphrases.getOrCreate().size)
    }
}

private class LostKeyWrapper : KeyWrapper {
    var lost = false
    var deletions = 0

    override fun wrap(plain: ByteArray) = plain.copyOf()

    override fun unwrap(wrapped: ByteArray): ByteArray = if (lost) throw AEADBadTagException("key invalidated") else wrapped.copyOf()

    override fun deleteKey() {
        deletions++
    }
}

private class IdentityKeyWrapper : KeyWrapper {
    override fun wrap(plain: ByteArray) = plain.copyOf()

    override fun unwrap(wrapped: ByteArray) = wrapped.copyOf()

    override fun deleteKey() = Unit
}
