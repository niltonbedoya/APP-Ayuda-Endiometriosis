package com.ayudaendo.shared.vectors

import com.ayudaendo.shared.export.CivilDate
import com.ayudaendo.shared.reminder.AlertOffset
import com.ayudaendo.shared.reminder.Reminder
import com.ayudaendo.shared.reminder.ReminderExportRules
import com.ayudaendo.shared.reminder.ReminderLanguage
import com.ayudaendo.shared.reminder.ReminderLog
import com.ayudaendo.shared.reminder.ReminderLogEntry
import com.ayudaendo.shared.reminder.ReminderRules
import com.ayudaendo.shared.reminder.ReminderSchedule
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Runs `shared/contracts/vectors/reminder_rules.json` (S2-S5), the cross-language vector of the personal reminders.
 * The iOS tests run the same file. The directory comes from the `vectorsDir` system property.
 */
class ReminderVectorTest {
    private val file: ReminderVectorFile by lazy {
        val dir = System.getProperty("vectorsDir") ?: fail("System property 'vectorsDir' is not set")
        val vector = File(dir, "reminder_rules.json")
        assertTrue(vector.isFile, "Missing vector file ${vector.absolutePath}")
        Json { ignoreUnknownKeys = false }.decodeFromString(ReminderVectorFile.serializer(), vector.readText(Charsets.UTF_8))
    }

    private fun moment(day: Int, minute: Int) = "${CivilDate.isoDate(day)} ${ReminderRules.timeLabel(minute)}"

    /** Evaluates every case, then fails once listing every mismatching case by name. */
    private fun <C> runAll(section: String, cases: List<C>, name: (C) -> String, check: (C) -> Pair<Any?, Any?>) {
        assertTrue(cases.isNotEmpty(), "reminder_rules.json#$section has no cases")
        val failures = cases.mapNotNull { case ->
            val (expected, actual) = runCatching { check(case) }.getOrElse { return@mapNotNull "${name(case)}: threw $it" }
            if (expected == actual) null else "${name(case)}: expected <$expected> but was <$actual>"
        }
        println("reminder_rules.json#$section: ${cases.size} cases executed, ${failures.size} failed")
        assertTrue(failures.isEmpty(), "reminder_rules.json#$section failures:\n" + failures.joinToString("\n"))
    }

    @Test
    fun constantsMatchTheVector() {
        assertEquals(ReminderRules.RULES_VERSION, file.rulesVersion)
        assertEquals(ReminderRules.NAME_MAX_LENGTH, file.nameMaxLength)
        assertEquals(ReminderSchedule.IOS_PENDING_LIMIT, file.iosPendingLimit)
        assertEquals(ReminderExportRules.DEFAULT_DAYS, file.exportDefaultDays)
        assertEquals(AlertOffset.entries.associate { it.name to it.minutesBefore }, file.alertOffsets)
        assertEquals(ReminderExportRules.COLUMNS, file.exportColumns)
        assertEquals(ReminderLanguage.FORBIDDEN_TERMS, file.forbiddenTerms)
    }

    @Test
    fun validationCases() = runAll("validation_cases", file.validationCases, { it.name }) { case ->
        val result = ReminderRules.validate("r1", case.input.name, case.input.times, case.input.days, AlertOffset.valueOf(case.input.alertOffset))
        (case.expectedErrors to case.expected?.toReminder()) to (result.errors.map { it.name } to result.reminder)
    }

    @Test
    fun occurrenceCases() = runAll("occurrence_cases", file.occurrenceCases, { it.name }) { case ->
        case.expected to ReminderSchedule.occurrences(case.reminder.toReminder(), case.day).map {
            OccurrenceRow(it.key, moment(it.epochDay, it.minuteOfDay), moment(it.alertEpochDay, it.alertMinuteOfDay))
        }
    }

    @Test
    fun nextAlertsCases() = runAll("next_alerts_cases", file.nextAlertsCases, { it.name }) { case ->
        val next = ReminderSchedule.nextAlerts(case.reminders.map { it.toReminder() }, case.fromDay, case.fromMinute, case.limit)
        case.expected to next.map { "${it.reminderId}|${moment(it.epochDay, it.minuteOfDay)}|${moment(it.alertEpochDay, it.alertMinuteOfDay)}" }
    }

    @Test
    fun undoCases() = runAll("undo_cases", file.undoCases, { it.name }) { case ->
        case.expected to ReminderLog.canUndo(ReminderLogEntry("a", "Agua", case.scheduledDay, 480, case.scheduledDay, 480), case.today)
    }

