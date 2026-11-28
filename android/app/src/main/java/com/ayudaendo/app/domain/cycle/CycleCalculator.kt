package com.ayudaendo.app.domain.cycle

import com.ayudaendo.app.domain.model.UserProfile
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** The cycle that contains a given date, assuming the profile's average length. */
data class CycleWindow(val start: LocalDate, val dayOfCycle: Int, val length: Int) {
    val end: LocalDate get() = start.plusDays(length - 1L)

    fun dateOfDay(day: Int): LocalDate = start.plusDays(day - 1L)
}

/**
 * Plain calendar arithmetic over the average cycle length. Phase-aware prediction belongs to the
 * shared predictive engine (roadmap Phase 3); this only answers "which cycle day is this date".
 */
object CycleCalculator {
    /** `null` when [date] is before the recorded last period start. */
    fun windowFor(profile: UserProfile, date: LocalDate): CycleWindow? {
        val elapsed = ChronoUnit.DAYS.between(profile.lastPeriodStart, date)
        if (elapsed < 0) return null
        val completedCycles = elapsed / profile.cycleLength
        val start = profile.lastPeriodStart.plusDays(completedCycles * profile.cycleLength)
        val day = (elapsed % profile.cycleLength).toInt() + 1
        return CycleWindow(start = start, dayOfCycle = day, length = profile.cycleLength)
    }
}
