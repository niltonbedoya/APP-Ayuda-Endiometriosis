package com.ayudaendo.shared.cycle

import com.ayudaendo.shared.model.BiologicalState
import com.ayudaendo.shared.model.RiskIntensity
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.checkin.TrafficLightClassifier

/**
 * Deterministic on-device cycle forecast (`docs/architecture/cycle-engine-v1.md`).
 * A self-tracking aid built from the user's own history: it projects, it never diagnoses.
 */
object CycleEngine {
    const val HORIZON_DAYS = 14

    /** `null` when no period start on or before today is known: the app asks for one instead of guessing. */
    fun forecast(input: CycleInput): CycleForecast? {
        val today = input.today
        val checkIns = input.checkIns.filter { it.epochDay <= today }
        val starts = PeriodStarts.resolve(input.periodStarts.filter { it <= today }, checkIns)
        val cycleStart = starts.lastOrNull() ?: return null

        val lengths = CycleStats.completeCycleLengths(starts)
        val length = CycleStats.estimatedLength(lengths, input.profile.averageCycleLength)
        val periodLength = input.profile.periodLength
        val cycleDay = today - cycleStart + 1
        val overdueDays = maxOf(0, cycleDay - length)
        val history = History(starts, checkIns)

        val days = (0..HORIZON_DAYS).map { offset ->
            val day = if (overdueDays > 0) cycleDay + offset else (cycleDay + offset - 1) % length + 1
            val score = RiskModel.score(RiskModel.prior(day, length, periodLength), history.samplesAround(day))
            DayProjection(
                offset = offset,
                epochDay = today + offset,
                cycleDay = day,
                phase = CycleStats.phaseOf(day, length, periodLength),
                riskScore = score,
                riskIntensity = RiskModel.intensityOf(score),
            )
        }
        val todayProjection = days.first()
        val horizon = days.drop(1)
        val observed = checkIns.firstOrNull { it.epochDay == today }?.let { TrafficLightClassifier.classify(it.checkIn) }

        return CycleForecast(
            state = BiologicalState(
                currentPhase = todayProjection.phase,
                trafficLightStatus = observed ?: projectedLight(todayProjection.riskIntensity),
                cycleDay = cycleDay,
                confidenceScore = CycleStats.confidence(lengths, overdueDays),
                projectedRiskWindow = RiskModel.window(horizon),
            ),
            trafficLightObserved = observed != null,
            estimatedCycleLength = length,
            completeCycles = lengths.size,
            cycleStart = cycleStart,
            isOverdue = overdueDays > 0,
            periodStarts = starts,
            today = todayProjection,
            projection = horizon,
        )
    }

    private fun projectedLight(intensity: RiskIntensity): TrafficLight = when (intensity) {
        RiskIntensity.HIGH -> TrafficLight.RED
        RiskIntensity.MEDIUM -> TrafficLight.YELLOW
        RiskIntensity.LOW -> TrafficLight.GREEN
    }

    /** Check-ins placed on the cycle they belong to (cycle-engine-v1 §5, personal history). */
    private class History(starts: List<Int>, checkIns: List<DatedCheckIn>) {
        private class Entry(val cycleStart: Int, val cycleDay: Int, val pain: Int, val red: Boolean)

        private val entries: List<Entry> = checkIns.mapNotNull { dated ->
            val start = starts.lastOrNull { it <= dated.epochDay } ?: return@mapNotNull null
            Entry(
                cycleStart = start,
                cycleDay = dated.epochDay - start + 1,
                pain = dated.checkIn.painScore,
                red = TrafficLightClassifier.classify(dated.checkIn) == TrafficLight.RED,
            )
        }

        fun samplesAround(cycleDay: Int): SampleStats {
            val samples = entries.filter { it.cycleDay in cycleDay - 1..cycleDay + 1 }
            return SampleStats(
                count = samples.size,
                painSum = samples.sumOf { it.pain },
                redCount = samples.count { it.red },
                cycles = samples.map { it.cycleStart }.distinct().size,
            )
        }
    }
}
