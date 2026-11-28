package com.ayudaendo.shared.text

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Cross-checks the hand-written format-character table against the JDK's Unicode data, so a typo or a missed
 * range fails here. The table follows Unicode 17 (Node 24, the edge's reference); the JDK may lag a version.
 */
class NonBlankUnicodeTest {
    @Test
    fun formatTableMatchesTheJdkFormatCategory() {
        val variationSelectors = (0xFE00..0xFE0F) + (0xE0100..0xE01EF)
        val fromTable = EDGE_INVISIBLE_RANGES.flatMap { it.toList() }.toSet() - variationSelectors.toSet()
        val fromJdk = (0..0x10FFFF).filter { Character.getType(it) == Character.FORMAT.toInt() }.toSet()
        assertEquals(emptySet(), fromJdk - fromTable, "Cf code points missing from the table")
        assertEquals(emptySet(), fromTable - fromJdk, "table entries the JDK does not classify as Cf")
    }
}
