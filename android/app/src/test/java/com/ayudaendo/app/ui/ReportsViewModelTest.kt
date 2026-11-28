package com.ayudaendo.app.ui

import app.cash.turbine.test
import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.domain.port.ScanImage
import com.ayudaendo.app.domain.report.MedicalReport
import com.ayudaendo.app.domain.report.ObserveReportSummaryUseCase
import com.ayudaendo.app.domain.report.ReportDocument
import com.ayudaendo.app.domain.report.ReportEntry
import com.ayudaendo.app.domain.report.ReportInputError
import com.ayudaendo.app.domain.report.SaveMedicalReportUseCase
import com.ayudaendo.app.domain.report.ScanReportUseCase
import com.ayudaendo.app.fakes.FakeCheckInRepository
import com.ayudaendo.app.fakes.FakeMedicalReportRepository
import com.ayudaendo.app.fakes.FakeProfileRepository
import com.ayudaendo.app.fakes.FakeReportExporter
import com.ayudaendo.app.fakes.FakeTextRecognizer
import com.ayudaendo.app.fakes.ILLEGIBLE_LINES
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.fakes.fixedClock
import com.ayudaendo.app.fakes.sampleProfile
import com.ayudaendo.app.ui.screens.reports.GynecologistReportEvent
import com.ayudaendo.app.ui.screens.reports.GynecologistReportViewModel
import com.ayudaendo.app.ui.screens.reports.ReportsViewModel
import com.ayudaendo.app.ui.screens.reports.ScanEvent
import com.ayudaendo.app.ui.screens.reports.ScanReportViewModel
import com.ayudaendo.app.ui.screens.reports.ScanStep
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.report.ReportDay
import com.ayudaendo.shared.report.ReportRules
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

private val CAPTURE = ScanImage("content://com.ayudaendo.app.fileprovider/scans/capture.jpg", temporary = true)
private val PICKED = ScanImage("content://media/picker/0/42", temporary = false)

class ScanReportViewModelTest : MainDispatcherTest() {
    private val recognizer = FakeTextRecognizer()
    private val reports = FakeMedicalReportRepository()
    private val clock = fixedClock()

    private fun viewModel() = ScanReportViewModel(
        scan = ScanReportUseCase(recognizer, clock),
        save = SaveMedicalReportUseCase(reports, clock, newId = { "report-1" }),
        clock = clock,
    )

    @Test
    fun anIllegibleScanStoresNothingAsksForAClearerPhotoAndOffersARetry() = runTest {
        recognizer.lines = ILLEGIBLE_LINES
        val vm = viewModel()

        vm.onImage(CAPTURE)

        assertEquals(ScanStep.ILLEGIBLE, vm.state.value.step)
        assertEquals("", vm.state.value.text)
        assertNull(vm.state.value.date)
        vm.save()
        assertEquals(emptyList<MedicalReport>(), reports.reports.value)
        // The photo is not kept, whatever the result.
        assertEquals(listOf(CAPTURE), recognizer.discarded)

        vm.retry()
        assertEquals(ScanStep.CHOOSE, vm.state.value.step)
    }

    @Test
    fun aPhotoThatCannotBeReadIsTreatedAsIllegibleAndStillDiscarded() = runTest {
        recognizer.failure = IllegalStateException("decoder failed")
        val vm = viewModel()

        vm.onImage(CAPTURE)

        assertEquals(ScanStep.ILLEGIBLE, vm.state.value.step)
        assertEquals(listOf(CAPTURE), recognizer.discarded)
        assertEquals(emptyList<MedicalReport>(), reports.reports.value)
    }

    @Test
    fun aLegibleScanShowsThePreviewWithTheSuggestedDateAndSavesTheConfirmedOne() = runTest {
        val vm = viewModel()

        vm.onImage(PICKED)

        val review = vm.state.value
        assertEquals(ScanStep.REVIEW, review.step)
        assertTrue(review.text.startsWith("Hospital Sintético · Servicio de Ginecología\nFecha: 12/03/2026"))
        assertEquals(LocalDate.of(2026, 3, 12), review.date)
        // Nothing is saved until the user confirms.
        assertEquals(emptyList<MedicalReport>(), reports.reports.value)

        vm.events.test {
            vm.setTitle("  Ecografía de control  ")
            vm.setDate(LocalDate.of(2026, 3, 13))
            vm.save()
            assertEquals(ScanEvent.Saved, awaitItem())
        }
        assertEquals(
            listOf(MedicalReport("report-1", "Ecografía de control", LocalDate.of(2026, 3, 13), review.text, clock.instant())),
            reports.reports.value,
        )
        // A picked photo belongs to the user: it is never deleted.
        assertEquals(listOf(PICKED), recognizer.discarded)
    }

    @Test
    fun aBlankTitleBlocksSaving() = runTest {
        val vm = viewModel()
        vm.onImage(PICKED)

        vm.setTitle("   ")
        vm.save()

        assertEquals(setOf(ReportInputError.TITLE_BLANK), vm.state.value.errors)
        assertEquals(ScanStep.REVIEW, vm.state.value.step)
        assertEquals(emptyList<MedicalReport>(), reports.reports.value)
    }

