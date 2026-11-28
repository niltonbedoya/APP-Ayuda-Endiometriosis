package com.ayudaendo.app.data.scan

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

/**
 * The only places a photo or a PDF ever touches disk (ADR-0008): two folders in the app cache, shared through the
 * app's own [FileProvider] (`res/xml/file_paths.xml`). Each file is deleted after use, and erasing all data removes
 * both folders.
 */
object CacheFiles {
    private const val SCANS = "scans"
    private const val REPORTS = "reports"

    fun authority(context: Context): String = "${context.packageName}.fileprovider"

    fun reportsDir(context: Context): File = File(context.cacheDir, REPORTS)

    /** A new, empty file for the camera to write into, as a content URI the camera app may write to. */
    fun newCaptureUri(context: Context): Uri {
        val dir = File(context.cacheDir, SCANS).apply { mkdirs() }
        val file = File(dir, "capture-${UUID.randomUUID()}.jpg")
        return FileProvider.getUriForFile(context, authority(context), file)
    }

    fun shareUri(context: Context, file: File): Uri = FileProvider.getUriForFile(context, authority(context), file)

    /** Deletes every cached photo and PDF. Throws when a file survives, so the eraser can report it. */
    fun deleteAll(context: Context) {
        listOf(File(context.cacheDir, SCANS), reportsDir(context)).forEach { dir ->
            check(!dir.exists() || dir.deleteRecursively()) { "a cached file survived" }
        }
    }
}
