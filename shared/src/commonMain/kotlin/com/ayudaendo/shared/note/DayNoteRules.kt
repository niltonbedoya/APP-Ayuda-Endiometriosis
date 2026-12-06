package com.ayudaendo.shared.note

/** What saving a day note does (S4): write it, delete the day's note (it was left empty), or refuse it as too long. */
enum class DayNoteAction { SAVE, DELETE, TOO_LONG }

/** The outcome of [DayNoteRules.decide]: the [action] and the trimmed [text] to write. */
data class DayNoteDecision(val action: DayNoteAction, val text: String)

/**
 * The day note rules (S4), the same on both apps. A day holds one free-text note the user writes: it is trimmed,
 * counted in Unicode code points (an emoji counts once, Swift `unicodeScalars.count`) and limited to [MAX_LENGTH].
 * An empty note deletes the day's note. The text is user content: it is never matched against any word list, lives
 * only on the device and never leaves it. Never throws.
 */
object DayNoteRules {
    const val MAX_LENGTH: Int = 500

    /** The note as it is saved: without leading or trailing whitespace. */
    fun normalized(raw: String): String = raw.trim()

    /** The length the 500-character limit counts: Unicode code points. */
    fun length(text: String): Int {
        var count = 0
        var i = 0
        while (i < text.length) {
            val high = text[i]
            i += if (high.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) 2 else 1
            count++
        }
        return count
    }

    /** Decides what saving [raw] does: delete when empty, refuse when over the limit, otherwise save the trimmed text. */
    fun decide(raw: String): DayNoteDecision {
        val text = normalized(raw)
        val action = when {
            text.isEmpty() -> DayNoteAction.DELETE
            length(text) > MAX_LENGTH -> DayNoteAction.TOO_LONG
            else -> DayNoteAction.SAVE
        }
        return DayNoteDecision(action, text)
    }
}
