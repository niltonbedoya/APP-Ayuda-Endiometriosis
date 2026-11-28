package com.ayudaendo.shared.profile

import com.ayudaendo.shared.cycle.CycleProfile

enum class ProfileError { LAST_PERIOD_MISSING, LAST_PERIOD_IN_FUTURE, CYCLE_LENGTH_OUT_OF_RANGE, PERIOD_LENGTH_OUT_OF_RANGE }

/**
 * Profile form rules shared by both apps. Dates are epoch days (days since 1970-01-01 in the user's local calendar).
 * The ranges are the cycle engine's, so a saved profile always fits the forecast.
 */
object ProfileRules {
    val CYCLE_LENGTH_RANGE: IntRange = CycleProfile.CYCLE_LENGTH_RANGE
    val PERIOD_LENGTH_RANGE: IntRange = CycleProfile.PERIOD_LENGTH_RANGE
    const val DEFAULT_CYCLE_LENGTH: Int = 28
    const val DEFAULT_PERIOD_LENGTH: Int = 5

    /** Every problem at once; an empty set means the profile can be saved. Never throws. */
    fun validate(lastPeriodStart: Int?, cycleLength: Int, periodLength: Int, today: Int): Set<ProfileError> = buildSet {
        when {
            lastPeriodStart == null -> add(ProfileError.LAST_PERIOD_MISSING)
            lastPeriodStart > today -> add(ProfileError.LAST_PERIOD_IN_FUTURE)
        }
        if (cycleLength !in CYCLE_LENGTH_RANGE) add(ProfileError.CYCLE_LENGTH_OUT_OF_RANGE)
        if (periodLength !in PERIOD_LENGTH_RANGE) add(ProfileError.PERIOD_LENGTH_OUT_OF_RANGE)
    }
}
