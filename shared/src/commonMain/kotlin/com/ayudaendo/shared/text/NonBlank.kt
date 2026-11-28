package com.ayudaendo.shared.text

/**
 * True when the string has a character outside ECMAScript `\s`, which is what the edge's `NonBlankStringSchema`
 * (`/\S/`) checks. Kotlin's `isBlank` differs: it ignores U+FEFF and treats U+001C..U+001F as whitespace.
 */
fun String.isNonBlankForEdge(): Boolean = any { !isEcmaWhitespace(it.code) }

/**
 * True when nothing would be left after the edge's `sanitizeUserText` (`edge/src/core/contracts/user-text.ts`).
 * That function removes format characters (`\p{Cf}`) and variation selectors, turns controls (`\p{Cc}`) and
 * line/paragraph separators into spaces, then collapses and trims whitespace; so the result is empty exactly when
 * every code point belongs to one of those classes. The edge applies NFKC first, which never turns a character
 * outside these classes into one of them. A lone surrogate is kept by the edge, so it counts as text here.
 */
fun String.isBlankAfterEdgeSanitizing(): Boolean {
    var i = 0
    while (i < length) {
        val c = this[i]
        val codePoint = if (c.isHighSurrogate() && i + 1 < length && this[i + 1].isLowSurrogate()) {
            0x10000 + ((c.code - 0xD800) shl 10) + (this[i + 1].code - 0xDC00)
        } else {
            c.code
        }
        if (!isRemovedBySanitizing(codePoint)) return false
        i += if (codePoint > 0xFFFF) 2 else 1
    }
    return true
}

private const val LINE_SEPARATOR = 0x2028
private const val PARAGRAPH_SEPARATOR = 0x2029

/** ECMAScript `\s`: WhiteSpace (TAB, VT, FF, SP, U+FEFF and every Zs) plus LineTerminator (LF, CR, U+2028, U+2029). */
private fun isEcmaWhitespace(codePoint: Int): Boolean = when (codePoint) {
    0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x20, 0xA0, 0x1680, LINE_SEPARATOR, PARAGRAPH_SEPARATOR, 0x202F, 0x205F, 0x3000, 0xFEFF -> true
    in 0x2000..0x200A -> true
    else -> false
}

/** `\p{Cc}`: C0 controls, DEL and C1 controls. */
private fun isControl(codePoint: Int): Boolean = codePoint in 0x00..0x1F || codePoint in 0x7F..0x9F

private fun isRemovedBySanitizing(codePoint: Int): Boolean =
    isEcmaWhitespace(codePoint) || isControl(codePoint) || EDGE_INVISIBLE_RANGES.any { codePoint in it }

/**
 * Every code point the edge deletes outright: general category Cf in Unicode 17 (what Node 24 and V8 ship), plus the
 * two variation-selector blocks the edge strips explicitly. Kotlin common has no code-point category API and the JVM
 * and Native tables follow different Unicode versions, so the table is fixed here; `NonBlankUnicodeTest` cross-checks
 * it against the JDK's Cf data. Unassigned code points (Cn) are kept by the edge, which is why U+E0000 and
 * U+E0002..U+E001F are not listed.
 */
internal val EDGE_INVISIBLE_RANGES: List<IntRange> = listOf(
    0x00AD..0x00AD, // Latin-1 Supplement: SOFT HYPHEN
    0x0600..0x0605, // Arabic: number signs (ARABIC NUMBER SIGN .. ARABIC NUMBER MARK ABOVE)
    0x061C..0x061C, // Arabic: ARABIC LETTER MARK (bidi)
    0x06DD..0x06DD, // Arabic: ARABIC END OF AYAH
    0x070F..0x070F, // Syriac: SYRIAC ABBREVIATION MARK
    0x0890..0x0891, // Arabic Extended-B: ARABIC POUND / PIASTRE MARK ABOVE
    0x08E2..0x08E2, // Arabic Extended-A: ARABIC DISPUTED END OF AYAH
    0x180E..0x180E, // Mongolian: MONGOLIAN VOWEL SEPARATOR
    0x200B..0x200F, // General Punctuation: ZERO WIDTH SPACE, ZWNJ, ZWJ, LRM, RLM
    0x202A..0x202E, // General Punctuation: bidi embeddings and overrides (LRE .. RLO)
    0x2060..0x2064, // General Punctuation: WORD JOINER and invisible math operators
    0x2066..0x206F, // General Punctuation: bidi isolates (LRI .. PDI) and deprecated format controls
    0xFE00..0xFE0F, // Variation Selectors: VS1..VS16 (category Mn, stripped explicitly by the edge)
    0xFEFF..0xFEFF, // Arabic Presentation Forms-B: ZERO WIDTH NO-BREAK SPACE (BOM)
    0xFFF9..0xFFFB, // Specials: interlinear annotation anchor, separator, terminator
    0x110BD..0x110BD, // Kaithi: KAITHI NUMBER SIGN
    0x110CD..0x110CD, // Kaithi: KAITHI NUMBER SIGN ABOVE
    0x13430..0x1343F, // Egyptian Hieroglyph Format Controls: joiners, insertions, segment markers
    0x1BCA0..0x1BCA3, // Shorthand Format Controls: Duployan overlap and step controls
    0x1D173..0x1D17A, // Musical Symbols: beam, tie, slur and phrase begin/end controls
    0xE0001..0xE0001, // Tags: LANGUAGE TAG
    0xE0020..0xE007F, // Tags: TAG SPACE .. CANCEL TAG (emoji tag sequences)
    0xE0100..0xE01EF, // Variation Selectors Supplement: VS17..VS256 (category Mn, stripped explicitly by the edge)
)
