package com.ayudaendo.app.data

import com.ayudaendo.app.data.crypto.PassphraseManager
import com.ayudaendo.app.domain.port.LocalDataEraser
import com.ayudaendo.app.domain.port.ReminderScheduler
import com.ayudaendo.app.domain.port.ReminderSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "Borrar todos mis datos" and "Empezar de nuevo". Fail-safe: every step runs even if an earlier
 * one failed.
 *
 * 1. The daily reminder and every personal reminder alarm are cancelled. The personal ones are read from the
 *    database, so this runs first; it is best effort and never reported, because an alarm left behind finds no
 *    reminder when it fires and cancels itself.
 * 2. [clearDatabase] opens the database, deletes every row and closes it, so no row survives even
 *    if deleting the file fails. This is best effort: a database that cannot be opened or cleared
 *    (locked, corrupt) holds only unreadable ciphertext once its key is gone, so it never stops
 *    the deletions.
 * 3. The database files, the wrapped passphrase and its Keystore key, any cached report photo or PDF, the avatar
 *    photo and the preferences are deleted.
 *
 * Only a failed removal is reported (the first one is thrown after every step ran, the others are
 * attached as suppressed). Cancellation always propagates.
 */
class DeviceDataEraser(
    private val clearDatabase: () -> Unit,
    private val passphrases: PassphraseManager,
    private val reminderSettings: ReminderSettings,
    private val reminderScheduler: ReminderScheduler,
    private val cancelReminderAlarms: suspend () -> Unit,
    private val deleteDatabaseFiles: () -> Unit,
    private val deleteCachedFiles: () -> Unit,
    private val deleteAvatar: () -> Unit,
) : LocalDataEraser {
    override suspend fun eraseAll() {
        val failures = mutableListOf<Exception>()
        attempt(failures) { reminderScheduler.cancel() }
        attempt(mutableListOf()) { cancelReminderAlarms() }
        withContext(Dispatchers.IO) {
            attempt(mutableListOf()) { clearDatabase() }
            attempt(failures) { deleteDatabaseFiles() }
            attempt(failures) { passphrases.wipe() }
            attempt(failures) { deleteCachedFiles() }
            attempt(failures) { deleteAvatar() }
        }
        attempt(failures) { reminderSettings.clear() }
        failures.firstOrNull()?.let { first ->
            failures.drop(1).forEach(first::addSuppressed)
            throw first
        }
    }

    // Messages are never logged: they could name files or carry stored content (PRIV-1).
    private suspend fun attempt(failures: MutableList<Exception>, step: suspend () -> Unit) {
        try {
            step()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failures += e
        }
    }
}
