package com.ayudaendo.app.data.report

import android.content.Context
import com.ayudaendo.app.data.scan.CacheFiles
import com.ayudaendo.app.domain.port.ReportExporter
import com.ayudaendo.app.domain.report.ReportDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Writes the gynecologist PDF (P9-S5) to one cache file, `cacheDir/reports/`, and hands out its content URI for the
 * system share sheet. Any older file is deleted first; [discard] deletes it when the report screen opens again and
 * on erase, never right after sharing, because the receiving app may read it later.
 */
class PdfReportExporter(private val context: Context) : ReportExporter {
    override suspend fun export(document: ReportDocument): String = withContext(Dispatchers.IO) {
        discard()
        val dir = CacheFiles.reportsDir(context).apply { mkdirs() }
        val file = File(dir, FILE_NAME)
        try {
            file.outputStream().use { out -> ReportPdfWriter.write(ReportContent.build(context.resources, document), ReportContent.pageLabel(context.resources), out) }
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        CacheFiles.shareUri(context, file).toString()
    }

    override fun discard() {
        CacheFiles.reportsDir(context).deleteRecursively()
    }

    private companion object {
        const val FILE_NAME = "resumen-ginecologia.pdf"
    }
}
