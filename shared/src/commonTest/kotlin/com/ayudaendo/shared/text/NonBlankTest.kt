package com.ayudaendo.shared.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Edge blankness rules: `/\S/` (NonBlankStringSchema) and "empty after sanitizeUserText" (user-text.ts). */
class NonBlankTest {
    /** Every ECMAScript `\s` code point, written as escapes so no invisible character sits in the source. */
    private val ecmaWhitespace = listOf(
        "\u0009", "\u000A", "\u000B", "\u000C", "\u000D", "\u0020", "\u00A0", "\u1680",
        "\u2000", "\u2001", "\u2002", "\u2003", "\u2004", "\u2005", "\u2006", "\u2007", "\u2008", "\u2009", "\u200A",
        "\u2028", "\u2029", "\u202F", "\u205F", "\u3000", "\uFEFF",
    )

    @Test
    fun ecmaWhitespaceAloneIsBlankForTheEdge() {
        ecmaWhitespace.forEach { assertFalse(it.isNonBlankForEdge(), "U+${it[0].code.toString(16)} counted as text") }
        assertFalse(ecmaWhitespace.joinToString("").isNonBlankForEdge())
        assertTrue("a".isNonBlankForEdge())
    }

    @Test
    fun charactersOutsideEcmaWhitespaceAreTextForTheEdge() {
        // Kotlin's isBlank treats U+001C..U+001F as whitespace and U+0085 is Unicode White_Space; JS `\s` has neither.
        listOf("\u001C", "\u001F", "\u0085", "\u200B").forEach { assertTrue(it.isNonBlankForEdge(), "U+${it[0].code.toString(16)}") }
    }

    @Test
    fun invisibleOnlyMessagesAreBlankAfterSanitizing() {
        val blank = mapOf(
            "zero-width only" to "\u200B\u200C\u200D\u2060",
            "whitespace" to ecmaWhitespace.joinToString(""),
            "controls" to "\u0000\u0007\u001B\u007F\u0085\u009F",
            "separators" to "\u2028\u2029",
            "bidi controls" to "\u202A\u202E\u2066\u2069\u200E",
            "soft hyphen and BOM" to "\u00AD\uFEFF",
            "variation selectors" to "\uFE00\uFE0F\uDB40\uDD00\uDB40\uDDEF",
            "tags" to "\uDB40\uDC01\uDB40\uDC20\uDB40\uDC7F",
            "Kaithi number signs" to "\uD804\uDCBD\uD804\uDCCD",
            "Egyptian hieroglyph format controls" to "\uD80D\uDC30\uD80D\uDC3F",
            "shorthand format controls" to "\uD82F\uDCA0\uD82F\uDCA3",
            "musical symbol format controls" to "\uD834\uDD73\uD834\uDD7A",
        )
        blank.forEach { (name, text) -> assertTrue(text.isBlankAfterEdgeSanitizing(), name) }
        assertTrue("".isBlankAfterEdgeSanitizing())
    }

    @Test
    fun visibleOrUnassignedCodePointsSurviveSanitizing() {
        val text = mapOf(
            "letter after zero-width" to "\u200Bsin pescado",
            "emoji" to "\uD83D\uDE00",
            "unassigned U+E0000 next to the tags" to "\uDB40\uDC00",
            "unassigned U+E0002" to "\uDB40\uDC02",
            "U+E01F0 after the variation selectors" to "\uDB40\uDDF0",
            "lone high surrogate" to "\uD83D",
            "lone low surrogate" to "\uDE00",
            "combining mark" to "\u0301",
        )
        text.forEach { (name, value) -> assertFalse(value.isBlankAfterEdgeSanitizing(), name) }
    }

    @Test
    fun formatRangesAreSortedAndDisjoint() {
        EDGE_INVISIBLE_RANGES.zipWithNext().forEach { (a, b) -> assertTrue(a.last < b.first, "$a overlaps or precedes $b") }
        assertEquals(EDGE_INVISIBLE_RANGES, EDGE_INVISIBLE_RANGES.sortedBy { it.first })
    }
}
