package com.ayudaendo.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.data.avatar.FileAvatarStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

/** S8: the avatar photo is downscaled, kept only in the app-private folder it is given, and removable. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FileAvatarStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val dir by lazy { FileAvatarStore.dirIn(tmp.root) }

    private fun png(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    @Test
    fun startsWithoutAPhoto() {
        assertNull(FileAvatarStore(dir).photo.value)
    }

    @Test
    fun savesAPhotoDownscaledTo512pxAndKeepsItOnDisk() = runTest {
        val store = FileAvatarStore(dir)

        assertTrue(store.save { ByteArrayInputStream(png(2000, 1000)) })

        val bytes = requireNotNull(store.photo.value)
        val decoded = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
        assertEquals(512, maxOf(decoded.width, decoded.height))
        assertTrue(dir.resolve(FileAvatarStore.FILE_NAME).isFile)
        assertEquals("only the photo is stored", listOf(FileAvatarStore.FILE_NAME), dir.list()!!.toList())
        // A fresh store (a new app start) reads the same photo back.
        assertArrayEquals(bytes, FileAvatarStore(dir).photo.value)
    }

    @Test
    fun aSmallPhotoIsNotEnlarged() = runTest {
        val store = FileAvatarStore(dir)

        assertTrue(store.save { ByteArrayInputStream(png(200, 100)) })

        val bytes = requireNotNull(store.photo.value)
        assertEquals(200, BitmapFactory.decodeByteArray(bytes, 0, bytes.size).width)
    }

    @Test
    fun removeDeletesThePhotoAndItsFolder() = runTest {
        val store = FileAvatarStore(dir)
        store.save { ByteArrayInputStream(png(100, 100)) }

        store.remove()

        assertNull(store.photo.value)
        assertFalse(dir.exists())
        assertNull(FileAvatarStore(dir).photo.value)
    }

    @Test
    fun aSourceThatIsNotAnImageKeepsThePreviousPhoto() = runTest {
        val store = FileAvatarStore(dir)
        store.save { ByteArrayInputStream(png(100, 100)) }
        val before = store.photo.value

        assertFalse(store.save { ByteArrayInputStream(byteArrayOf(1, 2, 3)) })
        assertFalse(store.save { null })

        assertNotNull(before)
        assertArrayEquals(before, store.photo.value)
    }
}
