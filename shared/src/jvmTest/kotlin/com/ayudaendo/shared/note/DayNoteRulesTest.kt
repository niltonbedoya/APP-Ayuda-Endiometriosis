package com.ayudaendo.shared.note

import kotlin.test.Test
import kotlin.test.assertEquals

/** S4: one note per date, trimmed, at most 500 characters; an empty note deletes it. */
class DayNoteRulesTest {
    @Test
    fun aNoteIsSavedTrimmed() {
        val decision = DayNoteRules.decide("  Dormí mejor hoy \n")

        assertEquals(DayNoteAction.SAVE, decision.action)
        assertEquals("Dormí mejor hoy", decision.text)
    }

    @Test
    fun anEmptyOrBlankNoteDeletesTheDaysNote() {
        listOf("", "   ", "\n\t ").forEach { raw ->
            val decision = DayNoteRules.decide(raw)
            assertEquals(DayNoteAction.DELETE, decision.action)
            assertEquals("", decision.text)
        }
    }

    @Test
    fun exactlyFiveHundredCharactersAreAllowedAndFiveHundredAndOneAreNot() {
        assertEquals(DayNoteAction.SAVE, DayNoteRules.decide("a".repeat(500)).action)
        assertEquals(DayNoteAction.TOO_LONG, DayNoteRules.decide("a".repeat(501)).action)
    }

    @Test
    fun theLimitCountsTheTrimmedTextNotTheWhitespaceAroundIt() {
        assertEquals(DayNoteAction.SAVE, DayNoteRules.decide("  " + "a".repeat(500) + "  ").action)
    }

    @Test
    fun anEmojiCountsOnceLikeOnTheOtherApp() {
        val emoji = "\uD83D\uDE00"
        assertEquals(1, DayNoteRules.length(emoji))
        assertEquals(DayNoteAction.SAVE, DayNoteRules.decide(emoji.repeat(500)).action)
        assertEquals(DayNoteAction.TOO_LONG, DayNoteRules.decide(emoji.repeat(501)).action)
    }

    @Test
    fun aTooLongNoteKeepsItsTrimmedTextSoTheScreenCanKeepEditing() {
        assertEquals("a".repeat(501), DayNoteRules.decide(" " + "a".repeat(501)).text)
    }

    @Test
    fun theLimitIsFiveHundred() {
        assertEquals(500, DayNoteRules.MAX_LENGTH)
    }
}
