package com.ayudaendo.shared.safety

import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.triage.Triage

/** SAF-1/SAF-2/SAF-5 on any screen of either app: deterministic, on the device and offline. */
object OnDeviceSafety {
    /** Neutral values for rules that only need the profile: no pain, middle energy, no bloating, no bleeding. */
    val NEUTRAL_CHECK_IN: CheckIn = CheckIn(
        painScore = 0,
        painOnset = null,
        energy = 3,
        bloating = 0,
        bleedingLevel = BleedingLevel.NONE,
        symptoms = emptySet(),
    )

    /**
     * The shared triage on today's check-in, its note and an optional new [message], before any network call.
     * A check-in already stored as an emergency stays one. Unique reasons, sorted by name.
     */
    fun redFlags(
        checkIn: CheckIn,
        risk: RiskProfile,
        note: String?,
        storedEmergency: List<EmergencyReason>,
        message: String? = null,
    ): List<EmergencyReason> {
        val found = storedEmergency +
            Triage.evaluate(checkIn, risk, note).emergencyReasons +
            Triage.evaluate(checkIn, risk, message).emergencyReasons
        return found.distinct().sortedBy { it.name }
    }

    /** The reasons a stored check-in carries into [redFlags]: only an emergency redirect has any. */
    fun storedEmergency(status: SafetyStatus, reasons: List<EmergencyReason>): List<EmergencyReason> =
        if (status == SafetyStatus.EMERGENCY_REDIRECT) reasons else emptyList()

    /**
     * SAF-5: the pregnancy, breastfeeding and anticoagulant disclaimers the profile calls for, from the same shared
     * triage rule as every request; `null` (no profile yet) counts as no flags. The general "not medical advice"
     * line is left out: every screen shows its own.
     */
    fun profileDisclaimers(risk: RiskProfile?): List<Disclaimer> =
        Triage.evaluate(NEUTRAL_CHECK_IN, risk ?: RiskProfile())
            .requiredDisclaimers
            .filter { it != Disclaimer.GENERAL_NOT_MEDICAL_ADVICE }
}
