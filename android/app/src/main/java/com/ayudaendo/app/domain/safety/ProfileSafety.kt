package com.ayudaendo.app.domain.safety

import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.triage.Triage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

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
 * SAF-5 on any screen: the pregnancy, breastfeeding and anticoagulant disclaimers the local profile calls for, from
 * the same shared triage rule as every request. Deterministic, on the device and offline. The general "not medical
 * advice" line is left out: every screen shows its own.
 */
class ObserveProfileDisclaimersUseCase(private val profiles: ProfileRepository) {
    operator fun invoke(): Flow<List<Disclaimer>> = profiles.observe().map { profile ->
        Triage.evaluate(NEUTRAL_CHECK_IN, profile?.risk ?: RiskProfile())
            .requiredDisclaimers
            .filter { it != Disclaimer.GENERAL_NOT_MEDICAL_ADVICE }
    }
}

/**
 * SAF-1/SAF-2: the shared deterministic triage on today's check-in, its note and an optional new [message], all on the
 * device and before any network call. A check-in already stored as an emergency stays one.
 */
fun onDeviceRedFlags(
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

/** The profile only adds disclaimers and exclusions; a failed read must never block triage (same rule as the check-in). */
suspend fun ProfileRepository.riskOrDefault(): RiskProfile = riskOrNull() ?: RiskProfile()

/** The stored risk flags (the empty default without a profile yet), or null when the profile could not be read. */
suspend fun ProfileRepository.riskOrNull(): RiskProfile? = try {
    get()?.risk ?: RiskProfile()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}
