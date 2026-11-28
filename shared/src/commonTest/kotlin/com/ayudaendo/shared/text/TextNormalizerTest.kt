package com.ayudaendo.shared.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TextNormalizerTest {
    @Test
    fun lowercasesAscii() {
        assertEquals("tengo fiebre", TextNormalizer.normalize("TENGO Fiebre"))
    }

    @Test
    fun stripsSpanishDiacriticsInBothCases() {
        assertEquals("a e i o u n u c", TextNormalizer.normalize("á é í ó ú ñ ü ç"))
        assertEquals("a e i o u n u c", TextNormalizer.normalize("Á É Í Ó Ú Ñ Ü Ç"))
    }

    @Test
    fun stripsEveryMappedLatin1Variant() {
        assertEquals(
            "aaaaaa eeee iiii ooooo uuuu",
            TextNormalizer.normalize("áàâäãå éèêë íìîï óòôöõ úùûü"),
        )
        assertEquals(
            "aaaaaa eeee iiii ooooo uuuu",
            TextNormalizer.normalize("ÁÀÂÄÃÅ ÉÈÊË ÍÌÎÏ ÓÒÔÖÕ ÚÙÛÜ"),
        )
    }

    @Test
    fun dropsCombiningMarksOfDecomposedText() {
        // "súbito" written as u + COMBINING ACUTE ACCENT must stay one token.
        assertEquals("subito", TextNormalizer.normalize("súbito"))
    }

    @Test
    fun replacesNonLetterOrDigitWithSpaceAndCollapses() {
        assertEquals("me desmaye en el bano 2 veces", TextNormalizer.normalize("  ¡Me DESMAYÉ!!  en el baño... (2 veces)  "))
    }

    @Test
    fun keepsDigits() {
        assertEquals("dolor 10 10", TextNormalizer.normalize("dolor 10/10"))
    }

    @Test
    fun unmappedNonAsciiLettersBecomeSeparators() {
        assertEquals("stra e", TextNormalizer.normalize("straße"))
    }

    @Test
    fun blankTextNormalizesToEmpty() {
        assertEquals("", TextNormalizer.normalize(" \t\n¿? "))
        assertTrue(TextNormalizer.tokens(" \t ").isEmpty())
    }

    @Test
    fun tokensSplitTheNormalizedText() {
        assertEquals(listOf("tripa", "dura"), TextNormalizer.tokens("  Tripa,  DURA. "))
    }
}
