package com.ayudaendo.shared.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CodePointOrderTest {
    @Test
    fun uppercaseSortsBeforeLowercaseAndAccentsAfterAscii() {
        assertEquals(
            listOf("Infusión", "Zanahoria", "arroz", "Ácido"),
            listOf("arroz", "Ácido", "Zanahoria", "Infusión").sortedWith(CodePointOrder),
        )
    }

    @Test
    fun prefixSortsFirst() {
        assertEquals(listOf("Bat", "Batido"), listOf("Batido", "Bat").sortedWith(CodePointOrder))
    }

    @Test
    fun supplementaryCharactersSortAfterHighBmpCharacters() {
        // UTF-16 order would put the surrogate pair (U+1F600) before U+FF21; code point order does not.
        val emoji = "😀"
        val fullwidthA = "Ａ"
        assertTrue(CodePointOrder.compare(fullwidthA, emoji) < 0)
        assertTrue(CodePointOrder.compare(emoji, fullwidthA) > 0)
        assertEquals(0, CodePointOrder.compare(emoji, emoji))
    }
}
