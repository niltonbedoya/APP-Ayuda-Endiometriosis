package com.ayudaendo.app.domain.cycle

import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.domain.model.UserProfile
import com.ayudaendo.app.domain.port.CheckInRepository
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.shared.cycle.CycleForecast
import com.ayudaendo.shared.cycle.CycleInputs
import com.ayudaendo.shared.cycle.DatedCheckIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/**
 * The shared, deterministic cycle forecast (`docs/architecture/cycle-engine-v1.md`) for [today], fed
 * with the profile and the check-ins of the last [LOOKBACK_DAYS] days through the shared [CycleInputs]
 * mapping. Emits `null` without a profile or without a known period start on or before [today].
 */
class ObserveCycleForecastUseCase(
    private val profiles: ProfileRepository,
    private val checkIns: CheckInRepository,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(today: LocalDate): Flow<CycleForecast?> =
        profiles.observe().flatMapLatest { profile ->
            if (profile == null) {
                flowOf(null)
            } else {
                checkIns.observeRange(today.minusDays(LOOKBACK_DAYS - 1), today).map { records -> forecast(profile, records, today) }
            }
        }

    // DailyCheckIn.checkIn is the shared CheckIn SubmitCheckInUseCase built from the draft and stored as is.
    private fun forecast(profile: UserProfile, records: List<DailyCheckIn>, today: LocalDate): CycleForecast? =
        CycleInputs.forecast(
            today = today.epochDay(),
            lastPeriodStart = profile.lastPeriodStart.epochDay(),
            cycleLength = profile.cycleLength,
            periodLength = profile.periodLength,
            checkIns = records.map { DatedCheckIn(it.date.epochDay(), it.checkIn) },
        )

    companion object {
        /** Days of history, today included, the engine reads ([CycleInputs.LOOKBACK_DAYS]). */
        const val LOOKBACK_DAYS: Long = CycleInputs.LOOKBACK_DAYS.toLong()
    }
}

private fun LocalDate.epochDay(): Int = Math.toIntExact(toEpochDay())
