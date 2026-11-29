package com.ayudaendo.shared.text

/**
 * Ordinal comparison by Unicode code point, the order every sorted list in rules-v2 uses.
 * `String.compareTo` compares UTF-16 units, which misorders supplementary characters against
 * U+E000..U+FFFF; this remaps surrogates above the rest of the BMP so the result matches code point order.
 */
object CodePointOrder : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        val shared = minOf(a.length, b.length)
        for (i in 0 until shared) {
            if (a[i] != b[i]) return codePointRank(a[i]) - codePointRank(b[i])
        }
        return a.length - b.length
    }

    private fun codePointRank(c: Char): Int {
        val unit = c.code
        return when {
            unit < 0xD800 -> unit
            unit < 0xE000 -> unit + 0x2000 // surrogates move above U+FFFF
            else -> unit - 0x800 // U+E000..U+FFFF move down into the gap
        }
    }
}

/** Duplicates removed, then sorted by [CodePointOrder] of [key]. */
internal fun <T> Iterable<T>.sortedUniqueBy(key: (T) -> String): List<T> =
    distinct().sortedWith(compareBy(CodePointOrder, key))
