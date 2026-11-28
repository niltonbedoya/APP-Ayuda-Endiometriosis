package com.ayudaendo.app.data

import com.ayudaendo.app.data.crypto.KeyWrapper
import com.ayudaendo.app.data.crypto.PassphraseManager
import com.ayudaendo.app.data.crypto.PassphraseUnavailableException
import com.ayudaendo.app.domain.port.StorageLockedException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import javax.crypto.AEADBadTagException
import kotlin.test.assertFailsWith

/** XORs with a per-key byte; `deleteKey` rotates it, so old blobs no longer unwrap. */
private class FakeKeyWrapper : KeyWrapper {
    var keyByte: Byte = 0x5A
    var deletions = 0
    private var generation = 0

    override fun wrap(plain: ByteArray): ByteArray = byteArrayOf(generation.toByte()) + plain.map { (it.toInt() xor keyByte.toInt()).toByte() }

    override fun unwrap(wrapped: ByteArray): ByteArray {
        // What GCM reports when the blob was sealed with another key: a permanent failure.
        if (wrapped.first().toInt() != generation) throw AEADBadTagException("key mismatch")
        return wrapped.drop(1).map { (it.toInt() xor keyByte.toInt()).toByte() }.toByteArray()
    }

    override fun deleteKey() {
        deletions++
        generation++
    }
}

class PassphraseManagerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val wrapper = FakeKeyWrapper()
    private var counter = 0
    private val random: (Int) -> ByteArray = { size -> ByteArray(size) { (it + counter).toByte() }.also { counter += 100 } }

    private fun manager() = PassphraseManager(tmp.root.resolve("db_passphrase.bin"), wrapper, random)

    @Test
    fun createsA32BytePassphraseOnceAndStoresItWrapped() {
        val file = tmp.root.resolve("db_passphrase.bin")

        val first = manager().getOrCreate()

        assertEquals(PassphraseManager.PASSPHRASE_BYTES, first.size)
        assertTrue(file.exists())
        assertFalse("passphrase must not be stored in plain form", file.readBytes().contentEquals(first))
        assertArrayEquals(first, manager().getOrCreate())
    }

    @Test
    fun wipeDeletesTheFileAndTheKeySoTheNextPassphraseIsNew() {
        val manager = manager()
        val first = manager.getOrCreate()

        manager.wipe()

        assertFalse(tmp.root.resolve("db_passphrase.bin").exists())
        assertEquals(1, wrapper.deletions)
        assertNotEquals(first.toList(), manager.getOrCreate().toList())
    }

    @Test
    fun wipeFailsWhenTheWrappedPassphraseSurvivesButStillDeletesTheKey() {
        val file = tmp.root.resolve("db_passphrase.bin")
        // A non-empty directory at the passphrase path cannot be deleted: File.delete() returns false.
        file.mkdirs()
        file.resolve("blocker").writeText("x")

        assertFailsWith<IOException> { manager().wipe() }

        assertTrue(file.exists())
        assertEquals("the key is destroyed anyway, so the surviving blob is unreadable", 1, wrapper.deletions)
    }

    @Test
    fun wipeWithoutAStoredPassphraseSucceeds() {
        manager().wipe()

        assertEquals(1, wrapper.deletions)
    }

    @Test
    fun unreadableStoredPassphraseFailsLoudlyInsteadOfCreatingANewOne() {
        manager().getOrCreate()
        wrapper.deleteKey()

        // Typed as the domain's locked-storage error, which the app gate turns into the recovery screen.
        val failure: StorageLockedException = assertFailsWith<PassphraseUnavailableException> { manager().getOrCreate() }
        assertTrue(failure.cause != null)
        assertTrue(tmp.root.resolve("db_passphrase.bin").exists())
    }
}