    @Test
    fun aPastedTitleWithLineBreaksIsStoredAsOneLine() = runTest {
        val vm = viewModel()
        vm.onImage(PICKED)

        vm.setTitle("Ecografía\nde control\t2026\r\n")

        // P10-S2: ReportTitle.input turns every control character into a space while the user types.
        assertEquals("Ecografía de control 2026  ", vm.state.value.title)
        vm.events.test {
            vm.save()
            assertEquals(ScanEvent.Saved, awaitItem())
        }
        // Saving still trims the ends.
        assertEquals(listOf("Ecografía de control 2026"), reports.reports.value.map { it.title })
    }

    @Test
    fun aTitleLongerThan120CharactersIsCutAt120() = runTest {
        val vm = viewModel()
        vm.onImage(PICKED)

        vm.setTitle("a".repeat(200))

        assertEquals("a".repeat(120), vm.state.value.title)
        assertEquals(emptySet<ReportInputError>(), vm.state.value.errors)
        vm.events.test {
            vm.save()
            assertEquals(ScanEvent.Saved, awaitItem())
        }
        assertEquals(listOf("a".repeat(120)), reports.reports.value.map { it.title })
    }

    @Test
    fun aTitleOfOnlyControlCharactersClearsTheBlankErrorButStillBlocksSaving() = runTest {
        val vm = viewModel()
        vm.onImage(PICKED)
        vm.setTitle("   ")
        vm.save()
        assertEquals(setOf(ReportInputError.TITLE_BLANK), vm.state.value.errors)

        vm.setTitle("\n\t")

        assertEquals("  ", vm.state.value.title)
        assertEquals(emptySet<ReportInputError>(), vm.state.value.errors)
        vm.save()
        assertEquals(setOf(ReportInputError.TITLE_BLANK), vm.state.value.errors)
        assertEquals(ScanStep.REVIEW, vm.state.value.step)
        assertEquals(emptyList<MedicalReport>(), reports.reports.value)
    }

    @Test
    fun aFutureDateIsRejected() = runTest {
        val vm = viewModel()
        vm.onImage(PICKED)

        vm.setTitle("Analítica")
        vm.setDate(TODAY.plusDays(1))
        vm.save()

        assertEquals(setOf(ReportInputError.DATE_IN_FUTURE), vm.state.value.errors)
        assertEquals(emptyList<MedicalReport>(), reports.reports.value)
    }

    @Test
    fun withoutADateInTheTextNothingIsGuessedAndTheUserMustChooseOne() = runTest {
        recognizer.lines = listOf(com.ayudaendo.shared.scan.RecognizedLine("Informe sintético de consulta ginecológica sin fecha impresa", 0.9))
        val vm = viewModel()
        vm.onImage(PICKED)

        assertEquals(ScanStep.REVIEW, vm.state.value.step)
        assertNull(vm.state.value.date)
        vm.setTitle("Consulta")
        vm.save()

        assertEquals(setOf(ReportInputError.DATE_MISSING), vm.state.value.errors)
        assertEquals(emptyList<MedicalReport>(), reports.reports.value)
    }

    @Test
    fun aCancelledCaptureIsDeletedUnreadAndNothingChanges() = runTest {
        val vm = viewModel()

        vm.onCaptureCancelled(CAPTURE)

        assertEquals(listOf(CAPTURE), recognizer.discarded)
        assertEquals(emptyList<ScanImage>(), recognizer.read)
        assertEquals(ScanStep.CHOOSE, vm.state.value.step)
    }

    @Test
    fun aFailedSaveKeepsTheReviewAndSaysSo() = runTest {
        reports.failOnSave = true
        val vm = viewModel()
        vm.onImage(PICKED)

        vm.setTitle("Analítica")
        vm.save()

        assertTrue(vm.state.value.saveFailed)
        assertEquals(ScanStep.REVIEW, vm.state.value.step)
    }
}

class ReportsViewModelTest : MainDispatcherTest() {
    private val reports = FakeMedicalReportRepository()

    @Test
    fun listsTheSavedReportsNewestFirstAndDeletesOne() = runTest {
        val old = MedicalReport("a", "Analítica", TODAY.minusDays(30), "texto a", Instant.EPOCH)
        val recent = MedicalReport("b", "Ecografía", TODAY.minusDays(1), "texto b", Instant.EPOCH)
        reports.save(old)
        reports.save(recent)
        val vm = ReportsViewModel(reports)

        assertFalse(vm.state.value.loading)
        assertEquals(listOf(recent, old), vm.state.value.reports)

        vm.delete("b")
        assertEquals(listOf(old), vm.state.value.reports)
    }

    @Test
    fun aFailedDeleteKeepsTheReportAndSaysSo() = runTest {
        reports.save(MedicalReport("a", "Analítica", TODAY, "texto", Instant.EPOCH))
        reports.failOnDelete = true
        val vm = ReportsViewModel(reports)

        vm.delete("a")

        assertTrue(vm.state.value.deleteFailed)
        assertEquals(1, vm.state.value.reports.size)
    }
}

