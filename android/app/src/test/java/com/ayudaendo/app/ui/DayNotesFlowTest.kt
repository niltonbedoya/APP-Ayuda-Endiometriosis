package com.ayudaendo.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.click
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.ui.components.CycleRingGeometry
import com.ayudaendo.app.ui.navigation.NavTags
import com.ayudaendo.app.ui.screens.calendar.CalendarTags
import com.ayudaendo.app.ui.screens.home.HomeTags
import com.ayudaendo.app.ui.screens.notes.DayNoteTags
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * S4 end to end on Saturday 2026-11-28, day 23 of a 28-day cycle that started on 2026-11-06: a tap on a ring day or on
 * "Nota de hoy" opens that date's note sheet, a selected Calendario day shows and edits its note, and an empty note
 * deletes it.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DayNotesFlowTest {
    @get:Rule
    val rule = createComposeRule()

    private val container = TestAppContainer().onboarded()

    @After
    fun closeDatabase() = container.database.close()

    private fun note(date: LocalDate): String? = runBlocking { container.dayNotes.get(date) }

    private fun openHome() {
        rule.setMareaApp(container)
        rule.awaitTag(HomeTags.RING)
        rule.waitForIdle()
    }

    private fun tapRingDay(index: Int, days: Int = 28) {
        // The ring is square; its node can be clipped at the bottom of the scrolled viewport, so the width is the size.
        rule.onNodeWithTag(HomeTags.RING).performTouchInput {
            click(CycleRingGeometry.centerOf(index, width.toFloat(), days))
        }
    }

    private fun assertSheetTitle(text: String) {
        rule.awaitTag(DayNoteTags.TITLE)
        rule.onNodeWithTag(DayNoteTags.TITLE).assertTextEquals(text)
    }

    private fun write(text: String) {
        rule.onNodeWithTag(DayNoteTags.FIELD).performTextReplacement(text)
    }

    private fun hasEditableText(text: String) =
        SemanticsMatcher("editable text is \"$text\"") { it.config.getOrNull(SemanticsProperties.EditableText)?.text == text }

    private fun noNodes(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isEmpty()

    @Test
    fun tappingARingDayOpensTheNoteSheetOfThatDate() {
        openHome()

        // Day 1 of the cycle is 2026-11-06.
        tapRingDay(0)

        assertSheetTitle("6 de noviembre de 2026")
    }

    @Test
    fun tappingTodaysSegmentOpensTodaysNote() {
        openHome()

        tapRingDay(22)

        assertSheetTitle("28 de noviembre de 2026")
    }

    @Test
    fun aFutureDayOfTheCycleMayGetANoteToo() {
        openHome()

        // Day 28 of the cycle is 2026-12-03, five days ahead.
        tapRingDay(27)
        assertSheetTitle("3 de diciembre de 2026")
        write("Cita por la tarde")
        rule.onNodeWithTag(DayNoteTags.SAVE).performClick()

        rule.waitUntil(5_000) { note(LocalDate.of(2026, 12, 3)) != null }
        assertEquals("Cita por la tarde", note(LocalDate.of(2026, 12, 3)))
    }

    @Test
    fun theNotaDeHoyButtonOpensTodaysNoteAndIsAFullSizeTarget() {
        openHome()

        rule.onNodeWithTag(HomeTags.TODAY_NOTE).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()

        assertSheetTitle("28 de noviembre de 2026")
    }

    @Test
    fun aNoteIsWrittenSavedReopenedEditedAndDeleted() {
        openHome()

        rule.onNodeWithTag(HomeTags.TODAY_NOTE).performScrollTo().performClick()
        rule.awaitTag(DayNoteTags.FIELD)
        // A day without a note offers nothing to delete.
        assertEquals(0, rule.onAllNodes(hasTestTag(DayNoteTags.DELETE)).fetchSemanticsNodes().size)
        rule.onNodeWithTag(DayNoteTags.FIELD).performTextInput("  Dormí mejor  ")
        rule.onNodeWithTag(DayNoteTags.SAVE).performClick()
        rule.waitUntil(5_000) { note(TODAY) != null }
        assertEquals("Dormí mejor", note(TODAY))
        rule.waitUntil(5_000) { noNodes(DayNoteTags.SHEET) }

        // Reopened: the saved note is there to read and edit.
        rule.onNodeWithTag(HomeTags.TODAY_NOTE).performScrollTo().performClick()
        rule.awaitTag(DayNoteTags.DELETE)
        rule.onNodeWithTag(DayNoteTags.FIELD).assert(hasEditableText("Dormí mejor"))
        write("Dormí mejor y caminé")
        rule.onNodeWithTag(DayNoteTags.SAVE).performClick()
        rule.waitUntil(5_000) { note(TODAY) == "Dormí mejor y caminé" }

        rule.waitUntil(5_000) { noNodes(DayNoteTags.SHEET) }
        rule.onNodeWithTag(HomeTags.TODAY_NOTE).performScrollTo().performClick()
        rule.awaitTag(DayNoteTags.DELETE)
        rule.onNodeWithTag(DayNoteTags.DELETE).performClick()
        rule.waitUntil(5_000) { note(TODAY) == null }
        assertNull(note(TODAY))
    }

    @Test
    fun savingAnEmptyNoteDeletesTheDaysNote() {
        runBlocking { container.dayNotes.save(TODAY, "para borrar") }
        openHome()

        rule.onNodeWithTag(HomeTags.TODAY_NOTE).performScrollTo().performClick()
        rule.awaitTag(DayNoteTags.DELETE)
        write("   ")
        rule.onNodeWithTag(DayNoteTags.SAVE).performClick()

        rule.waitUntil(5_000) { note(TODAY) == null }
        rule.waitUntil(5_000) { noNodes(DayNoteTags.SHEET) }
    }

    @Test
    fun aNoteOverTheLimitShowsTheCounterAndCannotBeSaved() {
        openHome()
        rule.onNodeWithTag(HomeTags.TODAY_NOTE).performScrollTo().performClick()
        rule.awaitTag(DayNoteTags.FIELD)

        write("a".repeat(500))
        rule.onNodeWithTag(DayNoteTags.COUNTER, useUnmergedTree = true).assertTextEquals("500/500")
        rule.onNodeWithTag(DayNoteTags.SAVE).assertIsEnabled()
        write("a".repeat(501))
        rule.onNodeWithTag(DayNoteTags.COUNTER, useUnmergedTree = true).assertTextEquals("La nota admite hasta 500 caracteres.")
        rule.onNodeWithTag(DayNoteTags.SAVE).assertIsNotEnabled()
        rule.waitForIdle()
        assertNull(note(TODAY))
    }

    @Test
    fun closingTheSheetDiscardsTheDraft() {
        openHome()
        rule.onNodeWithTag(HomeTags.TODAY_NOTE).performScrollTo().performClick()
        rule.awaitTag(DayNoteTags.FIELD)
        write("sin guardar")

        rule.onNodeWithTag(DayNoteTags.CLOSE).performScrollTo().performClick()

        rule.waitUntil(5_000) { noNodes(DayNoteTags.SHEET) }
        assertNull(note(TODAY))
    }

    @Test
    fun aSelectedCalendarDayShowsItsNoteAndOffersToEditIt() {
        val day = TODAY.minusDays(3)
        runBlocking { container.dayNotes.save(day, "Fui a nadar") }
        rule.setMareaApp(container)
        rule.awaitTag(NavTags.CALENDAR)
        rule.onNodeWithTag(NavTags.CALENDAR).performClick()
        rule.awaitTag(CalendarTags.GRID)

        rule.onNodeWithTag(CalendarTags.day(day)).performScrollTo().performClick()

        rule.awaitTag(CalendarTags.NOTE_TEXT)
        rule.onNodeWithTag(CalendarTags.NOTE_TEXT).performScrollTo().assertTextEquals("Fui a nadar")
        rule.onNodeWithTag(CalendarTags.NOTE_BUTTON).performScrollTo().assertTextEquals("Editar nota")
        rule.onNodeWithTag(CalendarTags.NOTE_BUTTON).performClick()
        assertSheetTitle("25 de noviembre de 2026")
        rule.onNodeWithTag(DayNoteTags.FIELD).assert(hasEditableText("Fui a nadar"))
        write("Fui a nadar con calma")
        rule.onNodeWithTag(DayNoteTags.SAVE).performClick()

        rule.waitUntil(5_000) { note(day) == "Fui a nadar con calma" }
        rule.waitUntil(5_000) { noNodes(DayNoteTags.SHEET) }
        rule.onNodeWithTag(CalendarTags.NOTE_TEXT).performScrollTo().assertTextEquals("Fui a nadar con calma")
    }

    @Test
    fun aCalendarDayWithoutANoteOffersAnadirNotaAndShowsNoNote() {
        rule.setMareaApp(container)
        rule.awaitTag(NavTags.CALENDAR)
        rule.onNodeWithTag(NavTags.CALENDAR).performClick()
        rule.awaitTag(CalendarTags.GRID)

        rule.onNodeWithTag(CalendarTags.day(TODAY)).performScrollTo().performClick()

        rule.awaitTag(CalendarTags.NOTE_BUTTON)
        rule.onNodeWithTag(CalendarTags.NOTE_BUTTON).performScrollTo().assertTextEquals("Añadir nota")
        assertEquals(0, rule.onAllNodes(hasTestTag(CalendarTags.NOTE_TEXT)).fetchSemanticsNodes().size)
        rule.onNodeWithTag(CalendarTags.NOTE_BUTTON).performClick()
        assertSheetTitle("28 de noviembre de 2026")
        write("Primera nota")
        rule.onNodeWithTag(DayNoteTags.SAVE).performClick()
        rule.waitUntil(5_000) { note(TODAY) == "Primera nota" }
        rule.awaitTag(CalendarTags.NOTE_TEXT)
    }

}
