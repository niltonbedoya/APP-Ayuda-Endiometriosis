package com.ayudaendo.app.ui

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.ayudaendo.app.domain.reminder.DeleteReminderUseCase
import com.ayudaendo.app.domain.reminder.MarkReminderDoneUseCase
import com.ayudaendo.app.domain.reminder.ObserveReminderDayUseCase
import com.ayudaendo.app.domain.reminder.SaveReminderUseCase
import com.ayudaendo.app.domain.reminder.UndoReminderUseCase
import com.ayudaendo.app.fakes.FakePersonalReminderRepository
import com.ayudaendo.app.fakes.FakeReminderAlarms
import com.ayudaendo.app.fakes.FakeReminderLogRepository
import com.ayudaendo.app.fakes.MutableClock
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.ui.screens.reminders.ReminderEditorEvent
import com.ayudaendo.app.ui.screens.reminders.ReminderEditorViewModel
import com.ayudaendo.app.ui.screens.reminders.RemindersViewModel
import com.ayudaendo.shared.reminder.AlertOffset
import com.ayudaendo.shared.reminder.Reminder
import com.ayudaendo.shared.reminder.ReminderError
import com.ayudaendo.shared.reminder.ReminderLogEntry
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** S2, S3: the reminders list with today's occurrences, and the editor with the shared validation. */
class ReminderViewModelsTest : MainDispatcherTest() {
    private val reminders = FakePersonalReminderRepository()
    private val log = FakeReminderLogRepository()
    private val alarms = FakeReminderAlarms()
    private val clock = MutableClock()
    private val today = Math.toIntExact(TODAY.toEpochDay())

    /** Saturday 2026-11-28 at 10:00. */
    private fun listViewModel() = RemindersViewModel(
        ObserveReminderDayUseCase(reminders, log),
        MarkReminderDoneUseCase(reminders, log, clock),
        UndoReminderUseCase(log, clock),
        alarms,
        clock,
    )

    private fun editor(id: String? = null, saved: SavedStateHandle = SavedStateHandle()) =
        ReminderEditorViewModel(id, reminders, SaveReminderUseCase(reminders, alarms), DeleteReminderUseCase(reminders, alarms), saved) { "new-id" }

    @Test
    fun todayListsTheOccurrencesOfTheDayByTimeAndTheRemindersInTheOrderTheyWereCreated() = runTest {
        val walk = Reminder("r-1", "Paseo", listOf(1_200, 510), listOf(6), AlertOffset.AT_TIME)
        val water = Reminder("r-2", "Agua", listOf(600), listOf(1, 6), AlertOffset.MIN_5)
        val monday = Reminder("r-3", "Lunes", listOf(480), listOf(1), AlertOffset.AT_TIME)
        listOf(walk, water, monday).forEach { reminders.save(it) }

        val state = listViewModel().state.value

        assertFalse(state.loading)
        assertEquals(listOf(510 to "Paseo", 600 to "Agua", 1_200 to "Paseo"), state.todayItems.map { it.occurrence.minuteOfDay to it.occurrence.name })
        assertEquals(listOf("Paseo", "Agua", "Lunes"), state.reminders.map { it.name })
    }

    @Test
    fun hechoMarksTheOccurrenceOnceAndUndoIsOfferedOnlyOnTheScheduledDay() = runTest {
        reminders.save(Reminder("r-1", "Paseo", listOf(510), (1..7).toList(), AlertOffset.AT_TIME))
        val vm = listViewModel()
        val item = vm.state.value.todayItems.single()

        vm.markDone(item)
        vm.markDone(item)

        assertEquals(listOf(ReminderLogEntry("r-1", "Paseo", today, 510, today, 600)), log.entries.value)
        val done = vm.state.value.todayItems.single()
        assertTrue(done.done)
        assertTrue(vm.state.value.canUndo(done))

        vm.undo(done)
        assertEquals(emptyList<ReminderLogEntry>(), log.entries.value)

        vm.markDone(vm.state.value.todayItems.single())
        clock.advanceDays(1)
        vm.undo(done)
        assertEquals("the next day the entry can no longer be undone", 1, log.entries.value.size)
    }

    @Test
    fun refreshFollowsTheDateAndTheExactAlarmPermission() = runTest {
        reminders.save(Reminder("r-1", "Paseo", listOf(510), listOf(6), AlertOffset.AT_TIME))
        val vm = listViewModel()
        assertEquals(1, vm.state.value.todayItems.size)
        assertTrue(vm.state.value.exactAlarmsAllowed)

        clock.advanceDays(1)
        alarms.exactAllowed = false
        vm.refresh()

        assertEquals(TODAY.plusDays(1), vm.state.value.today)
        assertEquals("Sunday has no occurrence", emptyList<Any>(), vm.state.value.todayItems)
        assertFalse(vm.state.value.exactAlarmsAllowed)
    }

