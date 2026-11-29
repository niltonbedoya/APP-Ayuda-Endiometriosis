package com.ayudaendo.shared.export

import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.report.CivilDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One stored day as "Exportar mis registros" lists it: the check-in, its stored traffic light and the user's note. */
@Serializable
data class ExportDay(
    @SerialName("day") val epochDay: Int,
    @SerialName("checkin") val checkIn: CheckIn,
    @SerialName("traffic_light") val trafficLight: TrafficLight,
    @SerialName("note") val note: String?,
)

/**
 * The records export (R4, M2), the same on both apps: the user's own rows for a range, as they were stored, with no
 * summary, average or trend. The PDF and the CSV list the same [rows]; the CSV text is built here, so both apps write
 * the same bytes (golden vectors `export_columns.json`). Never throws.
 */
object ExportRules {
    const val RULES_VERSION: String = "1"

    /** The default range: the last 90 days, today included. */
    const val DEFAULT_DAYS: Int = 90

    /** The fixed CSV header. The names are neutral on purpose, so they stay the same when the fields are renamed. */
    val CSV_COLUMNS: List<String> = listOf("date", "discomfort", "energy", "bloating", "flow_level", "traffic_light", "note")

    /** A UTF-8 byte order mark, so spreadsheet apps read the accents right. */
    const val BOM: String = "\uFEFF"

    /** RFC 4180 ends every record, the last one included, with CR LF. */
    const val LINE_END: String = "\r\n"

    private const val FORMULA_GUARD = '\''
    private val FORMULA_STARTS = setOf('=', '+', '-', '@', '\t', '\r')
    private val NEEDS_QUOTES = setOf(',', '"', '\r', '\n')

    fun defaultFrom(today: Int): Int = today - DEFAULT_DAYS + 1

    /** The days with a record inside [from]..[to], ascending; the first entry per day wins. Empty when [from] is after [to]. */
    fun rows(from: Int, to: Int, days: List<ExportDay>): List<ExportDay> =
        days.distinctBy { it.epochDay }.filter { it.epochDay in from..to }.sortedBy { it.epochDay }

    /** One row's values, in [CSV_COLUMNS] order, before escaping: an ISO date, the numbers, and the enums' wire names. */
    fun cells(day: ExportDay): List<String> = listOf(
        CivilDate.isoDate(day.epochDay),
        day.checkIn.painScore.toString(),
        day.checkIn.energy.toString(),
        day.checkIn.bloating.toString(),
        day.checkIn.bleedingLevel.name,
        day.trafficLight.name,
        day.note.orEmpty(),
    )

    /**
     * One CSV field. A value a spreadsheet would run as a formula (it starts with `=`, `+`, `-`, `@`, a tab or a CR)
     * gets a leading apostrophe; then a value with a comma, a quote, a CR or an LF is quoted, its quotes doubled.
     */
    fun field(value: String): String {
        val guarded = if (value.firstOrNull() in FORMULA_STARTS) "$FORMULA_GUARD$value" else value
        if (guarded.none { it in NEEDS_QUOTES }) return guarded
        return "\"" + guarded.replace("\"", "\"\"") + "\""
    }

    /** The whole file: the BOM, the header and one record per row. */
    fun csv(rows: List<ExportDay>): String = buildString {
        append(BOM)
        append(CSV_COLUMNS.joinToString(",")).append(LINE_END)
        rows.forEach { row -> append(cells(row).joinToString(",") { field(it) }).append(LINE_END) }
    }
}
