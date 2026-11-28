package com.ayudaendo.shared.text

/**
 * True when the string has a character outside ECMAScript `\s`, which is what the edge's `NonBlankStringSchema`
 * (`/\S/`) checks. Kotlin's `isBlank` differs: it ignores U+FEFF and treats U+001C..U+001F as whitespace.
 */
fun String.isNonBlankForEdge(): Boolean = any { !it.isEcmaWhitespace() }

/**
 * True when nothing would be left after the edge's `sanitizeUserText` (`edge/src/core/contracts/user-text.ts`):
 * every code point is whitespace, a control, format (Cf) or line/paragraph separator character, or a variation
 * selector. The edge also applies NFKC first; no character outside these classes normalizes to nothing.
 */
fun String.isBlankAfterEdgeSanitizing(): Boolean {
    var i = 0
    while (i < length) {
        val high = this[i]
        if (high.isHighSurrogate() && i + 1 < length && this[i + 1].isLowSurrogate()) {
            val codePoint = 0x10000 + ((high.code - 0xD800) shl 10) + (this[i + 1].code - 0xDC00)
            if (!codePoint.isInvisibleSupplementary()) return false
            i += 2
        } else {
            if (!high.isInvisibleBmp()) return false
            i += 1
        }
    }
    return true
}

private fun Char.isEcmaWhitespace(): Boolean = when (this) {
    '\t', '\n', '\u000B', '\u000C', '\r', ' ', ' ', ' ', ' ', ' ', ' ', ' ', '　', '﻿' -> true
    in ' '..' ' -> true
    else -> false
}

private fun Char.isInvisibleBmp(): Boolean =
    isEcmaWhitespace() ||
        this in '︀'..'️' ||
        when (category) {
            CharCategory.CONTROL, CharCategory.FORMAT, CharCategory.LINE_SEPARATOR, CharCategory.PARAGRAPH_SEPARATOR -> true
            else -> false
        }

/** Supplementary-plane format characters (Cf) and variation selectors. */
private fun Int.isInvisibleSupplementary(): Boolean =
    this in 0xE0000..0xE007F || this in 0xE0100..0xE01EF || this in 0x1BCA0..0x1BCA3 || this in 0x1D173..0x1D17A ||
        this == 0x110BD || this == 0x110CD || this in 0x13430..0x1343F
