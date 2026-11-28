package com.ayudaendo.app.domain.report

import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.domain.port.CheckInRepository
import com.ayudaendo.app.domain.port.MedicalReportRepository
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.app.domain.port.ScanImage
import com.ayudaendo.app.domain.port.TextRecognizer
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.report.ReportDay
import com.ayudaendo.shared.report.ReportRules
import com.ayudaendo.shared.report.ReportSummary
import com.ayudaendo.shared.scan.ScanResult
import com.ayudaendo.shared.scan.ScanRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** A saved scan (P9-S3). Only the recognized text is kept, never the photo. */
data class MedicalReport(
    val id: String,
    val title: String,
    val reportDate: LocalDate,
    val recognizedText: String,
    val createdAt: Instant,
)

/** What the gynecologist report lists for a saved report: its title and date, never its text (ADR-0008). */
data class ReportEntry(val title: String, val date: LocalDate)

fun MedicalReport.entry(): ReportEntry = ReportEntry(title, reportDate)

/** Everything the PDF shows (P9-S5): the shared summary, the saved reports' titles and dates, and the day it was made. */
data class ReportDocument(val summary: ReportSummary, val reports: List<ReportEntry>, val generatedOn: LocalDate)

enum class ReportInputError { NOT_LEGIBLE, TITLE_BLANK, DATE_MISSING, DATE_IN_FUTURE }

sealed interface SaveReportResult {
    data object Saved : SaveReportResult

    data class Invalid(val errors: Set<ReportInputError>) : SaveReportResult

    data object Failed : SaveReportResult
}

/**
 * Reads a photo on the device and applies the shared `isLegible` contract ([ScanRules], P9-S1). A photo that cannot be
 * read counts as illegible: nothing is guessed. A temporary photo is deleted afterwards, whatever happened.
 */
class ScanReportUseCase(private val recognizer: TextRecognizer, private val clock: Clock) {
    suspend operator fun invoke(image: ScanImage): ScanResult = try {
        ScanRules.evaluate(recognizer.recognize(image), LocalDate.now(clock).epochDay())
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // Never logged: the message could carry recognized text or a file name (PRIV-1).
        ILLEGIBLE
    } finally {
        recognizer.discard(image)
    }

    /** A capture the user cancelled is deleted too, unread. */
    fun discard(image: ScanImage) = recognizer.discard(image)

    private companion object {
        val ILLEGIBLE = ScanResult(isLegible = false, text = "", detectedDate = null)
    }
}

/**
 * Saves a legible scan with the title and date the user confirmed. The title is required, the date is the user's
 * choice (the detected one is only a suggestion) and cannot be after today. An illegible scan is never stored.
 */
class SaveMedicalReportUseCase(
    private val reports: MedicalReportRepository,
    private val clock: Clock,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    suspend operator fun invoke(scan: ScanResult, title: String, date: LocalDate?): SaveReportResult {
        val today = LocalDate.now(clock)
        val errors = buildSet {
            if (!scan.isLegible) add(ReportInputError.NOT_LEGIBLE)
            if (title.isBlank()) add(ReportInputError.TITLE_BLANK)
            when {
                date == null -> add(ReportInputError.DATE_MISSING)
                date.isAfter(today) -> add(ReportInputError.DATE_IN_FUTURE)
            }
        }
        if (errors.isNotEmpty() || date == null) return SaveReportResult.Invalid(errors)
        return try {
            reports.save(MedicalReport(newId(), title.trim(), date, scan.text, clock.instant()))
            SaveReportResult.Saved
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            SaveReportResult.Failed
        }
    }
}

/**
 * The shared report summary ([ReportRules], P9-S4) over [from]..[to], fed from the stored check-ins: each day keeps the
 * light stored with it, and it counts as an emergency day when triage redirected it ([SafetyStatus.EMERGENCY_REDIRECT]).
 * Emits `null` when [from] is after [to].
 */
class ObserveReportSummaryUseCase(private val checkIns: CheckInRepository, private val profiles: ProfileRepository) {
    operator fun invoke(from: LocalDate, to: LocalDate): Flow<ReportSummary?> =
        combine(profiles.observe(), checkIns.observeRange(from.minusDays(HISTORY_DAYS), to)) { profile, records ->
            ReportRules.summarize(
                from = from.epochDay(),
                to = to.epochDay(),
                lastPeriodStart = profile?.lastPeriodStart?.epochDay(),
                days = records.map { it.toReportDay() },
            )
        }

    companion object {
        /** Earlier days the summary reads: they only tell whether a bleeding day inside the period starts a period. */
        const val HISTORY_DAYS: Long = 365
    }
}

fun DailyCheckIn.toReportDay(): ReportDay = ReportDay(
    epochDay = date.epochDay(),
    checkIn = checkIn,
    trafficLight = trafficLight,
    emergency = safetyStatus == SafetyStatus.EMERGENCY_REDIRECT,
)

private fun LocalDate.epochDay(): Int = Math.toIntExact(toEpochDay())
