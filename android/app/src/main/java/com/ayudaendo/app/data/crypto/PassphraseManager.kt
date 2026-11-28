package com.ayudaendo.app.data.crypto

import android.security.keystore.KeyPermanentlyInvalidatedException
import com.ayudaendo.app.domain.port.StorageLockedException
import com.ayudaendo.app.domain.port.StorageTemporarilyUnavailableException
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.UnrecoverableKeyException
import javax.crypto.BadPaddingException

/** Encrypts small secrets with a key that never leaves secure hardware (Android Keystore in production). */
interface KeyWrapper {
    fun wrap(plain: ByteArray): ByteArray

    fun unwrap(wrapped: ByteArray): ByteArray

    /** Deletes the wrapping key; anything wrapped with it becomes unreadable. */
    fun deleteKey()
}

/** The stored passphrase exists but cannot be decrypted (for example, the Keystore key was lost). */
class PassphraseUnavailableException(cause: Throwable) : StorageLockedException(cause)

/** The wrapping key is gone while a wrapped passphrase still exists: it can never be unwrapped again. */
class WrappingKeyMissingException : GeneralSecurityException("wrapping key is missing")

/** The stored blob cannot be a wrapped secret (too short): retrying can never read it. */
class CorruptWrappedSecretException : GeneralSecurityException("wrapped secret is corrupt")

/**
 * Owns the database passphrase: [PASSPHRASE_BYTES] random bytes generated once, stored only in
 * wrapped form in [file] (inside `noBackupFilesDir`, so it is never part of a backup).
 *
 * An existing but unreadable file is never replaced silently: that would orphan the encrypted
 * database. A failure that can never succeed again is [PassphraseUnavailableException] (locked:
 * the user may start over); anything else is [StorageTemporarilyUnavailableException], so a passing
 * Keystore hiccup never leads to erasing data.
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
                throw if (isPermanent(e)) PassphraseUnavailableException(e) else StorageTemporarilyUnavailableException(e)
            }
        }
        val passphrase = randomBytes(PASSPHRASE_BYTES)
        check(passphrase.size == PASSPHRASE_BYTES) { "random source returned ${passphrase.size} bytes" }
        writeAtomically(keyWrapper.wrap(passphrase))
        return passphrase
    }

    /**
     * Removes the stored passphrase and its wrapping key. The key is deleted even if the file
     * survives (which makes the surviving blob unreadable), and then the failure is reported.
     */
    @Synchronized
    fun wipe() {
        val fileSurvived = file.exists() && !file.delete()
        keyWrapper.deleteKey()
        if (fileSurvived) throw IOException("the wrapped database passphrase could not be deleted")
    }

    private fun writeAtomically(bytes: ByteArray) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeBytes(bytes)
        check(tmp.renameTo(file)) { "could not store the database passphrase" }
    }

    companion object {
        const val PASSPHRASE_BYTES: Int = 32

        /**
         * Failures that retrying can never fix: the key is gone or was invalidated by the OS, the blob is
         * corrupt, or it does not authenticate under the key (GCM tag mismatch is a [BadPaddingException]).
         * Ambiguous failures stay temporary: both actions are always offered, so the cost is only
         * which one leads.
         */
        private fun isPermanent(e: Exception): Boolean =
            e is WrappingKeyMissingException ||
                e is CorruptWrappedSecretException ||
                e is KeyPermanentlyInvalidatedException ||
                e is UnrecoverableKeyException ||
                e is BadPaddingException
    }
}
