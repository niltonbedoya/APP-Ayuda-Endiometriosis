package com.ayudaendo.app.domain.safety

import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.safety.OnDeviceSafety
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Neutral values for rules that only need the profile ([OnDeviceSafety.NEUTRAL_CHECK_IN]). */
val NEUTRAL_CHECK_IN: CheckIn = OnDeviceSafety.NEUTRAL_CHECK_IN

/** SAF-5 on any screen: the shared [OnDeviceSafety.profileDisclaimers] of the local profile. */
class ObserveProfileDisclaimersUseCase(private val profiles: ProfileRepository) {
    operator fun invoke(): Flow<List<Disclaimer>> = profiles.observe().map { profile -> OnDeviceSafety.profileDisclaimers(profile?.risk) }
}

/** SAF-1/SAF-2: the shared [OnDeviceSafety.redFlags], on the device and before any network call. */
fun onDeviceRedFlags(
    checkIn: CheckIn,
    risk: RiskProfile,
    note: String?,
    storedEmergency: List<EmergencyReason>,
    message: String? = null,
): List<EmergencyReason> = OnDeviceSafety.redFlags(checkIn, risk, note, storedEmergency, message)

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
