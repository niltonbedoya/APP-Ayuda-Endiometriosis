package com.ayudaendo.app.data.avatar

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.ayudaendo.app.domain.port.AvatarStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

/**
 * Keeps one downscaled JPEG in [dir], which must be inside the app-private files directory (`Context.filesDir`).
 * That domain is excluded from cloud backup and device transfer (`data_extraction_rules.xml`, `allowBackup=false`).
 * The photo is written to a temporary name first, so a failure never leaves a half-written avatar behind.
 */
class FileAvatarStore(private val dir: File, private val maxSidePx: Int = MAX_SIDE_PX) : AvatarStore {
    private val file get() = File(dir, FILE_NAME)
    private val state = MutableStateFlow(readFile())
    override val photo: StateFlow<ByteArray?> = state

    private fun readFile(): ByteArray? = runCatching { file.takeIf { it.isFile }?.readBytes() }.getOrNull()

    override suspend fun save(open: () -> InputStream?): Boolean = withContext(Dispatchers.IO) {
        try {
            val bytes = open()?.use { it.readBytes() } ?: return@withContext false
            val jpeg = downscale(bytes) ?: return@withContext false
            dir.mkdirs()
            val temp = File(dir, "$FILE_NAME.tmp")
            temp.writeBytes(jpeg)
            if (!temp.renameTo(file)) {
                file.delete()
                if (!temp.renameTo(file)) {
                    temp.delete()
                    return@withContext false
                }
            }
            state.value = jpeg
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    override fun remove() {
        deleteFiles(dir)
        state.value = null
    }

    /** Decodes with a power-of-two sample size first (small memory), then scales so the longest side is at most [maxSidePx]. */
    private fun downscale(bytes: ByteArray): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSidePx) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val longest = maxOf(decoded.width, decoded.height)
        val scaled = if (longest > maxSidePx) {
            val k = maxSidePx.toFloat() / longest
            Bitmap.createScaledBitmap(decoded, (decoded.width * k).toInt().coerceAtLeast(1), (decoded.height * k).toInt().coerceAtLeast(1), true)
        } else {
            decoded
        }
        return ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }.toByteArray()
    }

    companion object {
        const val DIR_NAME = "avatar"
        const val FILE_NAME = "avatar.jpg"
        const val MAX_SIDE_PX = 512
        private const val QUALITY = 88

        /** The avatar folder of the app-private files directory. */
        fun dirIn(filesDir: File): File = File(filesDir, DIR_NAME)

        /** Deletes the photo and its temporary file, and throws when something is left behind. */
        fun deleteFiles(dir: File) {
            if (dir.exists() && !dir.deleteRecursively()) error("the avatar folder could not be deleted")
        }
    }
}
