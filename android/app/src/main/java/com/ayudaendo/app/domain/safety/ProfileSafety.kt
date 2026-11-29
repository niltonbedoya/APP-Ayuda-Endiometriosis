package com.ayudaendo.app.domain.safety

import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.safety.OnDeviceSafety
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** SAF-5 on any screen: the shared [OnDeviceSafety.profileDisclaimers] of the local profile. */
class ObserveProfileDisclaimersUseCase(private val profiles: ProfileRepository) {
    operator fun invoke(): Flow<List<Disclaimer>> = profiles.observe().map { profile -> OnDeviceSafety.profileDisclaimers(profile?.risk) }
}

/** The profile only adds disclaimers and exclusions; a failed read falls back to no flags. */
suspend fun ProfileRepository.riskOrDefault(): RiskProfile = riskOrNull() ?: RiskProfile()

/** The stored risk flags (the empty default without a profile yet), or null when the profile could not be read. */
suspend fun ProfileRepository.riskOrNull(): RiskProfile? = try {
    get()?.risk ?: RiskProfile()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}
