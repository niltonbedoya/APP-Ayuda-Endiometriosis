package com.ayudaendo.shared.profile

import kotlin.test.Test
import kotlin.test.assertEquals

class ProfileRulesTest {
    private val today = 20_000

    private fun validate(
        lastPeriodStart: Int? = today - 3,
        cycleLength: Int = ProfileRules.DEFAULT_CYCLE_LENGTH,
        periodLength: Int = ProfileRules.DEFAULT_PERIOD_LENGTH,
    ): Set<ProfileError> = ProfileRules.validate(lastPeriodStart, cycleLength, periodLength, today)

    @Test
    fun defaultsAreValid() {
        assertEquals(emptySet(), validate())
        assertEquals(28, ProfileRules.DEFAULT_CYCLE_LENGTH)
        assertEquals(5, ProfileRules.DEFAULT_PERIOD_LENGTH)
    }

    @Test
    fun cycleLengthAccepts21To45() {
        assertEquals(21..45, ProfileRules.CYCLE_LENGTH_RANGE)
        assertEquals(emptySet(), validate(cycleLength = 21))
        assertEquals(emptySet(), validate(cycleLength = 45))
        assertEquals(setOf(ProfileError.CYCLE_LENGTH_OUT_OF_RANGE), validate(cycleLength = 20))
        assertEquals(setOf(ProfileError.CYCLE_LENGTH_OUT_OF_RANGE), validate(cycleLength = 46))
    }

    @Test
    fun periodLengthAccepts2To10() {
        assertEquals(2..10, ProfileRules.PERIOD_LENGTH_RANGE)
        assertEquals(emptySet(), validate(periodLength = 2))
        assertEquals(emptySet(), validate(periodLength = 10))
        assertEquals(setOf(ProfileError.PERIOD_LENGTH_OUT_OF_RANGE), validate(periodLength = 1))
        assertEquals(setOf(ProfileError.PERIOD_LENGTH_OUT_OF_RANGE), validate(periodLength = 11))
    }

    @Test
    fun lastPeriodIsRequiredAndCannotBeInTheFuture() {
        assertEquals(setOf(ProfileError.LAST_PERIOD_MISSING), validate(lastPeriodStart = null))
        assertEquals(emptySet(), validate(lastPeriodStart = today))
        assertEquals(setOf(ProfileError.LAST_PERIOD_IN_FUTURE), validate(lastPeriodStart = today + 1))
    }

    @Test
    fun everyErrorIsReportedAtOnce() {
        assertEquals(
            setOf(ProfileError.LAST_PERIOD_MISSING, ProfileError.CYCLE_LENGTH_OUT_OF_RANGE, ProfileError.PERIOD_LENGTH_OUT_OF_RANGE),
            validate(lastPeriodStart = null, cycleLength = 99, periodLength = 0),
        )
    }
}