    @Test
    fun markCases() = runAll("mark_cases", file.markCases, { it.name }) { case ->
        val occurrence = ReminderSchedule.occurrences(case.reminder.toReminder(), case.day).first()
        val log = case.marks.fold(emptyList<ReminderLogEntry>()) { log, (day, minute) -> ReminderLog.mark(log, occurrence, day, minute) }
        case.expected.map { it.toEntry() } to log
    }

    @Test
    fun exportCases() = runAll("export_cases", file.exportCases, { it.name }) { case ->
        val rows = ReminderExportRules.rows(case.from, case.to, case.entries.map { it.toEntry() })
        (case.expectedDefaultFrom to case.expectedRows) to (ReminderExportRules.defaultFrom(case.today) to rows.map(ReminderExportRules::cells))
    }

    @Test
    fun languageCases() = runAll("language_cases", file.languageCases, { it.text }) { case ->
        case.expected to ReminderLanguage.forbiddenTermsIn(case.text)
    }
}

@Serializable
private data class ReminderVectorFile(
    @SerialName("rules_version") val rulesVersion: String,
    val notes: String,
    @SerialName("name_max_length") val nameMaxLength: Int,
    @SerialName("ios_pending_limit") val iosPendingLimit: Int,
    @SerialName("export_default_days") val exportDefaultDays: Int,
    @SerialName("alert_offsets") val alertOffsets: Map<String, Int>,
    @SerialName("export_columns") val exportColumns: List<String>,
    @SerialName("forbidden_terms") val forbiddenTerms: List<String>,
    @SerialName("validation_cases") val validationCases: List<ValidationCase>,
    @SerialName("occurrence_cases") val occurrenceCases: List<OccurrenceCase>,
    @SerialName("next_alerts_cases") val nextAlertsCases: List<NextAlertsCase>,
    @SerialName("undo_cases") val undoCases: List<UndoCase>,
    @SerialName("mark_cases") val markCases: List<MarkCase>,
    @SerialName("export_cases") val exportCases: List<ReminderExportCase>,
    @SerialName("language_cases") val languageCases: List<LanguageCase>,
)

@Serializable
private data class ReminderJson(
    val id: String,
    val name: String,
    val times: List<Int>,
    val days: List<Int>,
    @SerialName("alert_offset") val alertOffset: String,
) {
    fun toReminder() = Reminder(id, name, times, days, AlertOffset.valueOf(alertOffset))
}

@Serializable
private data class ValidationInput(
    val name: String,
    val times: List<Int>,
    val days: List<Int>,
    @SerialName("alert_offset") val alertOffset: String,
)

@Serializable
private data class ValidationCase(
    val name: String,
    val input: ValidationInput,
    @SerialName("expected_errors") val expectedErrors: List<String>,
    val expected: ReminderJson?,
)

@Serializable
private data class OccurrenceRow(val key: String, val scheduled: String, val alert: String)

@Serializable
private data class OccurrenceCase(val name: String, val reminder: ReminderJson, val day: Int, val expected: List<OccurrenceRow>)

@Serializable
private data class NextAlertsCase(
    val name: String,
    val reminders: List<ReminderJson>,
    @SerialName("from_day") val fromDay: Int,
    @SerialName("from_minute") val fromMinute: Int,
    val limit: Int,
    val expected: List<String>,
)

@Serializable
private data class UndoCase(
    val name: String,
    @SerialName("scheduled_day") val scheduledDay: Int,
    val today: Int,
    val expected: Boolean,
)

@Serializable
private data class EntryJson(
    @SerialName("reminder_id") val reminderId: String,
    val name: String,
    @SerialName("scheduled_day") val scheduledDay: Int,
    @SerialName("scheduled_minute") val scheduledMinute: Int,
    @SerialName("marked_day") val markedDay: Int,
    @SerialName("marked_minute") val markedMinute: Int,
) {
    fun toEntry() = ReminderLogEntry(reminderId, name, scheduledDay, scheduledMinute, markedDay, markedMinute)
}

@Serializable
private data class MarkCase(
    val name: String,
    val reminder: ReminderJson,
    val day: Int,
    val marks: List<List<Int>>,
    val expected: List<EntryJson>,
)

@Serializable
private data class ReminderExportCase(
    val name: String,
    val today: Int,
    @SerialName("expected_default_from") val expectedDefaultFrom: Int,
    val from: Int,
    val to: Int,
    val entries: List<EntryJson>,
    @SerialName("expected_rows") val expectedRows: List<List<String>>,
)

@Serializable
private data class LanguageCase(val text: String, val expected: List<String>)
