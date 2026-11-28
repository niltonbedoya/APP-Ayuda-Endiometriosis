package com.ayudaendo.app.domain

import com.ayudaendo.app.domain.workout.SetTimerController
import com.ayudaendo.app.domain.workout.SetTimerState
import com.ayudaendo.app.domain.workout.TimerPhase
import com.ayudaendo.app.domain.workout.TimerPlan
import com.ayudaendo.shared.workout.DoseKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** P6-S5 set timer: a pure state machine driven by an injected ticker, tested in virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class SetTimerTest {
    private val timed = TimerPlan(exerciseId = "childs_pose", sets = 2, doseKind = DoseKind.TIME, amount = 3, restSeconds = 2)
    private val reps = TimerPlan(exerciseId = "glute_bridge", sets = 2, doseKind = DoseKind.REPS, amount = 12, restSeconds = 2)

    private fun TestScope.seconds(n: Int) {
        advanceTimeBy(n * 1_000L)
        runCurrent()
    }

    private fun SetTimerController.now(): SetTimerState = requireNotNull(state.value)

    @Test
    fun aTimedDoseCountsWorkThenRestForEachSetAndEndsAfterTheLastSet() = runTest {
        val timer = SetTimerController(backgroundScope)
        timer.start(timed)
        runCurrent()

        assertEquals(SetTimerState(timed, set = 1, phase = TimerPhase.WORK, remainingSeconds = 3), timer.now())
        seconds(1)
        assertEquals(2, timer.now().remainingSeconds)
        seconds(2)
        assertEquals(SetTimerState(timed, set = 1, phase = TimerPhase.REST, remainingSeconds = 2), timer.now())
        seconds(2)
        assertEquals(SetTimerState(timed, set = 2, phase = TimerPhase.WORK, remainingSeconds = 3), timer.now())
        seconds(3)
        // No rest after the last set: the exercise is done.
        assertEquals(TimerPhase.FINISHED, timer.now().phase)
        assertNull(timer.now().remainingSeconds)
        seconds(10)
        assertEquals(TimerPhase.FINISHED, timer.now().phase)
    }

    @Test
    fun aRepsDoseWaitsForSetDoneThenCountsTheRest() = runTest {
        val timer = SetTimerController(backgroundScope)
        timer.start(reps)
        runCurrent()

        assertEquals(SetTimerState(reps, set = 1, phase = TimerPhase.WORK, remainingSeconds = null), timer.now())
        seconds(30)
        assertEquals("reps never count down by themselves", SetTimerState(reps, set = 1, phase = TimerPhase.WORK, remainingSeconds = null), timer.now())

        timer.completeSet()
        runCurrent()
        assertEquals(SetTimerState(reps, set = 1, phase = TimerPhase.REST, remainingSeconds = 2), timer.now())
        seconds(2)
        assertEquals(SetTimerState(reps, set = 2, phase = TimerPhase.WORK, remainingSeconds = null), timer.now())

        timer.completeSet()
        runCurrent()
        assertEquals(TimerPhase.FINISHED, timer.now().phase)
    }

    @Test
    fun pauseFreezesTheCountdownAndResumeContinuesIt() = runTest {
        val timer = SetTimerController(backgroundScope)
        timer.start(timed)
        seconds(1)

        timer.pause()
        runCurrent()
        assertTrue(timer.now().paused)
        seconds(20)
        assertEquals(2, timer.now().remainingSeconds)
        assertEquals(TimerPhase.WORK, timer.now().phase)

        timer.resume()
        runCurrent()
        assertEquals(false, timer.now().paused)
        seconds(1)
        assertEquals(1, timer.now().remainingSeconds)
    }

    @Test
    fun skipRestStartsTheNextSetAtOnce() = runTest {
        val timer = SetTimerController(backgroundScope)
        timer.start(timed)
        seconds(3)
        assertEquals(TimerPhase.REST, timer.now().phase)

        timer.skipRest()
        runCurrent()
        assertEquals(SetTimerState(timed, set = 2, phase = TimerPhase.WORK, remainingSeconds = 3), timer.now())
        seconds(1)
        assertEquals(2, timer.now().remainingSeconds)
    }

    @Test
    fun finishEndsTheExerciseEarlyAndCloseClearsIt() = runTest {
        val timer = SetTimerController(backgroundScope)
        timer.start(timed)
        seconds(1)

        timer.finish()
        runCurrent()
        assertEquals(TimerPhase.FINISHED, timer.now().phase)
        seconds(10)
        assertEquals(TimerPhase.FINISHED, timer.now().phase)

        timer.close()
        assertNull(timer.state.value)
    }

    @Test
    fun aZeroSecondRestGoesStraightToTheNextSet() = runTest {
        val timer = SetTimerController(backgroundScope)
        timer.start(timed.copy(restSeconds = 0))
        seconds(3)
        assertEquals(SetTimerState(timed.copy(restSeconds = 0), set = 2, phase = TimerPhase.WORK, remainingSeconds = 3), timer.now())
    }

    @Test
    fun actionsThatDoNotApplyToThePhaseChangeNothing() {
        val work = SetTimerState.start(timed)
        assertEquals(work, work.skipRest())
        val finished = work.finish()
        assertEquals(finished, finished.completeSet())
        assertEquals(finished, finished.tick())
        assertEquals(finished, finished.pause())
    }

    @Test
    fun aTapThatChangesNothingDoesNotDelayTheNextTick() = runTest {
        val timer = SetTimerController(backgroundScope)
        timer.start(timed)
        runCurrent()
        advanceTimeBy(500)
        runCurrent()

        // Neither applies during an unpaused work phase.
        timer.skipRest()
        timer.resume()
        advanceTimeBy(500)
        runCurrent()
        assertEquals("the second that was already counting still ends on time", 2, timer.now().remainingSeconds)
    }

    @Test
    fun theSetNeverPassesThePlannedSets() = runTest {
        val timer = SetTimerController(backgroundScope)
        timer.start(timed)
        seconds(3 + 2 + 3)
        assertEquals(TimerPhase.FINISHED, timer.now().phase)
        assertEquals("the last set stays on screen", timed.sets, timer.now().set)

        timer.start(reps.copy(restSeconds = 0))
        repeat(reps.sets + 2) { timer.completeSet() }
        assertEquals(TimerPhase.FINISHED, timer.now().phase)
        assertEquals(reps.sets, timer.now().set)
    }
}
