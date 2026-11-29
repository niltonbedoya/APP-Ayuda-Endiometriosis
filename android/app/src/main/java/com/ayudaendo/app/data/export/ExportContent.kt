package com.ayudaendo.app.data.export

import android.content.res.Resources
import com.ayudaendo.app.R
import com.ayudaendo.app.domain.export.RecordsDocument
import com.ayudaendo.app.ui.components.Labels
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** One piece of the export PDF. The writer draws every block as words: a traffic light is its label, never a colour. */
sealed interface ExportBlock {
    data class Title(val text: String) : ExportBlock

    data class Paragraph(val text: String) : ExportBlock

    /**
     * A plain table: [header] labels, then one row of cells per entry, in the same column order. [weights] are the
     * column widths as parts of the content width; without them the records-export widths apply.
     */
    data class Table(val header: List<String>, val rows: List<List<String>>, val weights: List<Float>? = null) : ExportBlock
}

/**
 * The "Mis registros" PDF (R4), from string resources only, with dates in the resource locale (es-ES): the title,
 * the range with the wellness sentence, and one row per stored day. It lists the records as they were saved and
 * never interprets them: no summary, average or trend.
 */
object ExportContent {
    /** The column labels, in the order of the shared CSV columns. */
    private val COLUMNS = listOf(
        R.string.export_column_date,
        R.string.export_column_discomfort,
        R.string.export_column_energy,
        R.string.export_column_bloating,
        R.string.export_column_flow,
        R.string.export_column_light,
        R.string.export_column_note,
    )

    fun build(resources: Resources, document: RecordsDocument): List<ExportBlock> {
        val locale = Locale.forLanguageTag(resources.getString(R.string.content_locale))
        val longDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)
        val shortDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        val range = resources.getString(R.string.export_pdf_range, document.from.format(longDate), document.to.format(longDate))
        return listOf(
            ExportBlock.Title(resources.getString(R.string.export_pdf_title)),
            ExportBlock.Paragraph("$range ${resources.getString(R.string.export_pdf_disclaimer)}"),
            ExportBlock.Table(
                header = COLUMNS.map(resources::getString),
                rows = document.rows.map { day ->
                    listOf(
                        LocalDate.ofEpochDay(day.epochDay.toLong()).format(shortDate),
                        day.checkIn.discomfort.toString(),
                        day.checkIn.energy.toString(),
                        day.checkIn.bloating.toString(),
                        resources.getString(Labels.flow(day.checkIn.flowLevel)),
                        resources.getString(Labels.status(day.trafficLight)),
                        day.note.orEmpty(),
                    )
                },
            ),
        )
    }

    /** "Página N", the footer of every PDF page. */
    fun pageLabel(resources: Resources): (Int) -> String = { number -> resources.getString(R.string.export_pdf_page, number) }
}
