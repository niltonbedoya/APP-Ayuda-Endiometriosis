package com.ayudaendo.app.domain.model

import com.ayudaendo.shared.checkin.CheckInDraft
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.profile.ProfileRules
import java.time.Instant
import java.time.LocalDate

/** Cycle data and risk flags the user enters during onboarding or in Settings. */
data class UserProfile(
    val lastPeriodStart: LocalDate,
    val cycleLength: Int,
    val periodLength: Int,
    val risk: RiskProfile,
) {
    /** The shared profile rules ([ProfileRules]), so both apps accept the same values. */
    companion object {
        val CYCLE_LENGTH_RANGE: IntRange = ProfileRules.CYCLE_LENGTH_RANGE
        val PERIOD_LENGTH_RANGE: IntRange = ProfileRules.PERIOD_LENGTH_RANGE
        const val DEFAULT_CYCLE_LENGTH: Int = ProfileRules.DEFAULT_CYCLE_LENGTH
        const val DEFAULT_PERIOD_LENGTH: Int = ProfileRules.DEFAULT_PERIOD_LENGTH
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

/** A stored check-in reopened as the shared form draft ([CheckInDraft.from]). */
fun DailyCheckIn.toDraft(): CheckInDraft = CheckInDraft.from(checkIn, note)
