package com.ayudaendo.app.ui

import app.cash.turbine.test
import com.ayudaendo.app.domain.export.ExportFormat
import com.ayudaendo.app.domain.export.ObserveExportRowsUseCase
import com.ayudaendo.app.domain.export.RecordsDocument
import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.fakes.FakeCheckInRepository
import com.ayudaendo.app.fakes.FakeRecordExporter
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.fakes.fixedClock
import com.ayudaendo.app.ui.screens.export.ExportEvent
import com.ayudaendo.app.ui.screens.export.ExportViewModel
import com.ayudaendo.shared.export.ExportDay
import com.ayudaendo.shared.model.FlowLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.TrafficLight
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** R4 "Exportar mis registros": the user's own rows for a chosen range, exported only when asked, never interpreted. */
class ExportViewModelTest : MainDispatcherTest() {
    private val checkIns = FakeCheckInRepository()
    private val exporter = FakeRecordExporter()

    private fun viewModel() = ExportViewModel(ObserveExportRowsUseCase(checkIns), exporter, fixedClock())

    private fun stored(date: LocalDate, pain: Int, light: TrafficLight, note: String? = null) =
        DailyCheckIn(date = date, checkIn = CheckIn(pain, 3, 1, FlowLevel.LIGHT), note = note, trafficLight = light)

    private fun DailyCheckIn.row() = ExportDay(Math.toIntExact(date.toEpochDay()), checkIn, trafficLight, note)

    @Test
    fun theDefaultRangeIsTheLast90DaysAndOnlyDaysWithARecordAppearAscending() = runTest {
        val recent = stored(TODAY.minusDays(1), pain = 2, light = TrafficLight.GREEN, note = "Paseo")
        val older = stored(TODAY.minusDays(30), pain = 9, light = TrafficLight.RED)
        val outside = stored(TODAY.minusDays(90), pain = 4, light = TrafficLight.YELLOW)
        listOf(recent, outside, older).forEach { checkIns.save(it) }

        val state = viewModel().state.value

        assertEquals(TODAY.minusDays(89), state.from)
        assertEquals(TODAY, state.to)
        assertFalse(state.loading)
        assertEquals(listOf(older.row(), recent.row()), state.rows)
        // The stored light is listed as it was saved: a 2 stored GREEN stays GREEN, nothing is recomputed.
        assertEquals(listOf(TrafficLight.RED, TrafficLight.GREEN), state.rows.map { it.trafficLight })
    }

    @Test
    fun exportingAPdfOrACsvHandsTheSameRowsToTheExporterAndOpensTheShareSheet() = runTest {
        val day = stored(TODAY.minusDays(2), pain = 5, light = TrafficLight.YELLOW)
        checkIns.save(day)
        val vm = viewModel()

        vm.events.test {
            vm.export(ExportFormat.PDF)
            assertEquals(ExportEvent.Share("content://com.servicesnba.marea.fileprovider/exports/mis-registros.pdf", "application/pdf"), awaitItem())
            vm.export(ExportFormat.CSV)
            assertEquals(ExportEvent.Share("content://com.servicesnba.marea.fileprovider/exports/mis-registros.csv", "text/csv"), awaitItem())
        }
        val document = RecordsDocument(TODAY.minusDays(89), TODAY, listOf(day.row()))
        assertEquals(listOf(document to ExportFormat.PDF, document to ExportFormat.CSV), exporter.exported)
        assertNull(vm.state.value.exporting)
    }

    @Test
    fun anEmptyRangeSaysSoAndSharesNothing() = runTest {
        checkIns.save(stored(TODAY.minusDays(200), pain = 3, light = TrafficLight.GREEN))
        val vm = viewModel()

        vm.events.test {
            vm.export(ExportFormat.CSV)
            vm.export(ExportFormat.PDF)
            expectNoEvents()
        }
        assertTrue(vm.state.value.empty)
        assertEquals(emptyList<Pair<RecordsDocument, ExportFormat>>(), exporter.exported)
    }

    @Test
    fun aChosenRangeListsOnlyItsDaysAndAStartAfterTheEndIsRejected() = runTest {
        val inside = stored(TODAY.minusDays(10), pain = 1, light = TrafficLight.GREEN)
        checkIns.save(inside)
        checkIns.save(stored(TODAY.minusDays(3), pain = 6, light = TrafficLight.RED))
        val vm = viewModel()

        vm.setFrom(TODAY.minusDays(12))
        vm.setTo(TODAY.minusDays(5))
        assertEquals(listOf(inside.row()), vm.state.value.rows)

        vm.setFrom(TODAY.minusDays(4))
        vm.export(ExportFormat.PDF)
        assertTrue(vm.state.value.rangeInvalid)
        assertEquals(emptyList<ExportDay>(), vm.state.value.rows)
        assertEquals(emptyList<Pair<RecordsDocument, ExportFormat>>(), exporter.exported)
    }

    @Test
    fun openingTheScreenDeletesALeftoverFile() = runTest {
        viewModel()
        assertEquals(1, exporter.discards)
    }

    @Test
    fun aFailedExportSaysSoAndLeavesNoFile() = runTest {
        checkIns.save(stored(TODAY, pain = 2, light = TrafficLight.GREEN))
        exporter.failure = java.io.IOException("no space")
        val vm = viewModel()

        vm.export(ExportFormat.CSV)

        assertTrue(vm.state.value.exportFailed)
        assertNull(vm.state.value.exporting)
        // The leftover cleanup when the screen opened, then the half-written file.
        assertEquals(2, exporter.discards)
    }

    @Test
    fun recordsThatCannotBeReadShowACalmMessage() = runTest {
        checkIns.failOnRead = true

        val state = viewModel().state.value

        assertTrue(state.failed)
        assertEquals(emptyList<ExportDay>(), state.rows)
    }
}
