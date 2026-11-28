package com.ayudaendo.app.domain.model

import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.PainOnset
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.Symptom
import com.ayudaendo.shared.model.TrafficLight
import java.time.Instant
import java.time.LocalDate

/** Cycle data and risk flags the user enters during onboarding or in Settings. */
data class UserProfile(
    val lastPeriodStart: LocalDate,
    val cycleLength: Int,
    val periodLength: Int,
    val risk: RiskProfile,
) {
    companion object {
        val CYCLE_LENGTH_RANGE: IntRange = 21..45
        val PERIOD_LENGTH_RANGE: IntRange = 2..10
        const val DEFAULT_CYCLE_LENGTH: Int = 28
        const val DEFAULT_PERIOD_LENGTH: Int = 5
    }
}

/** The consent text version the user accepted, and when. */
data class ConsentRecord(val version: Int, val acceptedAt: Instant)

/** One stored check-in per local date, with the deterministic results computed when it was saved. */
data class DailyCheckIn(
    val date: LocalDate,
    val checkIn: CheckIn,
    val note: String?,
    val trafficLight: TrafficLight,
    val safetyStatus: SafetyStatus,
    val emergencyReasons: List<EmergencyReason>,
)

/** Check-in answers as the form collects them; `null` means "not answered yet". */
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

    /** Builds the shared-domain [CheckIn]; the onset is dropped when the question was not asked. */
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

    /** Trimmed note, or `null` when empty. */
    fun normalizedNote(): String? = note.trim().take(NOTE_MAX_LENGTH).ifEmpty { null }

    companion object {
        const val ONSET_QUESTION_MIN_PAIN: Int = 7
        const val NOTE_MAX_LENGTH: Int = 500

        fun from(record: DailyCheckIn): CheckInDraft = CheckInDraft(
            painScore = record.checkIn.painScore,
            painOnset = record.checkIn.painOnset,
            energy = record.checkIn.energy,
            bloating = record.checkIn.bloating,
            bleedingLevel = record.checkIn.bleedingLevel,
            symptoms = record.checkIn.symptoms,
            note = record.note.orEmpty(),
        )
    }
}
