package com.ayudaendo.app.data.export

import android.content.Context
import android.content.res.Resources
import com.ayudaendo.app.R
import com.ayudaendo.app.domain.port.ReminderLogExporter
import com.ayudaendo.app.domain.reminder.ReminderLogDocument
import com.ayudaendo.shared.reminder.ReminderExportRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * The "Mis recordatorios" PDF (S4), from string resources only, as on iOS: the title, the range, and one
 * row per entry in the shared [ReminderExportRules.COLUMNS] order with the shared [ReminderExportRules.cells]. There
 * is no summary, percentage or adherence figure.
 */
object ReminderExportContent {
    /** The column labels, in the order of [ReminderExportRules.COLUMNS]. */
    private val COLUMNS = mapOf(
        "date" to R.string.reminders_column_date,
        "scheduled_time" to R.string.reminders_column_scheduled,
        "name" to R.string.reminders_column_name,
        "marked_time" to R.string.reminders_column_marked,
    )

    /** Column widths as parts of the content width: date, scheduled time, name, marked time. */
    private val WEIGHTS = listOf(1.3f, 1f, 2.7f, 1.6f)

    fun build(resources: Resources, document: ReminderLogDocument): List<ExportBlock> {
        val locale = Locale.forLanguageTag(resources.getString(R.string.content_locale))
        val longDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)
        val range = resources.getString(R.string.export_pdf_range, document.from.format(longDate), document.to.format(longDate))
        return listOf(
            ExportBlock.Title(resources.getString(R.string.reminders_pdf_title)),
            ExportBlock.Paragraph(range),
            ExportBlock.Table(
                header = ReminderExportRules.COLUMNS.map { resources.getString(COLUMNS.getValue(it)) },
                rows = document.rows.map(ReminderExportRules::cells),
                weights = WEIGHTS,
            ),
        )
    }
}

/**
 * Writes "Mis recordatorios" (S4) with the records-export file rules of M2: one file in the same temporary folder as
 * "Exportar mis registros" ([ExportFiles]), every earlier file deleted first, shared only through the app's
 * FileProvider and the system share sheet. [writePdf] draws the blocks ([ExportPdfWriter] in production). [discard] deletes it when the screen opens again; the app start and erase
 * empty the folder too.
 */
class CacheReminderLogExporter(
    private val context: Context,
    private val shareUri: (File) -> String = { ExportFiles.shareUri(context, it).toString() },
    private val writePdf: (List<ExportBlock>, (Int) -> String, OutputStream) -> Unit = ExportPdfWriter::write,
) : ReminderLogExporter {
    override suspend fun export(document: ReminderLogDocument): String = withContext(Dispatchers.IO) {
        ExportFiles.deleteAll(context)
        val dir = ExportFiles.dir(context).apply { mkdirs() }
        val file = File(dir, "$FILE_PREFIX-${document.from}-${document.to}.pdf")
        try {
            file.outputStream().use { out ->
                writePdf(ReminderExportContent.build(context.resources, document), ExportContent.pageLabel(context.resources), out)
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
        const val FILE_PREFIX = "mis-recordatorios"
    }
}
