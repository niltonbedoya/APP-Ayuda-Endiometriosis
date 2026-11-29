package com.ayudaendo.app.ui

import app.cash.turbine.test
import com.ayudaendo.app.domain.reminder.ObserveReminderExportRowsUseCase
import com.ayudaendo.app.domain.reminder.ReminderLogDocument
import com.ayudaendo.app.fakes.FakeReminderLogExporter
import com.ayudaendo.app.fakes.FakeReminderLogRepository
import com.ayudaendo.app.fakes.MutableClock
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.ui.screens.reminders.ReminderExportEvent
import com.ayudaendo.app.ui.screens.reminders.ReminderExportViewModel
import com.ayudaendo.shared.reminder.ReminderLogEntry
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** S4: "Exportar recordatorios": the last 90 days by default, the shared rows, and a PDF only on request. */
class ReminderExportViewModelTest : MainDispatcherTest() {
    private val log = FakeReminderLogRepository()
    private val exporter = FakeReminderLogExporter()
    private val today = Math.toIntExact(TODAY.toEpochDay())

    private fun viewModel() = ReminderExportViewModel(ObserveReminderExportRowsUseCase(log), exporter, MutableClock())

    private fun entry(day: Int, minute: Int, name: String = "Paseo") = ReminderLogEntry("r-1", name, day, minute, day, minute + 3)

    @Test
    fun theRangeIsTheLast90DaysAndTheRowsFollowTheSharedOrder() = runTest {
        log.entries.value = listOf(entry(today, 600), entry(today - 89, 510), entry(today - 90, 480), entry(today, 510, "Agua"))

        val state = viewModel().state.value

        assertEquals(TODAY.minusDays(89) to TODAY, state.from to state.to)
        assertEquals(listOf(today - 89 to 510, today to 510, today to 600), state.rows.map { it.scheduledEpochDay to it.scheduledMinute })
        assertEquals(1, exporter.discards)
    }

    @Test
    fun anEmptyOrInvalidRangeSharesNothing() = runTest {
        val vm = viewModel()
        assertTrue(vm.state.value.empty)
        vm.export()

        log.entries.value = listOf(entry(today, 600))
        vm.setFrom(TODAY)
        vm.setTo(TODAY.minusDays(1))
        assertTrue(vm.state.value.rangeInvalid)
        vm.export()

        assertEquals(emptyList<ReminderLogDocument>(), exporter.exported)
    }

    @Test
    fun exportWritesTheShownRowsAndAsksToShareThePdf() = runTest {
        log.entries.value = listOf(entry(today - 1, 510))
        val vm = viewModel()

        vm.events.test {
            vm.export()
            assertEquals(ReminderExportEvent.Share(exporter.uri), awaitItem())
        }
        assertEquals(listOf(ReminderLogDocument(TODAY.minusDays(89), TODAY, listOf(entry(today - 1, 510)))), exporter.exported)
        assertFalse(vm.state.value.exporting)
    }

    @Test
    fun aFailedWriteSaysSoAndLeavesNothingBehind() = runTest {
        log.entries.value = listOf(entry(today, 510))
        exporter.failure = IOException("disk full")
        val vm = viewModel()

        vm.export()

        assertTrue(vm.state.value.exportFailed)
        assertEquals(2, exporter.discards)
    }
}
