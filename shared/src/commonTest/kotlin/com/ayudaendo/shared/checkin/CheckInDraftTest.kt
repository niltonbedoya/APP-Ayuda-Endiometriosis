package com.ayudaendo.shared.checkin

import com.ayudaendo.shared.checkIn
import com.ayudaendo.shared.model.BleedingLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CheckInDraftTest {
    private val complete = CheckInDraft(painScore = 3, energy = 4, bloating = 1, bleedingLevel = BleedingLevel.LIGHT)

    @Test
    fun aDraftIsCompleteOnlyWithPainEnergyBloatingAndBleeding() {
        assertTrue(complete.isComplete)
        assertFalse(complete.copy(painScore = null).isComplete)
        assertFalse(complete.copy(energy = null).isComplete)
        assertFalse(complete.copy(bloating = null).isComplete)
        assertFalse(complete.copy(bleedingLevel = null).isComplete)
        assertFalse(CheckInDraft().isComplete)
    }

    @Test
    fun anIncompleteDraftThrowsOnToCheckInAndIsNullOnTheSafeVariant() {
        val draft = complete.copy(energy = null)
        assertFailsWith<IllegalStateException> { draft.toCheckIn() }
        assertNull(draft.toCheckInOrNull())
    }

    @Test
    fun outOfRangeValuesAreNullOnTheSafeVariant() {
        assertFailsWith<IllegalArgumentException> { complete.copy(painScore = 11).toCheckIn() }
        assertNull(complete.copy(painScore = 11).toCheckInOrNull())
        assertNull(complete.copy(energy = 0).toCheckInOrNull())
    }

    @Test
    fun toCheckInCarriesEveryAnswer() {
        val draft = complete.copy(painScore = 10, bleedingLevel = BleedingLevel.HEAVY)
        assertEquals(
            checkIn(pain = 10, energy = 4, bloating = 1, bleeding = BleedingLevel.HEAVY),
            draft.toCheckIn(),
        )
        assertEquals(draft.toCheckIn(), draft.toCheckInOrNull())
    }

    @Test
    fun theNoteIsTrimmedCappedAndNullWhenEmpty() {
        assertEquals("me duele", complete.copy(note = "  me duele \n").normalizedNote())
        assertNull(complete.copy(note = "   ").normalizedNote())
        assertNull(complete.normalizedNote())
        val long = "a".repeat(CheckInDraft.NOTE_MAX_LENGTH + 20)
        assertEquals(CheckInDraft.NOTE_MAX_LENGTH, complete.copy(note = long).normalizedNote()?.length)
        assertEquals(500, CheckInDraft.NOTE_MAX_LENGTH)
    }

    @Test
    fun aStoredCheckInReopensAsADraftWithItsNote() {
        val stored = checkIn(pain = 9, energy = 2, bloating = 3, bleeding = BleedingLevel.HEAVY)
        val draft = CheckInDraft.from(stored, "nota")
        assertEquals(CheckInDraft(9, 2, 3, BleedingLevel.HEAVY, "nota"), draft)
        assertEquals("", CheckInDraft.from(stored, null).note)
        assertEquals(stored, draft.toCheckIn())
    }
}
