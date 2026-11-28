package com.ayudaendo.shared.checkin

import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.PainOnset
import com.ayudaendo.shared.model.Symptom

/** Check-in answers as the form collects them; `null` means "not answered yet". Shared by both apps. */
data class CheckInDraft(
    val painScore: Int? = null,
    val painOnset: PainOnset? = null,
    val energy: Int? = null,
    val bloating: Int? = null,
    val bleedingLevel: BleedingLevel? = null,
    val symptoms: Set<Symptom> = emptySet(),
    val note: String = "",
) {
    /** The onset question only matters, and is only shown, for severe pain. */
    val asksOnset: Boolean get() = painScore != null && painScore >= ONSET_QUESTION_MIN_PAIN

    val isComplete: Boolean
        get() = painScore != null && energy != null && bloating != null && bleedingLevel != null

    /**
     * Builds the shared-domain [CheckIn]; the onset is dropped when the question was not asked. Throws
     * [IllegalStateException] for an incomplete draft and [IllegalArgumentException] for an out-of-range value;
     * from Swift prefer [toCheckInOrNull].
     */
    @Throws(IllegalStateException::class, IllegalArgumentException::class)
    fun toCheckIn(): CheckIn {
        check(isComplete) { "draft is incomplete" }
        return CheckIn(
            painScore = requireNotNull(painScore),
            painOnset = if (asksOnset) painOnset else null,
            energy = requireNotNull(energy),
            bloating = requireNotNull(bloating),
            bleedingLevel = requireNotNull(bleedingLevel),
            symptoms = symptoms,
        )
    }

    /** [toCheckIn], or `null` when the draft is incomplete or a value is out of range. Never throws. */
    fun toCheckInOrNull(): CheckIn? = try {
        toCheckIn()
    } catch (_: IllegalStateException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    /** Trimmed note capped at [NOTE_MAX_LENGTH], or `null` when empty. */
    fun normalizedNote(): String? = note.trim().take(NOTE_MAX_LENGTH).ifEmpty { null }

    companion object {
        const val ONSET_QUESTION_MIN_PAIN: Int = 7
        const val NOTE_MAX_LENGTH: Int = 500

        /** A stored check-in and its note, reopened for editing. */
        fun from(checkIn: CheckIn, note: String?): CheckInDraft = CheckInDraft(
            painScore = checkIn.painScore,
            painOnset = checkIn.painOnset,
            energy = checkIn.energy,
            bloating = checkIn.bloating,
            bleedingLevel = checkIn.bleedingLevel,
            symptoms = checkIn.symptoms,
            note = note.orEmpty(),
        )
    }
}
