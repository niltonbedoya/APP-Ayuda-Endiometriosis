package com.ayudaendo.app.data.export

import android.content.Context
import com.ayudaendo.app.domain.export.ExportFormat
import com.ayudaendo.app.domain.export.RecordsDocument
import com.ayudaendo.app.domain.port.RecordExporter
import com.ayudaendo.shared.export.ExportRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Writes "Exportar mis registros" (R4) to one file in `cacheDir/exports/` and hands out its content URI for the
 * system share sheet: the PDF drawn by [ExportPdfWriter], or the CSV bytes of the shared [ExportRules] in UTF-8.
 * Every earlier file is deleted first. The file is not deleted right after sharing, because the receiving app may
 * read it later; [discard] deletes it when the screen opens again, when the app starts and on erase. [shareUri] turns
 * the written file into the URI the share sheet gets (the app's FileProvider in production).
 */
class CacheRecordExporter(
    private val context: Context,
    private val shareUri: (File) -> String = { ExportFiles.shareUri(context, it).toString() },
) : RecordExporter {
    override suspend fun export(document: RecordsDocument, format: ExportFormat): String = withContext(Dispatchers.IO) {
        ExportFiles.deleteAll(context)
        val dir = ExportFiles.dir(context).apply { mkdirs() }
        val file = File(dir, "$FILE_PREFIX-${document.from}-${document.to}.${format.extension}")
        try {
            file.outputStream().use { out ->
                when (format) {
                    ExportFormat.PDF -> ExportPdfWriter.write(
                        ExportContent.build(context.resources, document),
                        ExportContent.pageLabel(context.resources),
                        out,
                    )
                    ExportFormat.CSV -> out.write(ExportRules.csv(document.rows).toByteArray(Charsets.UTF_8))
                }
            }
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        shareUri(file)
    }

    override fun discard() {
        // Never logged: the message could name a file (PRIV-1).
        runCatching { ExportFiles.deleteAll(context) }
    }

    private companion object {
        const val FILE_PREFIX = "mis-registros"
    }
}
