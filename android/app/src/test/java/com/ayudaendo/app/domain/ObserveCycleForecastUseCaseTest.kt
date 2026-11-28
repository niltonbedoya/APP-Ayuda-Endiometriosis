package com.ayudaendo.app.domain

import com.ayudaendo.app.domain.cycle.ObserveCycleForecastUseCase
import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.domain.model.UserProfile
import com.ayudaendo.app.fakes.FakeCheckInRepository
import com.ayudaendo.app.fakes.FakeProfileRepository
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.fakes.sampleProfile
import com.ayudaendo.shared.cycle.CycleEngine
import com.ayudaendo.shared.cycle.CycleInput
import com.ayudaendo.shared.cycle.CycleProfile
import com.ayudaendo.shared.cycle.DatedCheckIn
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.CyclePhase
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.TrafficLight
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ObserveCycleForecastUseCaseTest {
    private val checkIns = FakeCheckInRepository()

    private fun record(date: LocalDate, pain: Int = 2, bleeding: BleedingLevel = BleedingLevel.NONE) = DailyCheckIn(
        date = date,
        checkIn = CheckIn(pain, null, 4, 0, bleeding, emptySet()),
        note = null,
        trafficLight = TrafficLight.GREEN,
        safetyStatus = SafetyStatus.SAFE,
        emergencyReasons = emptyList(),
    )

    private fun store(vararg records: DailyCheckIn) {
        checkIns.records.value = records.associateBy { it.date }
    }

    private suspend fun forecastFor(profile: UserProfile?, today: LocalDate = TODAY) =
        ObserveCycleForecastUseCase(FakeProfileRepository(profile), checkIns)(today).first()

    private fun day(date: LocalDate) = date.toEpochDay().toInt()

    @Test
    fun noProfileGivesNoForecast() = runTest {
        assertNull(forecastFor(profile = null))
    }

    @Test
    fun aLastPeriodStartAfterTodayGivesNoForecast() = runTest {
        assertNull(forecastFor(profile = sampleProfile().copy(lastPeriodStart = TODAY.plusDays(1))))
    }

    @Test
    fun mapsProfileLastPeriodAndStoredCheckInsToTheSharedEngineInput() = runTest {
        val start = TODAY.minusDays(40)
        val bleeding = record(TODAY.minusDays(3), bleeding = BleedingLevel.MODERATE)
        val calm = record(TODAY, pain = 1)
        store(bleeding, calm)

        val result = forecastFor(sampleProfile(lastPeriodStart = start))

        val expected = CycleEngine.forecast(
            CycleInput(
                today = day(TODAY),
                profile = CycleProfile(averageCycleLength = 28, periodLength = 5),
                periodStarts = listOf(day(start)),
                checkIns = listOf(DatedCheckIn(day(bleeding.date), bleeding.checkIn), DatedCheckIn(day(calm.date), calm.checkIn)),
            ),
        )
        assertEquals(expected, result)
        // The bleeding check-in became the current period start: the stored check-ins really reached the engine.
        assertEquals(day(TODAY.minusDays(3)), result!!.cycleStart)
        assertEquals(4, result.state.cycleDay)
    }

    @Test
    fun onlyCheckInsInsideTheLookbackReachTheEngine() = runTest {
        val start = TODAY.minusDays(200)
        val tooOld = record(TODAY.minusDays(ObserveCycleForecastUseCase.LOOKBACK_DAYS), bleeding = BleedingLevel.HEAVY)
        val oldest = record(TODAY.minusDays(ObserveCycleForecastUseCase.LOOKBACK_DAYS - 1), bleeding = BleedingLevel.HEAVY)
        store(tooOld, oldest)

        val result = forecastFor(sampleProfile(lastPeriodStart = start))!!

        assertEquals(listOf(day(start), day(oldest.date)), result.periodStarts)
    }

    @Test
    fun profileValuesOutsideTheEngineRangesAreClampedInsteadOfCrashing() = runTest {
        val start = TODAY.minusDays(1)
        val tooLong = UserProfile(lastPeriodStart = start, cycleLength = 90, periodLength = 1, risk = sampleProfile().risk)

        val long = forecastFor(tooLong)!!
        assertEquals(CycleProfile.CYCLE_LENGTH_RANGE.last, long.estimatedCycleLength)
        // Period length 1 is raised to 2: cycle day 2 is still menstrual.
        assertEquals(2, long.state.cycleDay)
        assertEquals(CyclePhase.MENSTRUAL, long.state.currentPhase)

        val tooShort = tooLong.copy(cycleLength = 5, periodLength = 30)
        val short = forecastFor(tooShort)!!
        assertEquals(CycleProfile.CYCLE_LENGTH_RANGE.first, short.estimatedCycleLength)
        assertEquals(CyclePhase.MENSTRUAL, short.projection.first { it.cycleDay == CycleProfile.PERIOD_LENGTH_RANGE.last }.phase)
        assertFalse(short.projection.first { it.cycleDay == CycleProfile.PERIOD_LENGTH_RANGE.last + 1 }.phase == CyclePhase.MENSTRUAL)
    }

    @Test
    fun aCycleLongerThanEstimatedKeepsCountingAndIsOverdue() = runTest {
        val result = forecastFor(sampleProfile(lastPeriodStart = TODAY.minusDays(34)))!!

        assertEquals(35, result.state.cycleDay)
        assertTrue(result.isOverdue)
    }

    @Test
    fun followsTheDateItIsAskedFor() = runTest {
        val profile = sampleProfile(lastPeriodStart = TODAY.minusDays(22))

        assertEquals(23, forecastFor(profile)!!.state.cycleDay)
        assertEquals(24, forecastFor(profile, TODAY.plusDays(1))!!.state.cycleDay)
    }
}
