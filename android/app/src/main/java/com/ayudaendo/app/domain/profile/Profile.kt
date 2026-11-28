package com.ayudaendo.app.domain.profile

import com.ayudaendo.app.domain.model.UserProfile
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.shared.model.RiskProfile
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

enum class ProfileError { LAST_PERIOD_MISSING, LAST_PERIOD_IN_FUTURE, CYCLE_LENGTH_OUT_OF_RANGE, PERIOD_LENGTH_OUT_OF_RANGE }

object ProfileValidator {
    fun validate(input: ProfileInput, today: LocalDate): Set<ProfileError> = buildSet {
        val lastPeriodStart = input.lastPeriodStart
        when {
            lastPeriodStart == null -> add(ProfileError.LAST_PERIOD_MISSING)
            lastPeriodStart.isAfter(today) -> add(ProfileError.LAST_PERIOD_IN_FUTURE)
        }
        if (input.cycleLength !in UserProfile.CYCLE_LENGTH_RANGE) add(ProfileError.CYCLE_LENGTH_OUT_OF_RANGE)
        if (input.periodLength !in UserProfile.PERIOD_LENGTH_RANGE) add(ProfileError.PERIOD_LENGTH_OUT_OF_RANGE)
    }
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