    @Test
    fun aStorageFailureShowsACalmStateInsteadOfCrashing() = runTest {
        reminders.failOnRead = true

        val state = listViewModel().state.value

        assertTrue(state.failed)
        assertFalse(state.loading)
    }

    @Test
    fun savingShowsEveryErrorAtOnceAndSavesNothingUntilTheyAreFixed() = runTest {
        val vm = editor()

        vm.save()

        assertEquals(listOf(ReminderError.NAME_REQUIRED, ReminderError.NO_TIMES, ReminderError.NO_DAYS), vm.state.value.errors)
        assertEquals(emptyList<Reminder>(), reminders.getAll())

        vm.setName("  Paseo ")
        vm.addTime(1_200)
        assertEquals("errors follow the edits once shown", listOf(ReminderError.NO_DAYS), vm.state.value.errors)

        vm.events.test {
            vm.toggleDay(5)
            vm.toggleDay(1)
            vm.addTime(510)
            vm.setAlert(AlertOffset.MIN_30)
            vm.save()
            assertEquals(ReminderEditorEvent.Saved, awaitItem())
        }
        val saved = Reminder("new-id", "Paseo", listOf(510, 1_200), listOf(1, 5), AlertOffset.MIN_30)
        assertEquals(listOf(saved), reminders.getAll())
        assertEquals(mapOf("new-id" to saved), alarms.scheduled)
    }

    @Test
    fun theNameIsLimitedTo60CodePointsOfTheTrimmedName() {
        val vm = editor()
        val emoji = "🌿".repeat(60)

        vm.setName(emoji)
        vm.setName("$emoji!")
        assertEquals(emoji, vm.state.value.name)
        assertEquals(60, vm.state.value.nameLength)

        vm.setName("  $emoji  ")
        assertEquals("surrounding spaces do not count", "  $emoji  ", vm.state.value.name)
    }

    @Test
    fun timesAndDaysCanBeAddedChangedAndRemoved() {
        val vm = editor()

        vm.addTime(1_200)
        vm.addTime(510)
        vm.addTime(510)
        vm.changeTime(1_200, 1_230)
        vm.removeTime(510)
        vm.toggleDay(3)
        vm.toggleDay(7)
        vm.toggleDay(3)

        assertEquals(listOf(1_230), vm.state.value.times)
        assertEquals(listOf(7), vm.state.value.days)
    }

    @Test
    fun editingLoadsTheReminderAndDeletingCancelsItKeepingTheLog() = runTest {
        val stored = Reminder("r-1", "Paseo", listOf(510), listOf(1, 3), AlertOffset.MIN_10)
        reminders.save(stored)
        alarms.schedule(stored)
        log.add(ReminderLogEntry("r-1", "Paseo", today - 1, 510, today - 1, 515))
        val vm = editor("r-1")

        assertEquals("Paseo", vm.state.value.name)
        assertEquals(listOf(510), vm.state.value.times)
        assertEquals(listOf(1, 3), vm.state.value.days)
        assertEquals(AlertOffset.MIN_10, vm.state.value.alertOffset)
        assertFalse(vm.state.value.isNew)

        vm.events.test {
            vm.delete()
            assertEquals(ReminderEditorEvent.Deleted, awaitItem())
        }
        assertEquals(emptyList<Reminder>(), reminders.getAll())
        assertEquals(emptyMap<String, Reminder>(), alarms.scheduled)
        assertEquals(1, log.entries.value.size)
    }

    @Test
    fun theFieldsSurviveProcessDeathThroughTheSavedState() {
        val saved = SavedStateHandle()
        editor(saved = saved).apply {
            setName("Paseo")
            addTime(510)
            toggleDay(2)
            setAlert(AlertOffset.MIN_15)
        }

        val restored = editor(saved = saved).state.value

        assertEquals(listOf("Paseo", "510", "2", "MIN_15"), listOf(restored.name, "${restored.times.single()}", "${restored.days.single()}", restored.alertOffset.name))
    }

    @Test
    fun editingAReminderThatNoLongerExistsCloses() = runTest {
        val vm = editor("gone")

        vm.events.test { assertEquals(ReminderEditorEvent.Missing, awaitItem()) }
    }
}
