package com.ayudaendo.app.domain.profile

import com.ayudaendo.app.domain.model.UserProfile
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.profile.ProfileError
import com.ayudaendo.shared.profile.ProfileRules
import java.time.Clock
import java.time.LocalDate

/** Profile answers as the form collects them; `null` means "not answered yet". */
data class ProfileInput(
    val lastPeriodStart: LocalDate? = null,
    val cycleLength: Int = UserProfile.DEFAULT_CYCLE_LENGTH,
    val periodLength: Int = UserProfile.DEFAULT_PERIOD_LENGTH,
    val risk: RiskProfile = RiskProfile(),
) {
    companion object {
        fun from(profile: UserProfile): ProfileInput =
            ProfileInput(profile.lastPeriodStart, profile.cycleLength, profile.periodLength, profile.risk)
    }
}

/**
 * Android adapter over the shared [ProfileRules]: local dates become epoch days. A date beyond the `Int` epoch-day
 * range is clamped, so it keeps its side of today instead of throwing.
 */
object ProfileValidator {
    fun validate(input: ProfileInput, today: LocalDate): Set<ProfileError> = ProfileRules.validate(
        lastPeriodStart = input.lastPeriodStart?.clampedEpochDay(),
        cycleLength = input.cycleLength,
        periodLength = input.periodLength,
        today = today.clampedEpochDay(),
    )

    private fun LocalDate.clampedEpochDay(): Int = toEpochDay().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
}

sealed interface ProfileSaveResult {
    data class Saved(val profile: UserProfile) : ProfileSaveResult

    data class Invalid(val errors: Set<ProfileError>) : ProfileSaveResult
}

class SaveProfileUseCase(
    private val profiles: ProfileRepository,
    private val clock: Clock,
) {
    suspend operator fun invoke(input: ProfileInput): ProfileSaveResult {
        val errors = ProfileValidator.validate(input, LocalDate.now(clock))
        if (errors.isNotEmpty()) return ProfileSaveResult.Invalid(errors)
        val profile = UserProfile(
            lastPeriodStart = requireNotNull(input.lastPeriodStart),
            cycleLength = input.cycleLength,
            periodLength = input.periodLength,
            risk = input.risk,
        )
        profiles.save(profile)
        return ProfileSaveResult.Saved(profile)
    }
}
