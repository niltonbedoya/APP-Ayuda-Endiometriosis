package com.ayudaendo.app.data.report

import android.content.res.Resources
import com.ayudaendo.app.R
import com.ayudaendo.app.domain.report.ReportDocument
import com.ayudaendo.app.ui.components.Labels
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.report.PainWeek
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** One piece of the report text. The PDF draws every block as words; the screen adds the status icon to a [LightCount]. */
sealed interface ReportBlock {
    val text: String

    data class Title(override val text: String) : ReportBlock

    data class Heading(override val text: String) : ReportBlock

    data class Paragraph(override val text: String) : ReportBlock

    /** A traffic-light day count, always in words ("Día de crisis: 3 días"), never colour alone. */
    data class LightCount(val light: TrafficLight, override val text: String) : ReportBlock
}

/**
 * The gynecologist report text (P9-S5), from string resources only, with dates and numbers in the resource locale
 * (es-ES): the screen preview and the PDF show the same blocks. It describes the records and never interprets them,
 * and it lists saved reports by title and date only ([ReportDocument] carries no report text).
 */
object ReportContent {
    fun build(resources: Resources, document: ReportDocument): List<ReportBlock> {
        val locale = locale(resources)
        val longDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)
        val shortDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        val separator = resources.getString(R.string.list_separator)
        val summary = document.summary
        fun long(epochDay: Int): String = LocalDate.ofEpochDay(epochDay.toLong()).format(longDate)
        fun days(count: Int): String = resources.getQuantityString(R.plurals.days_count, count, count)
        fun text(id: Int, vararg args: Any): String = if (args.isEmpty()) resources.getString(id) else resources.getString(id, *args)

        return buildList {
            add(ReportBlock.Title(text(R.string.report_pdf_title)))
            add(ReportBlock.Paragraph(text(R.string.report_pdf_period, long(summary.from), long(summary.to))))
            add(ReportBlock.Paragraph(text(R.string.report_pdf_generated, document.generatedOn.format(longDate))))
            add(ReportBlock.Paragraph(text(R.string.report_pdf_disclaimer)))

            add(ReportBlock.Heading(text(R.string.report_section_adherence)))
            add(ReportBlock.Paragraph(text(R.string.report_adherence, summary.checkInDays, summary.totalDays, summary.adherencePercent)))

            add(ReportBlock.Heading(text(R.string.report_section_days)))
            listOf(TrafficLight.RED to summary.red, TrafficLight.YELLOW to summary.yellow, TrafficLight.GREEN to summary.green).forEach { (light, count) ->
                add(ReportBlock.LightCount(light, text(R.string.report_light_count, text(Labels.status(light)), days(count))))
            }

            add(ReportBlock.Heading(text(R.string.report_section_cycles)))
            add(
                ReportBlock.Paragraph(
                    if (summary.periodStarts.isEmpty()) {
                        text(R.string.report_period_starts_none)
                    } else {
                        text(R.string.report_period_starts, summary.periodStarts.joinToString(separator) { long(it) })
                    },
                ),
            )
            add(
                ReportBlock.Paragraph(
                    if (summary.cycleLengths.isEmpty()) {
                        text(R.string.report_cycle_lengths_none)
                    } else {
                        text(R.string.report_cycle_lengths, summary.cycleLengths.joinToString(separator) { days(it) })
                    },
                ),
            )

            add(ReportBlock.Heading(text(R.string.report_section_pain)))
            summary.painWeeks.forEach { week ->
                add(ReportBlock.Paragraph(painWeek(resources, week, LocalDate.ofEpochDay(week.start.toLong()).format(shortDate), locale)))
            }

            add(ReportBlock.Heading(text(R.string.report_section_emergency)))
            add(
                ReportBlock.Paragraph(
                    if (summary.emergencyDays.isEmpty()) text(R.string.report_emergency_none) else summary.emergencyDays.joinToString(separator) { long(it) },
                ),
            )

            add(ReportBlock.Heading(text(R.string.report_section_saved)))
            if (document.reports.isEmpty()) {
                add(ReportBlock.Paragraph(text(R.string.report_saved_none)))
            } else {
                document.reports.forEach { add(ReportBlock.Paragraph(text(R.string.report_saved_entry, it.date.format(longDate), it.title))) }
            }
        }
    }

    /** "Página N", the footer of every PDF page. */
    fun pageLabel(resources: Resources): (Int) -> String = { number -> resources.getString(R.string.report_pdf_page, number) }

    private fun locale(resources: Resources): Locale = Locale.forLanguageTag(resources.getString(R.string.content_locale))

    /** "Semana del 22 nov 2026: media 5,0 / 10, máximo 6 / 10, 2 días con registro", or "—" for a week with no check-ins. */
    private fun painWeek(resources: Resources, week: PainWeek, start: String, locale: Locale): String {
        val mean = week.meanPainTenths
        val max = week.maxPain
        if (mean == null || max == null) return resources.getString(R.string.report_pain_week_empty, start)
        return resources.getString(
            R.string.report_pain_week,
            start,
            resources.getString(R.string.report_pain_value, tenths(mean, locale)),
            resources.getString(R.string.report_pain_value, max.toString()),
            resources.getQuantityString(R.plurals.report_checkin_days, week.days, week.days),
        )
    }

    /** 50 → "5,0" in es-ES: integer arithmetic, so the shared rule's rounding is shown exactly. */
    private fun tenths(value: Int, locale: Locale): String =
        "${value / 10}${DecimalFormatSymbols.getInstance(locale).decimalSeparator}${value % 10}"
}
