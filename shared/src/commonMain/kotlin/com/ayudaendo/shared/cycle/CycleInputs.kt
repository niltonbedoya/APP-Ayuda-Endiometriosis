package com.ayudaendo.shared.cycle

/** Maps a stored profile and stored check-ins to the engine input, the same way on both apps. */
object CycleInputs {
    /** Days of history, today included, the apps read for the engine (about six cycles). */
    const val LOOKBACK_DAYS: Int = 180

    /**
     * The engine rejects lengths outside its ranges, so stored values are clamped: a stored profile must never crash
     * Home. Storage keys check-ins by day; the first entry per day wins, so the engine's uniqueness check never
     * throws. Never throws.
     */
    fun fromProfile(today: Int, lastPeriodStart: Int, cycleLength: Int, periodLength: Int, checkIns: List<DatedCheckIn>): CycleInput =
        CycleInput(
            today = today,
            profile = CycleProfile(
                averageCycleLength = cycleLength.coerceIn(CycleProfile.CYCLE_LENGTH_RANGE),
                periodLength = periodLength.coerceIn(CycleProfile.PERIOD_LENGTH_RANGE),
            ),
            periodStarts = listOf(lastPeriodStart),
            checkIns = checkIns.distinctBy { it.epochDay },
        )

    /** [CycleEngine.forecast] of [fromProfile]; `null` without a period start on or before [today]. */
    fun forecast(today: Int, lastPeriodStart: Int, cycleLength: Int, periodLength: Int, checkIns: List<DatedCheckIn>): CycleForecast? =
        CycleEngine.forecast(fromProfile(today, lastPeriodStart, cycleLength, periodLength, checkIns))
}
