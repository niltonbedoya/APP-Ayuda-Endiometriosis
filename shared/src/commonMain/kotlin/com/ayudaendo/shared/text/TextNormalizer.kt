package com.ayudaendo.shared.text

/**
 * Text normalization shared by red-flag matching and grocery keys (rules-v1 §2.3 step 1).
 *
 * Steps, in order: drop combining diacritical marks (U+0300..U+036F), fold the accented Latin-1/Spanish
 * letters listed in [FOLDINGS] to their base letter, lowercase ASCII, turn every character outside
 * `[a-z0-9]` into a space, collapse runs of spaces and trim. Unlisted non-ASCII letters become separators.
 * The mapping is explicit (no Unicode normalization API) so every platform produces identical output.
 */
object TextNormalizer {
    private val FOLDINGS: Map<Char, Char> = buildMap {
        fun fold(base: Char, variants: String) = variants.forEach { put(it, base) }
        fold('a', "áàâäãåÁÀÂÄÃÅ")
        fold('e', "éèêëÉÈÊË")
        fold('i', "íìîïÍÌÎÏ")
        fold('o', "óòôöõÓÒÔÖÕ")
        fold('u', "úùûüÚÙÛÜ")
        fold('n', "ñÑ")
        fold('c', "çÇ")
    }

    private val COMBINING_MARKS: CharRange = '̀'..'ͯ'

    fun normalize(text: String): String {
        val out = StringBuilder(text.length)
        var pendingSpace = false
        for (raw in text) {
            if (raw in COMBINING_MARKS) continue
            val folded = FOLDINGS[raw] ?: raw
            val c = if (folded in 'A'..'Z') folded + ('a' - 'A') else folded
            if (c in 'a'..'z' || c in '0'..'9') {
                if (pendingSpace && out.isNotEmpty()) out.append(' ')
                pendingSpace = false
                out.append(c)
            } else {
                pendingSpace = true
            }
        }
        return out.toString()
    }

    /** Tokens of the normalized text; empty for blank input. */
    fun tokens(text: String): List<String> = normalize(text).let { if (it.isEmpty()) emptyList() else it.split(' ') }
}
