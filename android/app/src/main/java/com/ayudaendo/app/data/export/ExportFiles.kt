package com.ayudaendo.app.data.export

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * The only place an export ever touches disk (R4): `cacheDir/exports/`, shared through the app's own [FileProvider]
 * (`res/xml/file_paths.xml` covers this folder only). Its files are temporary: the folder is emptied before each new
 * export, when the app starts and on erase.
 */
object ExportFiles {
    private const val EXPORTS = "exports"

    /** Folders the removed report scanner and gynecologist PDF used (ADR-0008); emptied with the exports. */
    private val LEGACY = listOf("scans", "reports")

    fun authority(context: Context): String = "${context.packageName}.fileprovider"

    fun dir(context: Context): File = File(context.cacheDir, EXPORTS)

    fun shareUri(context: Context, file: File): Uri = FileProvider.getUriForFile(context, authority(context), file)

    /** Deletes every exported file, and any file the removed scanner left. Throws when a file survives, so the eraser can report it. */
    fun deleteAll(context: Context) {
        (listOf(dir(context)) + LEGACY.map { File(context.cacheDir, it) }).forEach { dir ->
            check(!dir.exists() || dir.deleteRecursively()) { "a cached file survived" }
        }
    }
}
