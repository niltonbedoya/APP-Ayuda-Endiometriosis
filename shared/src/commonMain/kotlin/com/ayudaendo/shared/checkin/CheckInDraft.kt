package com.ayudaendo.shared.checkin

import com.ayudaendo.shared.model.FlowLevel
import com.ayudaendo.shared.model.CheckIn

/** Check-in answers as the form collects them; `null` means "not answered yet". Shared by both apps. */
data class CheckInDraft(
    val discomfort: Int? = null,
    val energy: Int? = null,
    val bloating: Int? = null,
    val flowLevel: FlowLevel? = null,
    val note: String = "",
) {
    val isComplete: Boolean
        get() = discomfort != null && energy != null && bloating != null && flowLevel != null

    /**
     * Builds the shared-domain [CheckIn]. Throws
     * [IllegalStateException] for an incomplete draft and [IllegalArgumentException] for an out-of-range value;
     * from Swift prefer [toCheckInOrNull].
     */
    @Throws(IllegalStateException::class, IllegalArgumentException::class)
    fun toCheckIn(): CheckIn {
        check(isComplete) { "draft is incomplete" }
        return CheckIn(
            discomfort = requireNotNull(discomfort),
            energy = requireNotNull(energy),
            bloating = requireNotNull(bloating),
            flowLevel = requireNotNull(flowLevel),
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
        const val NOTE_MAX_LENGTH: Int = 500

        /** A stored check-in and its note, reopened for editing. */
        fun from(checkIn: CheckIn, note: String?): CheckInDraft = CheckInDraft(
            discomfort = checkIn.discomfort,
            energy = checkIn.energy,
            bloating = checkIn.bloating,
            flowLevel = checkIn.flowLevel,
            note = note.orEmpty(),
        )
    }
}
