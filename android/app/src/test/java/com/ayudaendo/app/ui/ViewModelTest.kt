package com.ayudaendo.app.ui

import app.cash.turbine.test
import com.ayudaendo.app.domain.checkin.SubmitCheckInUseCase
import com.ayudaendo.app.domain.cycle.ObserveCycleForecastUseCase
import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.domain.model.UserProfile
import com.ayudaendo.app.fakes.FakeCheckInRepository
import com.ayudaendo.app.fakes.FakeEraser
import com.ayudaendo.app.fakes.FakeProfileRepository
import com.ayudaendo.app.fakes.FakeReminderScheduler
import com.ayudaendo.app.fakes.FakeReminderSettings
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.fakes.fixedClock
import com.ayudaendo.app.fakes.sampleProfile
import com.ayudaendo.app.ui.screens.calendar.CalendarViewModel
import com.ayudaendo.app.ui.screens.checkin.CheckInEvent
import com.ayudaendo.app.ui.screens.checkin.CheckInViewModel
import com.ayudaendo.app.ui.screens.home.HomeViewModel
import com.ayudaendo.app.ui.screens.settings.SettingsEvent
import com.ayudaendo.app.ui.screens.settings.SettingsViewModel
import com.ayudaendo.app.ui.screens.recovery.StorageRecoveryEvent
import com.ayudaendo.app.ui.state.EraseState
import com.ayudaendo.app.ui.screens.recovery.StorageRecoveryViewModel
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.Symptom
import com.ayudaendo.shared.model.TrafficLight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalCoroutinesApi::class)
abstract class MainDispatcherTest {
    @Before
    fun setMainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()
}

private fun stored(date: LocalDate, light: TrafficLight) = DailyCheckIn(
    date = date,
    checkIn = CheckIn(2, null, 4, 0, BleedingLevel.NONE, emptySet()),
    note = null,
    trafficLight = light,
    safetyStatus = SafetyStatus.SAFE,
    emergencyReasons = emptyList(),
)

class CheckInViewModelTest : MainDispatcherTest() {
    private val checkIns = FakeCheckInRepository()
    private val profiles = FakeProfileRepository(sampleProfile())
    private val clock = fixedClock()

    private fun viewModel() = CheckInViewModel(SubmitCheckInUseCase(checkIns, profiles, clock), checkIns, clock)

    private fun CheckInViewModel.answerCalm() {
        setPain(2)
        setEnergy(4)
        setBloating(0)
        setBleeding(BleedingLevel.NONE)
    }

    @Test
    fun emergencyCheckInEmitsEmergencyNavigationFirstAndOnly() = runTest {
        val vm = viewModel()
        vm.answerCalm()
        vm.toggleSymptom(Symptom.PERITONEAL_SIGNS)

        vm.events.test {
            vm.save()
            assertEquals(CheckInEvent.Emergency(listOf(EmergencyReason.PERITONEAL_SIGNS)), awaitItem())
            expectNoEvents()
        }
        assertEquals(TrafficLight.RED, checkIns.records.value.getValue(TODAY).trafficLight)
    }

    @Test
    fun ordinaryCheckInIsPersistedThenReportsSaved() = runTest {
        val vm = viewModel()
        vm.answerCalm()

        vm.events.test {
            vm.save()
            assertEquals(CheckInEvent.Saved, awaitItem())
        }
        assertEquals(TrafficLight.GREEN, checkIns.records.value.getValue(TODAY).trafficLight)
    }

    @Test
    fun incompleteCheckInIsNotSaved() = runTest {
        val vm = viewModel()
        vm.setPain(4)

        vm.events.test {
            vm.save()
            expectNoEvents()
        }
        assertTrue(checkIns.records.value.isEmpty())
        assertFalse(vm.state.value.draft.isComplete)
    }

    @Test
    fun storageFailureShowsAnErrorInsteadOfSaved() = runTest {
        checkIns.failOnSave = true
        val vm = viewModel()
        vm.answerCalm()

        vm.events.test {
            vm.save()
            expectNoEvents()
        }
        assertTrue(vm.state.value.saveFailed)
    }

