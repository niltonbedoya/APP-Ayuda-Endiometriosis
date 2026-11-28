package com.ayudaendo.shared.scan

import com.ayudaendo.shared.report.CivilDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One line from the platform text recognizer (ML Kit `Text.Line`, Vision `VNRecognizedText`), confidence 0..1. */
@Serializable
data class RecognizedLine(
    @SerialName("text") val text: String,
    @SerialName("confidence") val confidence: Double,
)

/**
 * The `isLegible` contract (P9-S1, ADR-0008): an illegible scan carries no text and no date, so nothing is stored and
 * nothing is guessed. [detectedDate] is only a suggestion the user confirms.
 */
@Serializable
data class ScanResult(
    @SerialName("is_legible") val isLegible: Boolean,
    @SerialName("text") val text: String,
    @SerialName("detected_date") val detectedDate: Int?,
)

/** Decides legibility on the device, the same way on both apps. Never throws. */
object ScanRules {
    const val RULES_VERSION: String = "1"

    /** Letters and digits a scan needs: a title and a date alone are not a report. */
    const val MIN_CHARACTERS: Int = 40

    /** Minimum mean recognizer confidence, weighted by each line's letters and digits. */
    const val MIN_CONFIDENCE: Double = 0.6

    private const val FIRST_YEAR = 1900

    private val ILLEGIBLE = ScanResult(isLegible = false, text = "", detectedDate = null)

    // Day-first dates as printed in Spain (12/03/2026, 12-03-2026, 12.03.2026), and ISO dates (2026-03-12).
    private val DATE = Regex("""(?<!\d)(?:(\d{1,2})[/.\-](\d{1,2})[/.\-](\d{4})|(\d{4})-(\d{2})-(\d{2}))(?!\d)""")

    fun evaluate(lines: List<RecognizedLine>, today: Int): ScanResult {
        val kept = lines.map { it.copy(text = it.text.trim()) }.filter { it.text.isNotEmpty() }
        val weights = kept.map { line -> line.text.count(Char::isLetterOrDigit) }
        val characters = weights.sum()
        if (characters < MIN_CHARACTERS) return ILLEGIBLE
        val weighted = kept.indices.sumOf { index -> kept[index].confidence * weights[index] }
        // Compared without dividing, so a single line at exactly MIN_CONFIDENCE passes on every platform. NaN fails
        // this comparison too, so an unknown confidence is illegible.
        if (!(weighted >= MIN_CONFIDENCE * characters)) return ILLEGIBLE
        val text = kept.joinToString("\n") { it.text }
        return ScanResult(isLegible = true, text = text, detectedDate = firstDate(text, today))
    }

    /** The first date in [text] that exists, is from 1900 on and is not after [today]. */
    fun firstDate(text: String, today: Int): Int? = DATE.findAll(text).firstNotNullOfOrNull { match ->
        val g = match.groupValues
        val dayFirst = g[1].isNotEmpty()
        val year = (if (dayFirst) g[3] else g[4]).toInt()
        val month = (if (dayFirst) g[2] else g[5]).toInt()
        val day = (if (dayFirst) g[1] else g[6]).toInt()
        CivilDate.epochDay(year, month, day)?.takeIf { year >= FIRST_YEAR && it <= today }
    }
}
