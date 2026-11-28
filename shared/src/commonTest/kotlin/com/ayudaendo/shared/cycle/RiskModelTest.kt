package com.ayudaendo.shared.cycle

import com.ayudaendo.shared.model.CyclePhase
import com.ayudaendo.shared.model.RiskIntensity
import com.ayudaendo.shared.model.RiskWindow
import kotlin.test.Test
import kotlin.test.assertEquals

/** cycle-engine-v1 §5 and §7. */
class RiskModelTest {
    @Test
    fun priorIsHighestOnMenstrualDaysThenTheLastThreeLutealDays() {
        val prior = (1..32).associateWith { RiskModel.prior(it, cycleLength = 28, periodLength = 5) }
        assertEquals(600, prior[1]); assertEquals(600, prior[5])
        assertEquals(200, prior[6]); assertEquals(200, prior[25])
        assertEquals(500, prior[26]); assertEquals(500, prior[28])
        assertEquals(500, prior[32]) // overdue days stay premenstrual
    }

    @Test
    fun noSamplesMeansPriorOnly() {
        assertEquals(600, RiskModel.score(prior = 600, samples = SampleStats.NONE))
    }

    @Test
    fun personalWeightIsOneQuarterPerCycleUpToThree() {
        // Three samples of pain 8 that are all RED: personal = (50·24 + 500·3) / 3 = 900.
        fun withCycles(cycles: Int) = RiskModel.score(prior = 200, samples = SampleStats(count = 3, painSum = 24, redCount = 3, cycles = cycles))
        assertEquals(375, withCycles(1)) // (1·2700 + 3·200·3) / 12
        assertEquals(550, withCycles(2)) // (2·2700 + 2·200·3) / 12
        assertEquals(725, withCycles(3)) // (3·2700 + 1·200·3) / 12
        assertEquals(725, withCycles(5))
    }

    @Test
    fun scoreIsFlooredOnce() {
        // (1·(50·1) + 3·200·3) / 12 = 1850 / 12 = 154.17
        assertEquals(154, RiskModel.score(prior = 200, samples = SampleStats(count = 3, painSum = 1, redCount = 0, cycles = 1)))
    }

    @Test
    fun intensityThresholds() {
        assertEquals(RiskIntensity.LOW, RiskModel.intensityOf(349))
        assertEquals(RiskIntensity.MEDIUM, RiskModel.intensityOf(350))
        assertEquals(RiskIntensity.MEDIUM, RiskModel.intensityOf(549))
        assertEquals(RiskIntensity.HIGH, RiskModel.intensityOf(550))
    }

    private fun days(vararg scores: Int): List<DayProjection> = scores.mapIndexed { i, score ->
        DayProjection(offset = i + 1, epochDay = 20_455 + i, cycleDay = i + 1, phase = CyclePhase.FOLLICULAR, riskScore = score, riskIntensity = RiskModel.intensityOf(score))
    }

    @Test
    fun windowIsTheFirstRunOfTheMaximumIntensity() {
        val horizon = days(200, 400, 600, 560, 200, 700, 700, 200, 200, 200, 200, 200, 200, 200)
        assertEquals(RiskWindow(3, 4, RiskIntensity.HIGH), RiskModel.window(horizon))
    }

    @Test
    fun windowOfMediumIgnoresScoreDifferencesWithinTheIntensity() {
        val horizon = days(200, 360, 500, 200, 540, 540, 200, 200, 200, 200, 200, 200, 200, 200)
        assertEquals(RiskWindow(2, 3, RiskIntensity.MEDIUM), RiskModel.window(horizon))
    }

    @Test
    fun allLowWindowIsTheFirstRunOfTheHighestScore() {
        val horizon = days(50, 150, 150, 100, 150, 50, 50, 50, 50, 50, 50, 50, 50, 50)
        assertEquals(RiskWindow(2, 3, RiskIntensity.LOW), RiskModel.window(horizon))
    }

    @Test
    fun windowMayCoverTheWholeHorizon() {
        assertEquals(RiskWindow(1, 14, RiskIntensity.LOW), RiskModel.window(days(*IntArray(14) { 200 })))
    }
}
