package com.ayudaendo.shared.workout

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** P6-S5 set timer as a pure state machine: each [SetTimerState.tick] is one second. */
class SetTimerStateTest {
    private val timed = TimerPlan(exerciseId = "childs_pose", sets = 2, doseKind = DoseKind.TIME, amount = 3, restSeconds = 2)
    private val reps = TimerPlan(exerciseId = "glute_bridge", sets = 2, doseKind = DoseKind.REPS, amount = 12, restSeconds = 2)

    private fun SetTimerState.ticks(n: Int): SetTimerState = (1..n).fold(this) { state, _ -> state.tick() }

    @Test
    fun aTimerPlanRejectsImpossibleValues() {
        assertFailsWith<IllegalArgumentException> { timed.copy(sets = 0) }
        assertFailsWith<IllegalArgumentException> { timed.copy(amount = 0) }
        assertFailsWith<IllegalArgumentException> { timed.copy(restSeconds = -1) }
    }

    @Test
    fun aTimedDoseCountsWorkThenRestForEachSetAndEndsAfterTheLastSet() {
        val start = SetTimerState.start(timed)
        assertEquals(SetTimerState(timed, set = 1, phase = TimerPhase.WORK, remainingSeconds = 3), start)
        assertTrue(start.counting)
        assertEquals(2, start.ticks(1).remainingSeconds)
        assertEquals(SetTimerState(timed, set = 1, phase = TimerPhase.REST, remainingSeconds = 2), start.ticks(3))
        assertEquals(SetTimerState(timed, set = 2, phase = TimerPhase.WORK, remainingSeconds = 3), start.ticks(5))
        val finished = start.ticks(8)
        // No rest after the last set: the exercise is done.
        assertEquals(TimerPhase.FINISHED, finished.phase)
        assertNull(finished.remainingSeconds)
        assertFalse(finished.counting)
        assertEquals(finished, finished.ticks(10))
    }

    @Test
    fun aRepsDoseWaitsForSetDoneThenCountsTheRest() {
        val start = SetTimerState.start(reps)
        assertEquals(SetTimerState(reps, set = 1, phase = TimerPhase.WORK, remainingSeconds = null), start)
        assertFalse(start.counting)
        assertEquals(start, start.ticks(30), "reps never count down by themselves")

        val rest = start.completeSet()
        assertEquals(SetTimerState(reps, set = 1, phase = TimerPhase.REST, remainingSeconds = 2), rest)
        assertEquals(SetTimerState(reps, set = 2, phase = TimerPhase.WORK, remainingSeconds = null), rest.ticks(2))
        assertEquals(TimerPhase.FINISHED, rest.ticks(2).completeSet().phase)
    }

    @Test
    fun pauseFreezesTheCountdownAndResumeContinuesIt() {
        val paused = SetTimerState.start(timed).tick().pause()
        assertTrue(paused.paused)
        assertFalse(paused.counting)
        assertEquals(paused, paused.ticks(20))

        val resumed = paused.resume()
        assertFalse(resumed.paused)
        assertEquals(1, resumed.tick().remainingSeconds)
    }

    @Test
    fun aPauseCarriesIntoTheNextSet() {
        val pausedInRest = SetTimerState.start(timed).ticks(3).pause()
        assertEquals(SetTimerState(timed, set = 2, phase = TimerPhase.WORK, remainingSeconds = 3, paused = true), pausedInRest.skipRest())
    }

    @Test
    fun skipRestStartsTheNextSetAtOnce() {
        val rest = SetTimerState.start(timed).ticks(3)
        assertEquals(TimerPhase.REST, rest.phase)
        assertEquals(SetTimerState(timed, set = 2, phase = TimerPhase.WORK, remainingSeconds = 3), rest.skipRest())
    }

    @Test
    fun finishEndsTheExerciseEarly() {
        val finished = SetTimerState.start(timed).tick().finish()
        assertEquals(SetTimerState(timed, set = 1, phase = TimerPhase.FINISHED, remainingSeconds = null), finished)
    }

    @Test
    fun aZeroSecondRestGoesStraightToTheNextSet() {
        val plan = timed.copy(restSeconds = 0)
        assertEquals(SetTimerState(plan, set = 2, phase = TimerPhase.WORK, remainingSeconds = 3), SetTimerState.start(plan).ticks(3))
    }

    @Test
    fun actionsThatDoNotApplyToThePhaseChangeNothing() {
        val work = SetTimerState.start(timed)
        assertEquals(work, work.skipRest())
        assertEquals(work, work.resume())
        val finished = work.finish()
        assertEquals(finished, finished.completeSet())
        assertEquals(finished, finished.tick())
        assertEquals(finished, finished.pause())
        assertEquals(finished, finished.skipRest())
    }

    @Test
    fun theSetNeverPassesThePlannedSets() {
        val timedDone = SetTimerState.start(timed).ticks(3 + 2 + 3)
        assertEquals(TimerPhase.FINISHED, timedDone.phase)
        assertEquals(timed.sets, timedDone.set, "the last set stays on screen")

        val repsDone = (1..reps.sets + 2).fold(SetTimerState.start(reps.copy(restSeconds = 0))) { state, _ -> state.completeSet() }
        assertEquals(TimerPhase.FINISHED, repsDone.phase)
        assertEquals(reps.sets, repsDone.set)
    }

    @Test
    fun orNullBuildsValidPlansAndRejectsImpossibleOnesWithoutThrowing() {
        assertEquals(timed, TimerPlan.orNull("childs_pose", 2, DoseKind.TIME, 3, 2))
        assertNull(TimerPlan.orNull("childs_pose", 0, DoseKind.TIME, 3, 2))
        assertNull(TimerPlan.orNull("childs_pose", 2, DoseKind.TIME, 0, 2))
        assertNull(TimerPlan.orNull("childs_pose", 2, DoseKind.TIME, 3, -1))
    }
}
