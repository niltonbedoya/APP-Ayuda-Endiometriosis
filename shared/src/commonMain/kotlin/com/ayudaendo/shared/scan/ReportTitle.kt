package com.ayudaendo.shared.scan

/**
 * The saved report title (P10-S2): one line of at most [MAX_LENGTH] UTF-16 units, so a pasted block of scan text
 * cannot become a huge card or PDF line. Both apps apply [input] while the user types; saving still trims the ends.
 */
object ReportTitle {
    const val RULES_VERSION: String = "1"

    const val MAX_LENGTH: Int = 120

    /** Line breaks, tabs and other control characters become spaces; the result is cut at [MAX_LENGTH]. Never throws. */
    fun input(raw: String): String {
        val oneLine = buildString(raw.length) { raw.forEach { append(if (it.isISOControl()) ' ' else it) } }
        if (oneLine.length <= MAX_LENGTH) return oneLine
        // Cut before a surrogate pair that would straddle the limit, so no half emoji is kept.
        val end = if (oneLine[MAX_LENGTH - 1].isHighSurrogate()) MAX_LENGTH - 1 else MAX_LENGTH
        return oneLine.substring(0, end)
    }
}