class GynecologistReportViewModelTest : MainDispatcherTest() {
    private val checkIns = FakeCheckInRepository()
    private val profiles = FakeProfileRepository(sampleProfile(lastPeriodStart = TODAY.minusDays(60)))
    private val reports = FakeMedicalReportRepository()
    private val exporter = FakeReportExporter()
    private val clock = fixedClock()

    private fun viewModel() = GynecologistReportViewModel(ObserveReportSummaryUseCase(checkIns, profiles), reports, exporter, clock)

    private fun stored(date: LocalDate, pain: Int, light: TrafficLight, status: SafetyStatus) = DailyCheckIn(
        date = date,
        checkIn = CheckIn(pain, null, 3, 0, BleedingLevel.NONE, emptySet()),
        note = null,
        trafficLight = light,
        safetyStatus = status,
        emergencyReasons = if (status == SafetyStatus.EMERGENCY_REDIRECT) listOf(EmergencyReason.SUDDEN_SEVERE_PAIN) else emptyList(),
    )

    @Test
    fun theDefaultPeriodIsTheLast90DaysBuiltFromTheStoredLightAndSafetyStatus() = runTest {
        // The stored light is what counts: a pain of 2 stored as YELLOW stays YELLOW (it is never recomputed).
        val days = listOf(
            stored(TODAY.minusDays(3), pain = 10, light = TrafficLight.RED, status = SafetyStatus.EMERGENCY_REDIRECT),
            stored(TODAY.minusDays(2), pain = 2, light = TrafficLight.YELLOW, status = SafetyStatus.SAFE),
            stored(TODAY.minusDays(1), pain = 1, light = TrafficLight.GREEN, status = SafetyStatus.SAFE),
            // Outside the period: read only as history.
            stored(TODAY.minusDays(120), pain = 6, light = TrafficLight.RED, status = SafetyStatus.SAFE),
        )
        days.forEach { checkIns.save(it) }
        val vm = viewModel()

        val state = vm.state.value
        assertEquals(TODAY.minusDays(89), state.from)
        assertEquals(TODAY, state.to)
        val expected = ReportRules.summarize(
            from = ReportRules.defaultFrom(TODAY.toEpochDay().toInt()),
            to = TODAY.toEpochDay().toInt(),
            lastPeriodStart = TODAY.minusDays(60).toEpochDay().toInt(),
            days = days.map { ReportDay(it.date.toEpochDay().toInt(), it.checkIn, it.trafficLight, it.safetyStatus == SafetyStatus.EMERGENCY_REDIRECT) },
        )
        assertEquals(expected, state.summary)
        assertEquals(1, state.summary!!.red)
        assertEquals(1, state.summary!!.yellow)
        assertEquals(1, state.summary!!.green)
        assertEquals(listOf(TODAY.minusDays(3).toEpochDay().toInt()), state.summary!!.emergencyDays)
    }

    @Test
    fun aStartAfterTheEndIsRejectedAndNothingCanBeShared() = runTest {
        val vm = viewModel()

        vm.setFrom(TODAY.minusDays(1))
        vm.setTo(TODAY.minusDays(5))
        vm.share()

        assertTrue(vm.state.value.rangeInvalid)
        assertNull(vm.state.value.summary)
        assertEquals(emptyList<ReportDocument>(), exporter.exported)
    }

    @Test
    fun sharingExportsTitlesAndDatesOnlyAndKeepsTheFileForTheReceivingApp() = runTest {
        reports.save(MedicalReport("a", "Ecografía", TODAY.minusDays(10), "TEXTO PRIVADO DEL INFORME", Instant.EPOCH))
        val vm = viewModel()

        vm.events.test {
            vm.share()
            assertEquals(GynecologistReportEvent.Share("content://com.ayudaendo.app.fileprovider/reports/informe.pdf"), awaitItem())
        }
        val document = exporter.exported.single()
        assertEquals(listOf(ReportEntry("Ecografía", TODAY.minusDays(10))), document.reports)
        assertEquals(TODAY, document.generatedOn)
        assertEquals(vm.state.value.summary, document.summary)
        assertFalse(document.toString().contains("TEXTO PRIVADO"))

        // Only the leftover cleanup when the screen opened: the app the user picks may read the file later.
        assertEquals(1, exporter.discards)
    }

    @Test
    fun openingTheScreenDeletesALeftoverFile() = runTest {
        viewModel()
        assertEquals(1, exporter.discards)
    }

    @Test
    fun aFailedExportSaysSoAndLeavesNoFile() = runTest {
        exporter.failure = java.io.IOException("no space")
        val vm = viewModel()

        vm.share()

        assertTrue(vm.state.value.exportFailed)
        assertFalse(vm.state.value.exporting)
        // The leftover cleanup when the screen opened, then the half-written file.
        assertEquals(2, exporter.discards)
    }
}