    @Test
    fun todaysExistingCheckInPrefillsTheForm() = runTest {
        checkIns.records.value = mapOf(TODAY to stored(TODAY, TrafficLight.GREEN))

        val vm = viewModel()

        assertEquals(2, vm.state.value.draft.painScore)
        assertTrue(vm.state.value.draft.isComplete)
    }
}

class HomeViewModelTest : MainDispatcherTest() {
    private val checkIns = FakeCheckInRepository()

    private fun viewModel(profile: UserProfile) =
        HomeViewModel(ObserveCycleForecastUseCase(FakeProfileRepository(profile), checkIns), checkIns, fixedClock())

    @Test
    fun ringShowsEachLoggedDayOfTheCurrentCycleAndToday() = runTest {
        val profile = sampleProfile(lastPeriodStart = TODAY.minusDays(22))
        checkIns.records.value = mapOf(
            TODAY.minusDays(23) to stored(TODAY.minusDays(23), TrafficLight.GREEN), // previous cycle
            TODAY.minusDays(22) to stored(TODAY.minusDays(22), TrafficLight.RED),
            TODAY to stored(TODAY, TrafficLight.YELLOW),
        )

        val vm = viewModel(profile)

        val state = vm.state.first { it != null }!!
        assertEquals(23, state.dayOfCycle)
        assertEquals(28, state.days.size)
        assertEquals(TrafficLight.RED, state.days[0])
        assertEquals(TrafficLight.YELLOW, state.days[22])
        assertEquals(2, state.days.count { it != null })
        assertEquals(TrafficLight.YELLOW, state.today)
        assertFalse(state.todayProjected)
    }

    @Test
    fun withoutACheckInTodayTheStatusIsTheProjectedOneAndFlaggedAsSuch() = runTest {
        val profile = sampleProfile(lastPeriodStart = TODAY.minusDays(22))
        checkIns.records.value = mapOf(TODAY.minusDays(1) to stored(TODAY.minusDays(1), TrafficLight.RED))
        val forecast = ObserveCycleForecastUseCase(FakeProfileRepository(profile), checkIns)(TODAY).first()!!

        val state = viewModel(profile).state.first { it != null }!!

        assertTrue(state.todayProjected)
        assertEquals(forecast.state.trafficLightStatus, state.today)
        assertEquals(forecast.state.currentPhase, state.phase)
        assertEquals(forecast.state.projectedRiskWindow, state.riskWindow)
        assertEquals(TrafficLight.RED, state.days[21])
    }

    @Test
    fun theStoredStatusOfTodaysCheckInWinsOverTheProjection() = runTest {
        val profile = sampleProfile(lastPeriodStart = TODAY.minusDays(22))
        // Calm answers stored as RED (as a note-only emergency is): Home shows what was recorded.
        checkIns.records.value = mapOf(TODAY to stored(TODAY, TrafficLight.RED))

        val state = viewModel(profile).state.first { it != null }!!

        assertEquals(TrafficLight.RED, state.today)
        assertFalse(state.todayProjected)
    }

    @Test
    fun anOverdueCycleGrowsTheRingSoTodayStillHasASegment() = runTest {
        val profile = sampleProfile(lastPeriodStart = TODAY.minusDays(34))
        checkIns.records.value = mapOf(TODAY to stored(TODAY, TrafficLight.GREEN))

        val state = viewModel(profile).state.first { it != null }!!

        assertEquals(35, state.dayOfCycle)
        assertEquals(35, state.days.size)
        assertEquals(TrafficLight.GREEN, state.days[34])
        assertTrue(state.overdue)
    }

    @Test
    fun aVeryLongOverdueCycleCapsTheRingAndAsksToUpdateTheLastPeriod() = runTest {
        val state = viewModel(sampleProfile(lastPeriodStart = TODAY.minusDays(200))).state.first { it != null }!!

        assertEquals(201, state.dayOfCycle)
        assertEquals("the ring never grows past the longest plausible cycle", 45, state.days.size)
        assertTrue(state.longOverdue)
    }

    @Test
    fun anOverdueCycleWithinThePlausibleRangeIsNotLongOverdue() = runTest {
        val state = viewModel(sampleProfile(lastPeriodStart = TODAY.minusDays(44))).state.first { it != null }!!

        assertEquals(45, state.days.size)
        assertFalse(state.longOverdue)
    }

