package com.ayudaendo.app.data

import android.database.sqlite.SQLiteException
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.data.avatar.FileAvatarStore
import com.ayudaendo.app.data.crypto.KeyWrapper
import com.ayudaendo.app.data.crypto.PassphraseManager
import com.ayudaendo.app.fakes.FakeReminderScheduler
import com.ayudaendo.app.fakes.FakeReminderSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.IOException
import kotlin.test.assertFailsWith

/** Erasing is fail-safe: a database that cannot be opened or cleared never stops the deletions. */
@RunWith(AndroidJUnit4::class)
class DeviceDataEraserTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val wrapper = CountingKeyWrapper()
    private val passphraseFile by lazy { tmp.root.resolve("db_passphrase.bin") }
    private val passphrases by lazy { PassphraseManager(passphraseFile, wrapper, { ByteArray(it) }).also { it.getOrCreate() } }
    private val settings = FakeReminderSettings()
    private val scheduler = FakeReminderScheduler()
    private var databaseDeletions = 0
    private var cacheDeletions = 0
    private var avatarDeletions = 0
    private val steps = mutableListOf<String>()

    private suspend fun eraser(
        clearDatabase: () -> Unit,
        deleteDatabaseFiles: () -> Unit = { databaseDeletions++ },
        cancelReminderAlarms: suspend () -> Unit = { steps += "alarms" },
        deleteAvatar: () -> Unit = { avatarDeletions++ },
    ): DeviceDataEraser {
        settings.setEnabled(true)
        scheduler.schedule()
        return DeviceDataEraser(
            clearDatabase = {
                steps += "database"
                clearDatabase()
            },
            passphrases = passphrases,
            reminderSettings = settings,
            reminderScheduler = scheduler,
            cancelReminderAlarms = cancelReminderAlarms,
            deleteDatabaseFiles = deleteDatabaseFiles,
            deleteCachedFiles = { cacheDeletions++ },
            deleteAvatar = deleteAvatar,
        )
    }

    private suspend fun assertEverythingElseWasRemoved() {
        assertEquals(1, databaseDeletions)
        assertEquals(1, cacheDeletions)
        assertEquals(1, avatarDeletions)
        assertFalse(passphraseFile.exists())
        assertEquals(1, wrapper.deletions)
        assertFalse(settings.enabled.first())
        assertFalse(scheduler.scheduled)
    }

    /** S6: every personal reminder alarm is cancelled while its reminders can still be read, before the rows go. */
    @Test
    fun personalReminderAlarmsAreCancelledBeforeTheDatabaseIsCleared() = runTest {
        eraser(clearDatabase = {}).eraseAll()

        assertEquals(listOf("alarms", "database"), steps)
        assertEverythingElseWasRemoved()
    }

    /** A stray alarm finds no reminder when it fires and cancels itself, so a failure here is not reported. */
    @Test
    fun aFailureToCancelTheReminderAlarmsDoesNotStopOrFailTheErase() = runTest {
        eraser(clearDatabase = {}, cancelReminderAlarms = { throw IllegalStateException("database locked") }).eraseAll()

        assertEquals(listOf("database"), steps)
        assertEverythingElseWasRemoved()
    }

    @Test
    fun aCorruptDatabaseDoesNotStopTheDeletions() = runTest {
        eraser(clearDatabase = { throw SQLiteException("file is not a database") }).eraseAll()

        assertEverythingElseWasRemoved()
    }

    @Test
    fun anUnexpectedFailureWhileClearingDoesNotStopTheDeletions() = runTest {
        eraser(clearDatabase = { throw IllegalStateException("connection pool closed") }).eraseAll()

        assertEverythingElseWasRemoved()
    }

    @Test
    fun aFailedDeletionIsReportedAfterEveryOtherStepRan() = runTest {
        val eraser = eraser(clearDatabase = {}, deleteDatabaseFiles = {
            databaseDeletions++
            throw IOException("database file survived")
        })

        assertFailsWith<IOException> { eraser.eraseAll() }

        assertEverythingElseWasRemoved()
    }

    /** S8: the avatar photo goes with "Borrar mis datos". */
    @Test
    fun theAvatarPhotoFileIsDeleted() = runTest {
        val dir = FileAvatarStore.dirIn(tmp.root)
        dir.mkdirs()
        val photo = dir.resolve(FileAvatarStore.FILE_NAME).apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val eraser = eraser(clearDatabase = {}, deleteAvatar = { FileAvatarStore.deleteFiles(dir) })

        eraser.eraseAll()

        assertFalse(photo.exists())
        assertFalse(dir.exists())
    }

    @Test
    fun aFailedAvatarDeletionIsReportedAfterEveryOtherStepRan() = runTest {
        val eraser = eraser(clearDatabase = {}, deleteAvatar = {
            avatarDeletions++
            throw IOException("photo survived")
        })

        assertFailsWith<IOException> { eraser.eraseAll() }

        assertEverythingElseWasRemoved()
    }

    @Test
    fun cancellationIsNotSwallowed() = runTest {
        val eraser = eraser(clearDatabase = { throw CancellationException("left the screen") })

        assertFailsWith<CancellationException> { eraser.eraseAll() }
        assertTrue(passphraseFile.exists())
    }
}

private class CountingKeyWrapper : KeyWrapper {
    var deletions = 0

    override fun wrap(plain: ByteArray) = plain.copyOf()

    override fun unwrap(wrapped: ByteArray) = wrapped.copyOf()

    override fun deleteKey() {
        deletions++
    }
}
