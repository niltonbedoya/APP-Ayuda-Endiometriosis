package com.ayudaendo.app.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.ui.components.PastDatePicker
import com.ayudaendo.app.ui.theme.MareaTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

private val PICKER_TODAY = LocalDate.of(2026, 3, 20)
private val PICKER_INITIAL = LocalDate.of(2026, 3, 12)

/**
 * P10-S1: a window narrower than 360 dp, or a font scale of 1.3 or more, gets the text-entry picker in a scrollable
 * dialog; a wide window at normal text keeps the calendar. Both modes block future dates and share the labels.
 * The locale is pinned so the typed date format (MM/dd/yyyy) is deterministic.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PastDatePickerTest {
    @get:Rule
    val rule = createComposeRule()

    private val picked = mutableListOf<LocalDate>()
    private var dismissed = 0

    @After
    fun normalFont() = RuntimeEnvironment.setFontScale(1f)

    private fun showPicker() = rule.setContent {
        MareaTheme {
            PastDatePicker(
                initial = PICKER_INITIAL,
                today = PICKER_TODAY,
                onPicked = { picked += it },
                onDismiss = { dismissed++ },
            )
        }
    }

    private fun inDialog(text: String) = rule.onNode(hasText(text) and hasAnyAncestor(isDialog()), useUnmergedTree = true)

    private fun dateFields() = rule.onAllNodes(hasSetTextAction() and hasAnyAncestor(isDialog()))

    /** A calendar day cell, read by its full date ("Sunday, March 15, 2026"). */
    private fun dayMatcher(date: String) =
        (hasText(date, substring = true) or hasContentDescription(date, substring = true)) and hasClickAction() and hasAnyAncestor(isDialog())

    private fun day(date: String) = rule.onNode(dayMatcher(date))

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp")
    fun aWideWindowAtNormalTextKeepsTheCalendarAndBlocksFutureDays() {
        showPicker()

        dateFields().assertCountEquals(0)
        day("March 25, 2026").assertIsNotEnabled()
        day("March 15, 2026").performClick()
        inDialog("Aceptar").performClick()

        assertEquals(listOf(LocalDate.of(2026, 3, 15)), picked)
        assertEquals(0, dismissed)
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h568dp")
    fun aNarrowWindowGetsTheDateFieldAndConfirmsTheTypedPastDate() {
        showPicker()

        dateFields().assertCountEquals(1)
        // No way back to the calendar, which does not fit this window.
        rule.onAllNodes(dayMatcher("March 15, 2026")).assertCountEquals(0)
        rule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("03152026")
        inDialog("Aceptar").assertIsDisplayed().performClick()

        assertEquals(listOf(LocalDate.of(2026, 3, 15)), picked)
        assertEquals(0, dismissed)
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h568dp")
    fun aNarrowWindowConfirmsTheInitialDateUntouched() {
        showPicker()

        inDialog("Aceptar").performClick()

        assertEquals(listOf(PICKER_INITIAL), picked)
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h568dp")
    fun aTypedFutureDateCannotBeConfirmedAndTheDialogStaysOpen() {
        showPicker()

        rule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("03252026")
        // The merged button node carries the enabled state; the unmerged text node never does.
        rule.onNode(hasText("Aceptar") and hasAnyAncestor(isDialog())).assertIsNotEnabled().performClick()

        assertEquals(emptyList<LocalDate>(), picked)
        assertEquals(0, dismissed)
        inDialog("Cancelar").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h568dp")
    fun cancellingTheDateFieldPicksNothing() {
        showPicker()

        inDialog("Cancelar").assertIsDisplayed().performClick()

        assertEquals(emptyList<LocalDate>(), picked)
        assertEquals(1, dismissed)
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp")
    fun aWideWindowWithAFontScaleOf130PercentGetsTheDateField() {
        RuntimeEnvironment.setFontScale(1.3f)
        showPicker()

        dateFields().assertCountEquals(1)
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp")
    fun aWideWindowJustBelow130PercentKeepsTheCalendar() {
        RuntimeEnvironment.setFontScale(1.25f)
        showPicker()

        dateFields().assertCountEquals(0)
    }
}
