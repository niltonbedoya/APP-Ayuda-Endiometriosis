package com.ayudaendo.app.data

import com.ayudaendo.app.data.crypto.PassphraseManager
import com.ayudaendo.app.data.db.AppDatabase
import com.ayudaendo.app.domain.port.LocalDataEraser
import com.ayudaendo.app.domain.port.ReminderScheduler
import com.ayudaendo.app.domain.port.ReminderSettings
import com.ayudaendo.app.domain.port.StorageLockedException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "Borrar todos mis datos" and "Empezar de nuevo": rows are cleared first (so nothing survives even
 * if file deletion fails), then the database is closed and its files deleted, then the passphrase and
 * its Keystore key are destroyed, then preferences and scheduled reminders are removed.
 *
 * [database] is opened on demand. When the storage is locked it cannot be opened at all: its rows
 * are unreadable ciphertext, so the files are deleted without clearing them first.
 */
class DeviceDataEraser(
    private val database: () -> AppDatabase,
    private val passphrases: PassphraseManager,
    private val reminderSettings: ReminderSettings,
    private val reminderScheduler: ReminderScheduler,
    private val deleteDatabaseFiles: () -> Unit,
) : LocalDataEraser {
    override suspend fun eraseAll() {
        reminderScheduler.cancel()
        withContext(Dispatchers.IO) {
            openOrNull()?.let { db ->
                db.clearAllTables()
                db.close()
            }
            deleteDatabaseFiles()
            passphrases.wipe()
        }
        reminderSettings.clear()
    }

    private fun openOrNull(): AppDatabase? = try {
        database()
    } catch (_: StorageLockedException) {
        null
    }
}
