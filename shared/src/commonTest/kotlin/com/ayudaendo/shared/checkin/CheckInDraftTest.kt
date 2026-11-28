package com.ayudaendo.shared.checkin

import com.ayudaendo.shared.checkIn
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.PainOnset
import com.ayudaendo.shared.model.Symptom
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
    fun theOnsetQuestionIsAskedFromSevenPain() {
        assertFalse(CheckInDraft().asksOnset)
        assertFalse(complete.copy(painScore = 6).asksOnset)
        assertTrue(complete.copy(painScore = CheckInDraft.ONSET_QUESTION_MIN_PAIN).asksOnset)
        assertTrue(complete.copy(painScore = 10).asksOnset)
    }

    @Test
    fun theOnsetIsDroppedWhenTheQuestionWasNotAsked() {
        assertNull(complete.copy(painScore = 6, painOnset = PainOnset.SUDDEN).toCheckIn().painOnset)
        assertEquals(PainOnset.SUDDEN, complete.copy(painScore = 7, painOnset = PainOnset.SUDDEN).toCheckIn().painOnset)
    }

    @Test
    fun toCheckInCarriesEveryAnswer() {
        val draft = complete.copy(painScore = 8, painOnset = PainOnset.GRADUAL, symptoms = setOf(Symptom.FEVER))
        assertEquals(
            checkIn(pain = 8, onset = PainOnset.GRADUAL, energy = 4, bloating = 1, bleeding = BleedingLevel.LIGHT, symptoms = setOf(Symptom.FEVER)),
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
        val stored = checkIn(pain = 9, onset = PainOnset.SUDDEN, energy = 2, bloating = 3, bleeding = BleedingLevel.HEAVY, symptoms = setOf(Symptom.SYNCOPE))
        val draft = CheckInDraft.from(stored, "nota")
        assertEquals(CheckInDraft(9, PainOnset.SUDDEN, 2, 3, BleedingLevel.HEAVY, setOf(Symptom.SYNCOPE), "nota"), draft)
        assertEquals("", CheckInDraft.from(stored, null).note)
        assertEquals(stored, draft.toCheckIn())
    }
}
