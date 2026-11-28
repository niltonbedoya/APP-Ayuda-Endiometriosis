package com.ayudaendo.shared.report

import com.ayudaendo.shared.cycle.CycleStats
import com.ayudaendo.shared.cycle.DatedCheckIn
import com.ayudaendo.shared.cycle.PeriodStarts
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.TrafficLight
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A stored check-in as the report reads it: the stored light and whether triage redirected to emergency. */
@Serializable
data class ReportDay(
    @SerialName("day") val epochDay: Int,
    @SerialName("checkin") val checkIn: CheckIn,
    @SerialName("traffic_light") val trafficLight: TrafficLight,
    @SerialName("emergency") val emergency: Boolean,
)

/** Seven days from [start]; the last week may be shorter. [meanPainTenths] is the mean VAS x 10, half up. */
@Serializable
data class PainWeek(
    @SerialName("start") val start: Int,
    @SerialName("days") val days: Int,
    @SerialName("mean_pain_tenths") val meanPainTenths: Int?,
    @SerialName("max_pain") val maxPain: Int?,
)

/** What the gynecologist report shows for [from]..[to] (P9-S4). It describes; it never interprets. */
@Serializable
data class ReportSummary(
    @SerialName("from") val from: Int,
    @SerialName("to") val to: Int,
    @SerialName("total_days") val totalDays: Int,
    @SerialName("checkin_days") val checkInDays: Int,
    @SerialName("adherence_percent") val adherencePercent: Int,
    @SerialName("red") val red: Int,
    @SerialName("yellow") val yellow: Int,
    @SerialName("green") val green: Int,
    @SerialName("period_starts") val periodStarts: List<Int>,
    @SerialName("cycle_lengths") val cycleLengths: List<Int>,
    @SerialName("pain_weeks") val painWeeks: List<PainWeek>,
    @SerialName("emergency_days") val emergencyDays: List<Int>,
)

/** The report summary, the same on both apps. Never throws. */
object ReportRules {
    const val RULES_VERSION: String = "1"

    /** The default period: the last 90 days, today included (about three cycles). */
    const val DEFAULT_DAYS: Int = 90

    private const val WEEK_DAYS = 7

    fun defaultFrom(today: Int): Int = today - DEFAULT_DAYS + 1

    /**
     * Summarizes [days] (any order, first entry per day wins) over [from]..[to]; `null` when [from] is after [to].
     * Days before [from] only help to tell whether a bleeding day inside the period starts a period. The profile's
     * [lastPeriodStart] counts as a start when it falls inside the period.
     */
    fun summarize(from: Int, to: Int, lastPeriodStart: Int?, days: List<ReportDay>): ReportSummary? {
        if (from > to) return null
        val known = days.distinctBy { it.epochDay }.filter { it.epochDay <= to }.sortedBy { it.epochDay }
        val inside = known.filter { it.epochDay >= from }
        val totalDays = to - from + 1
        val starts = PeriodStarts.resolve(
            explicit = listOfNotNull(lastPeriodStart?.takeIf { it <= to }),
            checkIns = known.map { DatedCheckIn(it.epochDay, it.checkIn) },
        ).filter { it in from..to }
        return ReportSummary(
            from = from,
            to = to,
            totalDays = totalDays,
            checkInDays = inside.size,
            adherencePercent = inside.size * 100 / totalDays,
            red = inside.count { it.trafficLight == TrafficLight.RED },
            yellow = inside.count { it.trafficLight == TrafficLight.YELLOW },
            green = inside.count { it.trafficLight == TrafficLight.GREEN },
            periodStarts = starts,
            cycleLengths = CycleStats.completeCycleLengths(starts),
            painWeeks = (from..to step WEEK_DAYS).map { start -> week(start, minOf(start + WEEK_DAYS - 1, to), inside) },
            emergencyDays = inside.filter { it.emergency }.map { it.epochDay },
        )
    }

    private fun week(start: Int, end: Int, inside: List<ReportDay>): PainWeek {
        val pains = inside.filter { it.epochDay in start..end }.map { it.checkIn.painScore }
        if (pains.isEmpty()) return PainWeek(start, 0, null, null)
        val n = pains.size
        // Mean x 10, rounded half up in integers: (2 * 10 * sum + n) / (2 * n).
        return PainWeek(start, n, (pains.sum() * 20 + n) / (2 * n), pains.max())
    }
}