    @Test
    fun confidenceBelowOneHalfIsFlaggedAsLow() = runTest {
        val coldStart = viewModel(sampleProfile(lastPeriodStart = TODAY.minusDays(22))).state.first { it != null }!!
        assertTrue(coldStart.lowConfidence)
        assertFalse(coldStart.overdue)

        // Three complete 28-day cycles detected from bleeding check-ins: confidence 0.5, no longer low.
        val start = TODAY.minusDays(84 + 9)
        val bleeding = CheckIn(2, null, 4, 0, BleedingLevel.MODERATE, emptySet())
        checkIns.records.value = listOf(0L, 28L, 56L, 84L).associate { offset ->
            val date = start.plusDays(offset)
            date to stored(date, TrafficLight.YELLOW).copy(checkIn = bleeding)
        }
        val regular = viewModel(sampleProfile(lastPeriodStart = start)).state.first { it != null }!!
        assertFalse(regular.lowConfidence)
        assertEquals(10, regular.dayOfCycle)
    }
}

class CalendarViewModelTest : MainDispatcherTest() {
    @Test
    fun showsTheCurrentMonthNavigatesBackAndNeverPastTheCurrentMonth() = runTest {
        val checkIns = FakeCheckInRepository()
        val lastMonthDay = TODAY.minusMonths(1).withDayOfMonth(3)
        checkIns.records.value = mapOf(
            TODAY to stored(TODAY, TrafficLight.YELLOW),
            lastMonthDay to stored(lastMonthDay, TrafficLight.RED),
        )
        val vm = CalendarViewModel(checkIns, fixedClock())

        assertEquals(YearMonth.from(TODAY), vm.state.value.month)
        assertEquals(TrafficLight.YELLOW, vm.state.first { it.days.isNotEmpty() }.days.getValue(TODAY).trafficLight)
        assertFalse(vm.state.value.canGoNext)

        vm.nextMonth()
        assertEquals(YearMonth.from(TODAY), vm.state.value.month)

        vm.previousMonth()
        val previous = vm.state.first { it.month == YearMonth.from(lastMonthDay) && it.days.isNotEmpty() }
        assertEquals(setOf(lastMonthDay), previous.days.keys)

        vm.select(lastMonthDay)
        assertEquals(lastMonthDay, vm.state.value.selected)
        assertNull(vm.state.value.days[lastMonthDay.plusDays(1)])
    }
}

class SettingsViewModelTest : MainDispatcherTest() {
    private val settings = FakeReminderSettings()
    private val scheduler = FakeReminderScheduler()
    private val eraser = FakeEraser()

    private fun viewModel() = SettingsViewModel(FakeProfileRepository(sampleProfile()), settings, scheduler, eraser)

    @Test
    fun reminderIsOffByDefaultAndTogglesSchedule() = runTest {
        val vm = viewModel()
        assertFalse(vm.state.first { it.profile != null }.reminderEnabled)

        vm.setReminder(true)
        assertTrue(settings.enabled.first())
        assertTrue(scheduler.scheduled)

        vm.setReminder(false)
        assertFalse(settings.enabled.first())
        assertFalse(scheduler.scheduled)
    }

    @Test
    fun eraseRunsOnceAndReportsCompletion() = runTest {
        val vm = viewModel()

        vm.events.test {
            vm.eraseAll()
            assertEquals(SettingsEvent.Erased, awaitItem())
        }
        assertEquals(1, eraser.calls)
    }
}

class StorageRecoveryViewModelTest : MainDispatcherTest() {
    private val eraser = FakeEraser()

    @Test
    fun startingOverErasesOnceThenAsksForARestart() = runTest {
        val vm = StorageRecoveryViewModel(eraser)

        vm.events.test {
            vm.startOver()
            vm.startOver()
            assertEquals(StorageRecoveryEvent.Restart, awaitItem())
        }
        assertEquals(1, eraser.calls)
    }

    @Test
    fun aFailedEraseIsReportedAndCanBeRetried() = runTest {
        eraser.failing = true
        val vm = StorageRecoveryViewModel(eraser)

        vm.startOver()
        assertEquals(EraseState(running = false, failed = true), vm.state.value)

        eraser.failing = false
        vm.events.test {
            vm.startOver()
            assertEquals(StorageRecoveryEvent.Restart, awaitItem())
        }
        assertEquals(2, eraser.calls)
    }
}
