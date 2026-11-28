package com.ayudaendo.app.data.scan

import android.content.Context
import androidx.core.net.toUri
import com.ayudaendo.app.domain.port.ScanImage
import com.ayudaendo.app.domain.port.TextRecognizer
import com.ayudaendo.shared.scan.RecognizedLine
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * ML Kit text recognition with the bundled Latin model (ADR-0008): it runs on the device, offline, with no model
 * download. Each `Text.Line` becomes one [RecognizedLine] with its confidence; the shared `ScanRules` decide legibility.
 * Neither the image nor the text is logged or sent anywhere (PRIV-1, PRIV-2).
 */
class MlKitTextRecognizer(private val context: Context) : TextRecognizer {
    override suspend fun recognize(image: ScanImage): List<RecognizedLine> {
        // Decoding the photo reads the file: off the main thread. fromFilePath applies the EXIF rotation.
        val input = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, image.uri.toUri()) }
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            val text = recognizer.process(input).await()
            text.textBlocks.flatMap { block -> block.lines }.map { line -> RecognizedLine(line.text, line.confidence.toDouble()) }
        } finally {
            recognizer.close()
        }
    }

    override fun discard(image: ScanImage) {
        if (!image.temporary) return
        try {
            // The capture lives in the app's own FileProvider folder, so deleting the URI deletes the file.
            context.contentResolver.delete(image.uri.toUri(), null, null)
        } catch (_: Exception) {
            // Best effort: whatever is left in the cache folder is removed when all data is erased.
        }
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { continuation.resume(it) }
    addOnFailureListener { continuation.resumeWithException(it) }
    addOnCanceledListener { continuation.cancel() }
}
