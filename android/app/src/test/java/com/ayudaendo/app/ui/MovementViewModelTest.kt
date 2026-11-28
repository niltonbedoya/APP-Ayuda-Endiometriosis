package com.ayudaendo.app.ui

import app.cash.turbine.test
import com.ayudaendo.app.domain.consent.ConsentPolicy
import com.ayudaendo.app.domain.cycle.ObserveCycleForecastUseCase
import com.ayudaendo.app.domain.model.ConsentRecord
import com.ayudaendo.app.domain.port.GatewayFailure
import com.ayudaendo.app.domain.safety.ObserveProfileDisclaimersUseCase
import com.ayudaendo.app.domain.workout.DefaultSessionUseCase
import com.ayudaendo.app.domain.workout.ObserveMovementDayUseCase
import com.ayudaendo.app.domain.workout.PersonalizeNotice
import com.ayudaendo.app.domain.workout.RequestWorkoutUseCase
import com.ayudaendo.app.domain.workout.SessionExercise
import com.ayudaendo.app.domain.workout.TimerPhase
import com.ayudaendo.app.fakes.FakeAgentGateway
import com.ayudaendo.app.fakes.FakeCheckInRepository
import com.ayudaendo.app.fakes.FakeConsentRepository
import com.ayudaendo.app.fakes.FakeProfileRepository
import com.ayudaendo.app.fakes.MutableClock
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.fakes.edgeEmergency
import com.ayudaendo.app.fakes.pick
import com.ayudaendo.app.fakes.prescription
import com.ayudaendo.app.fakes.sampleProfile
import com.ayudaendo.app.fakes.storedCheckIn
import com.ayudaendo.app.fakes.workoutCompleted
import com.ayudaendo.app.ui.screens.movement.MovementEvent
import com.ayudaendo.app.ui.screens.movement.MovementUiState
import com.ayudaendo.app.ui.screens.movement.MovementViewModel
import com.ayudaendo.shared.model.AgentRequestType
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.LoadTag
import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.workout.ExerciseCatalog
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class MovementViewModelTest : MainDispatcherTest() {
    private val clock = MutableClock()
    private val checkIns = FakeCheckInRepository()
    private val profiles = FakeProfileRepository(sampleProfile())
    private val consents = FakeConsentRepository(ConsentRecord(ConsentPolicy.CURRENT_VERSION, Instant.EPOCH))
    private val gateway = FakeAgentGateway()
    private val catalog = ExerciseCatalog.DEFAULT

    private fun viewModel() = MovementViewModel(
        observeDay = ObserveMovementDayUseCase(checkIns, profiles, consents),
        defaultSession = DefaultSessionUseCase(catalog),
        requestWorkout = RequestWorkoutUseCase(checkIns, profiles, consents, ObserveCycleForecastUseCase(profiles, checkIns), gateway, clock),
        observeDisclaimers = ObserveProfileDisclaimersUseCase(profiles),
        clock = clock,
    )

    private fun TestScope.started(): MovementViewModel = viewModel().also { vm ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
    }

    private suspend fun save(light: TrafficLight) = checkIns.save(storedCheckIn(light))

    private fun MovementUiState.ids() = session.map(SessionExercise::exerciseId)

    /** SAF-3 on the device: a RED day never shows strength or a catalog exercise with a load tag. */
    private fun assertSafeForRed(state: MovementUiState) {
        assertEquals(TrafficLight.RED, state.day!!.status)
        assertTrue(state.session.isNotEmpty())
        state.session.forEach { item ->
            val entry = catalog.byId(item.exerciseId)!!
            assertEquals("${item.exerciseId} is not restorative", Modality.RESTORATIVE, entry.modality)
            assertEquals(Modality.RESTORATIVE, item.modality)
            assertTrue("${item.exerciseId} carries a load", entry.loadTags.isEmpty() && item.loadTags.isEmpty())
        }
    }

    @Test
    fun withoutACheckInTheDefaultSessionIsRestorativeAndSafeForRed() = runTest {
        val vm = started()
        val state = vm.state.value
        assertFalse(state.loading)
        assertNull(state.day!!.checkIn)
        assertEquals(Modality.RESTORATIVE, state.day!!.modality)
        assertEquals(catalog.defaultSessions.getValue(Modality.RESTORATIVE), state.ids())
        assertFalse(state.day!!.canPersonalize)
        assertSafeForRed(state)

        vm.personalize()
        assertTrue("nothing is sent without a check-in today", gateway.requests.isEmpty())
    }

    @Test
    fun onARedCheckInTheDefaultSessionIsSafe() = runTest {
        save(TrafficLight.RED)
        val vm = started()
        assertEquals(TrafficLight.RED, vm.state.value.day!!.checkIn)
        assertSafeForRed(vm.state.value)
    }

    @Test
    fun onARedDayAForgedStrengthAnswerIsRejectedAndTheSafeSessionStays() = runTest {
        save(TrafficLight.RED)
        val vm = started()
        val forged = listOf(
            prescription(Modality.STRENGTH, pick("glute_bridge"), pick("dumbbell_romanian_deadlift")),
            prescription(Modality.RESTORATIVE, pick("childs_pose"), pick("forearm_plank", loadTags = emptyList())),
            prescription(Modality.RESTORATIVE, pick("cat_cow"), pick("bodyweight_squat")),
        )
        forged.forEach { answer ->
            gateway.answer(workoutCompleted(answer))
            vm.personalize()
            val state = vm.state.value
            assertFalse(state.personalized)
            assertEquals(PersonalizeNotice.KEPT_DEFAULT, state.notice)
            assertSafeForRed(state)
            vm.dismissNotice()
        }
        assertEquals(3, gateway.requests.size)
    }

    @Test
    fun anAcceptedAnswerReplacesTheSessionUntilTheDayChangesOrTheUserGoesBack() = runTest {
        save(TrafficLight.GREEN)
        gateway.answer(workoutCompleted(prescription(Modality.STRENGTH, pick("wall_push_up", sets = 2), pick("band_row"), pick("glute_bridge"))))
        val vm = started()
        assertEquals(catalog.defaultSessions.getValue(Modality.STRENGTH), vm.state.value.ids())

        vm.personalize()
        assertTrue(vm.state.value.personalized)
        assertEquals(listOf("wall_push_up", "band_row", "glute_bridge"), vm.state.value.ids())
        assertNull(vm.state.value.notice)

        vm.useDefault()
        assertFalse(vm.state.value.personalized)
        assertEquals(catalog.defaultSessions.getValue(Modality.STRENGTH), vm.state.value.ids())

        vm.personalize()
        assertTrue(vm.state.value.personalized)
        // A new check-in that turns the day RED drops the strength answer at once.
        save(TrafficLight.RED)
        assertFalse(vm.state.value.personalized)
        assertSafeForRed(vm.state.value)
    }

    @Test
    fun aPersonalizedSessionDoesNotCarryIntoTheNextDay() = runTest {
        save(TrafficLight.GREEN)
        gateway.answer(workoutCompleted(prescription(Modality.STRENGTH, pick("wall_push_up"), pick("band_row"))))
        val vm = started()
        vm.personalize()
        assertTrue(vm.state.value.personalized)

        clock.advanceDays(1)
        vm.refreshToday()
        assertNull(vm.state.value.day!!.checkIn)
        assertFalse(vm.state.value.personalized)
        assertSafeForRed(vm.state.value)
    }

    @Test
    fun failuresKeepTheDefaultSessionWithACalmNotice() = runTest {
        save(TrafficLight.YELLOW)
        gateway.fail(GatewayFailure.OFFLINE)
        val vm = started()
        val before = vm.state.value.ids()

        vm.personalize()
        assertEquals(PersonalizeNotice.OFFLINE, vm.state.value.notice)
        assertEquals(before, vm.state.value.ids())
        assertFalse(vm.state.value.working)

        vm.dismissNotice()
        assertNull(vm.state.value.notice)
    }

    @Test
    fun anEdgeEmergencyIsSentAsAnEvent() = runTest {
        save(TrafficLight.YELLOW)
        gateway.answer(edgeEmergency(AgentRequestType.WORKOUT_PLAN, listOf(EmergencyReason.SUDDEN_SEVERE_PAIN)))
        val vm = started()
        vm.events.test {
            vm.personalize()
            assertEquals(MovementEvent.Emergency(listOf(EmergencyReason.SUDDEN_SEVERE_PAIN)), awaitItem())
        }
        assertFalse(vm.state.value.working)
    }

    @Test
    fun pregnancyAddsItsDisclaimerAndRemovesLoadedExercises() = runTest {
        profiles.profile.value = sampleProfile(risk = RiskProfile(pregnant = true))
        save(TrafficLight.GREEN)
        val vm = started()
        val state = vm.state.value
        assertTrue(Disclaimer.PREGNANCY in state.disclaimers)
        assertTrue(state.ids().none { catalog.byId(it)!!.isPregnancyExcluded })
        assertTrue(state.session.none { LoadTag.HIGH_INTRA_ABDOMINAL_PRESSURE in it.loadTags || LoadTag.HEAVY_LOAD in it.loadTags })
    }

    @Test
    fun theTimerRunsTheSetsOfTheChosenExercise() = runTest {
        val vm = started()
        val first = vm.state.value.session.first()
        vm.startTimer(first.exerciseId)
        runCurrent()

        val timer = vm.state.value.timer!!
        assertEquals(first.exerciseId, timer.plan.exerciseId)
        assertEquals(first.sets, timer.plan.sets)
        assertEquals(TimerPhase.WORK, timer.phase)
        assertEquals(first.dose.amount, timer.remainingSeconds)

        vm.pauseTimer()
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(first.dose.amount, vm.state.value.timer!!.remainingSeconds)
        vm.resumeTimer()
        advanceTimeBy(first.dose.amount * 1_000L)
        runCurrent()
        assertEquals(TimerPhase.REST, vm.state.value.timer!!.phase)
        vm.skipRest()
        assertEquals(2, vm.state.value.timer!!.set)
        vm.finishTimer()
        assertEquals(TimerPhase.FINISHED, vm.state.value.timer!!.phase)
        vm.closeTimer()
        assertNull(vm.state.value.timer)
    }

    @Test
    fun aStrengthTimerClosesWhenANewCheckInTurnsTheDayRed() = runTest {
        save(TrafficLight.GREEN)
        val vm = started()
        vm.startTimer("glute_bridge")
        runCurrent()
        assertEquals("glute_bridge", vm.state.value.timer!!.plan.exerciseId)

        save(TrafficLight.RED)
        runCurrent()
        assertNull("SAF-3: no strength timer on a RED day", vm.state.value.timer)
        assertSafeForRed(vm.state.value)

        // Closed, not hidden: it does not come back when the day turns green again.
        save(TrafficLight.GREEN)
        advanceTimeBy(5_000)
        runCurrent()
        assertNull(vm.state.value.timer)
    }

    @Test
    fun aTimerClosesWhenTheStatusChangesOrItsExerciseLeavesTheSession() = runTest {
        save(TrafficLight.GREEN)
        gateway.answer(workoutCompleted(prescription(Modality.STRENGTH, pick("wall_push_up"), pick("band_row"))))
        val vm = started()
        vm.startTimer("glute_bridge")
        runCurrent()
        // Same modality, new status: the session was chosen for another status.
        save(TrafficLight.YELLOW)
        runCurrent()
        assertNull(vm.state.value.timer)

        vm.personalize()
        vm.startTimer("wall_push_up")
        runCurrent()
        assertEquals("wall_push_up", vm.state.value.timer!!.plan.exerciseId)
        vm.useDefault()
        runCurrent()
        assertFalse("wall_push_up" in vm.state.value.ids())
        assertNull("the timer's exercise is no longer on screen", vm.state.value.timer)
    }

    @Test
    fun anUnexpectedFailureKeepsTheDefaultSessionWithACalmNotice() = runTest {
        save(TrafficLight.GREEN)
        gateway.respond = { error("disk full") }
        val vm = started()
        val before = vm.state.value.ids()

        vm.personalize()
        runCurrent()
        val state = vm.state.value
        assertEquals(PersonalizeNotice.KEPT_DEFAULT, state.notice)
        assertFalse(state.working)
        assertFalse(state.personalized)
        assertEquals(before, state.ids())
    }

    @Test
    fun aTimerOnlyStartsForAnExerciseOfTheCurrentSession() = runTest {
        val vm = started()
        vm.startTimer("glute_bridge")
        assertNull("a strength exercise cannot be started on a restorative day", vm.state.value.timer)
    }
}
