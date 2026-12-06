package com.ayudaendo.app.ui

import com.ayudaendo.app.domain.note.SaveDayNoteUseCase
import com.ayudaendo.app.fakes.FakeDayNoteRepository
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.ui.screens.notes.DayNoteViewModel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** S4: the sheet reads, writes, edits and deletes the note of one date, with the shared trim and 500 limit. */
class DayNoteViewModelTest : MainDispatcherTest() {
    private val notes = FakeDayNoteRepository()
    private fun viewModel() = DayNoteViewModel(notes, SaveDayNoteUseCase(notes))

    @Test
    fun theSheetIsClosedUntilADayIsOpened() {
        assertNull(viewModel().state.value.date)
    }

    @Test
    fun openingADayWithoutANoteShowsAnEmptyDraftAndNothingToDelete() = runTest {
        val vm = viewModel()

        vm.open(TODAY)

        val state = vm.state.value
        assertEquals(TODAY, state.date)
        assertEquals("", state.draft)
        assertFalse(state.hasSaved)
        assertFalse(state.loading)
    }

    @Test
    fun openingADayWithANoteShowsItForEditing() = runTest {
        notes.save(TODAY, "Dormí bien")
        val vm = viewModel()

        vm.open(TODAY)

        assertEquals("Dormí bien", vm.state.value.draft)
        assertTrue(vm.state.value.hasSaved)
    }

    @Test
    fun savingStoresTheTrimmedTextForThatDateOnlyAndClosesTheSheet() = runTest {
        val vm = viewModel()
        vm.open(TODAY.plusDays(2))
        vm.setDraft("  Paseo corto \n")

        vm.save()

        assertEquals(mapOf(TODAY.plusDays(2) to "Paseo corto"), notes.stored.value)
        assertNull(vm.state.value.date)
    }

    @Test
    fun savingAnEditedNoteReplacesTheOldOne() = runTest {
        notes.save(TODAY, "antes")
        val vm = viewModel()
        vm.open(TODAY)
        vm.setDraft("después")

        vm.save()

        assertEquals(mapOf(TODAY to "después"), notes.stored.value)
    }

    @Test
    fun savingAnEmptyNoteDeletesTheDaysNote() = runTest {
        notes.save(TODAY, "antes")
        val vm = viewModel()
        vm.open(TODAY)
        vm.setDraft("   ")

        vm.save()

        assertEquals(emptyMap<java.time.LocalDate, String>(), notes.stored.value)
        assertNull(vm.state.value.date)
    }

    @Test
    fun deleteRemovesTheNoteAndClosesTheSheet() = runTest {
        notes.save(TODAY, "antes")
        val vm = viewModel()
        vm.open(TODAY)

        vm.delete()

        assertEquals(emptyMap<java.time.LocalDate, String>(), notes.stored.value)
        assertNull(vm.state.value.date)
    }

    @Test
    fun aNoteOverFiveHundredCharactersIsNotSavedAndTheSheetStaysOpenWithTheCounterOver() = runTest {
        val vm = viewModel()
        vm.open(TODAY)
        vm.setDraft("a".repeat(501))

        assertTrue(vm.state.value.tooLong)
        assertEquals(501, vm.state.value.length)
        vm.save()

        assertEquals(emptyMap<java.time.LocalDate, String>(), notes.stored.value)
        assertEquals(TODAY, vm.state.value.date)
    }

    @Test
    fun exactlyFiveHundredCharactersAreSaved() = runTest {
        val vm = viewModel()
        vm.open(TODAY)
        vm.setDraft("a".repeat(500))

        assertFalse(vm.state.value.tooLong)
        vm.save()

        assertEquals("a".repeat(500), notes.stored.value[TODAY])
    }

    @Test
    fun aFailedSaveKeepsTheSheetAndTheDraftAndReportsIt() = runTest {
        notes.failOnWrite = true
        val vm = viewModel()
        vm.open(TODAY)
        vm.setDraft("hola")

        vm.save()

        assertEquals(TODAY, vm.state.value.date)
        assertEquals("hola", vm.state.value.draft)
        assertTrue(vm.state.value.failed)
        vm.setDraft("hola de nuevo")
        assertFalse(vm.state.value.failed)
    }

    @Test
    fun closeDiscardsTheDraftWithoutSaving() = runTest {
        val vm = viewModel()
        vm.open(TODAY)
        vm.setDraft("no guardar")

        vm.close()

        assertNull(vm.state.value.date)
        assertEquals(emptyMap<java.time.LocalDate, String>(), notes.stored.value)
    }
}
