package com.ayudaendo.shared.reminder

/** When a reminder's alert fires: at its time, or 5, 10, 15, 30 or 60 minutes before it (S2). */
enum class AlertOffset(val minutesBefore: Int) {
    AT_TIME(0),
    MIN_5(5),
    MIN_10(10),
    MIN_15(15),
    MIN_30(30),
    MIN_60(60);

    companion object {
        /** The offset of [minutes] before the time, or null when it is not one of the six choices. */
        fun fromMinutes(minutes: Int): AlertOffset? = entries.firstOrNull { it.minutesBefore == minutes }
    }
}

/** Why a reminder cannot be saved. [ReminderRules.validate] reports them in this order. */
enum class ReminderError { NAME_REQUIRED, NAME_TOO_LONG, NO_TIMES, TIME_OUT_OF_RANGE, NO_DAYS, DAY_OUT_OF_RANGE }

/**
 * A personal reminder (S2), in local wall-clock time. [times] are minutes of the day (0..1439, 08:30 = 510) and
 * [days] ISO weekdays (1 = Monday .. 7 = Sunday). A reminder from [ReminderRules.validate] has a trimmed name and
 * deduplicated, sorted, in-range times and days; the schedule rules skip any out-of-range value of a stored one.
 */
data class Reminder(
    val id: String,
    val name: String,
    val times: List<Int>,
    val days: List<Int>,
    val alertOffset: AlertOffset,
)

/** The result of [ReminderRules.validate]: the [reminder] to save, or null and every [errors] entry. */
data class ReminderValidation(val reminder: Reminder?, val errors: List<ReminderError>) {
    val isValid: Boolean get() = reminder != null
}

/**
 * The reminder settings rules (S2), the same on both apps (golden vector `reminder_rules.json`). The name is user
 * content (S5): it is trimmed and its length is checked, and nothing else; it is never matched against any word list.
 * Never throws.
 */
object ReminderRules {
    const val RULES_VERSION: String = "1"

    const val NAME_MAX_LENGTH: Int = 60

    const val MINUTES_PER_DAY: Int = 1_440

    /** The name as it is saved: without leading or trailing whitespace. */
    fun normalizedName(raw: String): String = raw.trim()

    /**
     * The length the 60-character limit counts: Unicode code points, so an emoji counts once on both apps
     * (Swift `unicodeScalars.count`, Kotlin `codePointCount`). Apps limit the text field with this same count.
     */
    fun nameLength(name: String): Int {
        var count = 0
        var i = 0
        while (i < name.length) {
            val high = name[i]
            i += if (high.isHighSurrogate() && i + 1 < name.length && name[i + 1].isLowSurrogate()) 2 else 1
            count++
        }
        return count
    }

    /** The first name error, or null when the trimmed name is between 1 and [NAME_MAX_LENGTH] code points. */
    fun nameError(raw: String): ReminderError? {
        val name = normalizedName(raw)
        return when {
            name.isEmpty() -> ReminderError.NAME_REQUIRED
            nameLength(name) > NAME_MAX_LENGTH -> ReminderError.NAME_TOO_LONG
            else -> null
        }
    }

    /** The minutes of the day among [times], deduplicated and ascending; out-of-range values are dropped. */
    fun normalizedTimes(times: List<Int>): List<Int> = times.filter { it in 0 until MINUTES_PER_DAY }.distinct().sorted()

    /** The ISO weekdays among [days], deduplicated and ascending; out-of-range values are dropped. */
    fun normalizedDays(days: List<Int>): List<Int> = days.filter { it in 1..7 }.distinct().sorted()

    /** Checks a reminder the user is saving and returns it normalized, or every error found, in [ReminderError] order. */
    fun validate(id: String, name: String, times: List<Int>, days: List<Int>, alertOffset: AlertOffset): ReminderValidation {
        val errors = buildList {
            nameError(name)?.let(::add)
            if (times.isEmpty()) add(ReminderError.NO_TIMES)
            else if (times.any { it !in 0 until MINUTES_PER_DAY }) add(ReminderError.TIME_OUT_OF_RANGE)
            if (days.isEmpty()) add(ReminderError.NO_DAYS)
            else if (days.any { it !in 1..7 }) add(ReminderError.DAY_OUT_OF_RANGE)
        }
        if (errors.isNotEmpty()) return ReminderValidation(null, errors)
        return ReminderValidation(Reminder(id, normalizedName(name), normalizedTimes(times), normalizedDays(days), alertOffset), emptyList())
    }

    /** The ISO weekday of [epochDay]: 1 = Monday .. 7 = Sunday (1970-01-01 was a Thursday). */
    fun isoDayOfWeek(epochDay: Int): Int = (epochDay + 3).mod(7) + 1

    /** [minuteOfDay] as 24-hour `HH:mm`, the form the notification, the day list and the PDF show. */
    fun timeLabel(minuteOfDay: Int): String {
        val minute = minuteOfDay.mod(MINUTES_PER_DAY)
        return "${(minute / 60).toString().padStart(2, '0')}:${(minute % 60).toString().padStart(2, '0')}"
    }
}
