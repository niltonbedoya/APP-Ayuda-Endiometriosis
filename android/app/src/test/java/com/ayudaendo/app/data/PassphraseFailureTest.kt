package com.ayudaendo.app.data

import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.UserNotAuthenticatedException
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.data.crypto.CorruptWrappedSecretException
import com.ayudaendo.app.data.crypto.KeyWrapper
import com.ayudaendo.app.data.crypto.KeystoreKeyWrapper
import com.ayudaendo.app.data.crypto.PassphraseManager
import com.ayudaendo.app.data.crypto.PassphraseUnavailableException
import com.ayudaendo.app.data.crypto.WrappingKeyMissingException
import com.ayudaendo.app.domain.port.StorageLockedException
import com.ayudaendo.app.domain.port.StorageTemporarilyUnavailableException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.IOException
import java.security.KeyStoreException
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException
import kotlin.test.assertFailsWith

/**
 * Only failures that can never succeed again are "locked" (and offer starting over as the way
 * forward); anything else is temporary, so a passing Keystore hiccup never leads to erasing data.
 */
@RunWith(AndroidJUnit4::class)
class PassphraseFailureTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun managerFailingWith(failure: Exception): PassphraseManager {
        val file = tmp.root.resolve("db_passphrase.bin")
        val wrapper = FailingKeyWrapper()
        val manager = PassphraseManager(file, wrapper, { ByteArray(it) })
        manager.getOrCreate()
        wrapper.failure = failure
        return manager
    }

    @Test
    fun permanentKeyFailuresAreLocked() {
        listOf(
            WrappingKeyMissingException(),
            CorruptWrappedSecretException(),
            KeyPermanentlyInvalidatedException("key invalidated"),
            UnrecoverableKeyException("unrecoverable"),
            AEADBadTagException("tag mismatch"),
            BadPaddingException("bad padding"),
        ).forEach { failure ->
            val error = assertFailsWith<PassphraseUnavailableException>(failure.toString()) { managerFailingWith(failure).getOrCreate() }
            val locked: StorageLockedException = error
            assertSame(failure, locked.cause)
        }
    }

    @Test
    fun aTruncatedWrappedSecretIsCorruptNotTemporary() {
        assertFailsWith<CorruptWrappedSecretException> { KeystoreKeyWrapper().unwrap(ByteArray(5)) }
    }

    @Test
    fun otherFailuresAreTemporaryAndKeepTheStoredPassphrase() {
        listOf(
            KeyStoreException("keystore busy"),
            ProviderException("keystore daemon restarted"),
            UserNotAuthenticatedException("user not authenticated"),
            IOException("read interrupted"),
            IllegalStateException("unexpected"),
        ).forEach { failure ->
            val file = tmp.root.resolve("db_passphrase.bin")
            file.delete()
            val manager = managerFailingWith(failure)
            val stored = file.readBytes()

            val error = assertFailsWith<StorageTemporarilyUnavailableException>(failure.toString()) { manager.getOrCreate() }

            assertSame(failure, error.cause)
            assertTrue("a temporary failure must never read as locked", (error as Throwable) !is StorageLockedException)
            assertArrayEquals("the wrapped passphrase is never replaced", stored, file.readBytes())
        }
    }
}

private class FailingKeyWrapper : KeyWrapper {
    var failure: Exception? = null

    override fun wrap(plain: ByteArray) = plain.copyOf()

    override fun unwrap(wrapped: ByteArray): ByteArray = failure?.let { throw it } ?: wrapped.copyOf()

    override fun deleteKey() = Unit
}
