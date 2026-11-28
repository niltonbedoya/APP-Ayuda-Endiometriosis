package com.ayudaendo.app.data.crypto

import com.ayudaendo.app.domain.port.StorageLockedException
import java.io.File

/** Encrypts small secrets with a key that never leaves secure hardware (Android Keystore in production). */
interface KeyWrapper {
    fun wrap(plain: ByteArray): ByteArray

    fun unwrap(wrapped: ByteArray): ByteArray

    /** Deletes the wrapping key; anything wrapped with it becomes unreadable. */
    fun deleteKey()
}

/** The stored passphrase exists but cannot be decrypted (for example, the Keystore key was lost). */
class PassphraseUnavailableException(cause: Throwable) : StorageLockedException(cause)

/**
 * Owns the database passphrase: [PASSPHRASE_BYTES] random bytes generated once, stored only in
 * wrapped form in [file] (inside `noBackupFilesDir`, so it is never part of a backup).
 *
 * An existing but unreadable file is never replaced silently: that would orphan the encrypted
 * database. The app gate reports it as locked storage and the user can start over from there.
 */
class PassphraseManager(
    private val file: File,
    private val keyWrapper: KeyWrapper,
    private val randomBytes: (Int) -> ByteArray,
) {
    /** Returns the passphrase, creating and storing it on first use. */
    @Synchronized
    fun getOrCreate(): ByteArray {
        if (file.exists()) {
            return try {
                keyWrapper.unwrap(file.readBytes())
            } catch (e: Exception) {
                throw PassphraseUnavailableException(e)
            }
        }
        val passphrase = randomBytes(PASSPHRASE_BYTES)
        check(passphrase.size == PASSPHRASE_BYTES) { "random source returned ${passphrase.size} bytes" }
        writeAtomically(keyWrapper.wrap(passphrase))
        return passphrase
    }

    /** Removes the stored passphrase and its wrapping key. */
    @Synchronized
    fun wipe() {
        file.delete()
        keyWrapper.deleteKey()
    }

    private fun writeAtomically(bytes: ByteArray) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeBytes(bytes)
        check(tmp.renameTo(file)) { "could not store the database passphrase" }
    }

    companion object {
        const val PASSPHRASE_BYTES: Int = 32
    }
}
