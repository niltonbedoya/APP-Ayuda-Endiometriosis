package com.ayudaendo.shared.report

/** Proleptic Gregorian dates as epoch days (1970-01-01 = 0), the day unit every shared rule uses. */
object CivilDate {
    private val DAYS_IN_MONTH = intArrayOf(31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)

    /** The epoch day of [year]-[month]-[day], or `null` when that day does not exist. */
    fun epochDay(year: Int, month: Int, day: Int): Int? {
        if (month !in 1..12 || day < 1 || day > daysIn(year, month)) return null
        // Days from civil (H. Hinnant): March-based years put the leap day at the end.
        val y = if (month <= 2) year - 1 else year
        val era = (if (y >= 0) y else y - 399) / 400
        val yearOfEra = y - era * 400
        val monthIndex = (month + 9) % 12
        val dayOfYear = (153 * monthIndex + 2) / 5 + day - 1
        val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
        return era * 146_097 + dayOfEra - 719_468
    }

    private fun daysIn(year: Int, month: Int): Int =
        if (month == 2 && isLeap(year)) 29 else DAYS_IN_MONTH[month - 1]

    private fun isLeap(year: Int): Boolean = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0
}
