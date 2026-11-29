package com.ayudaendo.app.ui

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.domain.port.StorageLockedException
import com.ayudaendo.app.fakes.samplePlan
import com.ayudaendo.app.ui.navigation.NavTags
import com.ayudaendo.app.ui.screens.export.ExportTags
import com.ayudaendo.app.ui.screens.home.HomeTags
import com.ayudaendo.app.ui.screens.nutrition.NutritionTags
import com.ayudaendo.app.ui.screens.onboarding.ProfileTags
import com.ayudaendo.app.ui.screens.recovery.StorageRecoveryTags
import com.ayudaendo.app.ui.components.TimePickerTags
import com.ayudaendo.app.ui.screens.reminders.ReminderEditorTags
import com.ayudaendo.app.ui.screens.reminders.RemindersTags
import com.ayudaendo.app.ui.screens.settings.SettingsTags
import com.ayudaendo.shared.reminder.AlertOffset
import com.ayudaendo.shared.reminder.Reminder
import com.ayudaendo.shared.nutrition.withDeviceGroceryList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * S7 for dialogs. A dialog is its own window, so the [WithFontScale] density override never reaches
 * it; the device font scale is raised instead, which is what users actually change.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h568dp")
class DialogFitTest {
    @get:Rule
    val rule = createComposeRule()

    private val container = TestAppContainer().onboarded()

    @Before
    fun largeDeviceFont() = RuntimeEnvironment.setFontScale(LARGE_FONT_SCALE)

    @After
    fun closeDatabase() = container.database.close()

    /**
     * Every text of the open dialog is laid out at 200 %, unclipped and horizontally inside the dialog,
     * which fits the screen; the action labels are fully inside it (a long body may scroll instead).
     */
    private fun assertDialogFits(texts: List<String>, actions: List<String>) {
        val dialog = rule.onNode(isDialog())
        val dialogBounds = dialog.fetchSemanticsNode().boundsInRoot
        val screenWidth = ApplicationProvider.getApplicationContext<Context>().resources.displayMetrics.widthPixels
        assertTrue("dialog is wider than the screen", dialog.fetchSemanticsNode().size.width <= screenWidth)
        (texts + actions).forEach { text ->
            val node = rule.onNode(hasText(text) and hasAnyAncestor(isDialog()), useUnmergedTree = true)
            assertEquals("'$text' is not rendered at the device font scale", LARGE_FONT_SCALE, fontScaleOf(node), 0.01f)
            node.assertTextFits()
            val bounds = node.fetchSemanticsNode().boundsInRoot
            assertTrue("'$text' $bounds leaves the dialog $dialogBounds", bounds.left >= dialogBounds.left - 1f && bounds.right <= dialogBounds.right + 1f)
        }
        actions.forEach { action ->
            rule.onNode(hasText(action) and hasAnyAncestor(isDialog()), useUnmergedTree = true).assertIsDisplayed().assertInside(dialog)
        }
    }

    private fun fontScaleOf(node: SemanticsNodeInteraction): Float {
        val results = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.first().layoutInput.density.fontScale
    }

    @Test
    fun eraseConfirmationFitsWithLargeDeviceFont() {
        rule.setMareaApp(container)
        rule.awaitTag(NavTags.SETTINGS)
        rule.onNodeWithTag(NavTags.SETTINGS).performClick()
        rule.awaitTag(SettingsTags.ERASE)
        rule.onNodeWithTag(SettingsTags.ERASE).performScrollTo().performClick()
        rule.awaitTag(SettingsTags.ERASE_CONFIRM)

        assertDialogFits(
            texts = listOf(
                "¿Borrar todos tus datos?",
                "Se eliminarán para siempre tus registros, tu perfil, tu menú, tu consentimiento y la clave de cifrado. No existe ninguna copia.",
            ),
            actions = listOf("Sí, borrar todo", "Cancelar"),
        )
    }

    @Test
    fun mealDialogAndReplaceMessageFitWithLargeDeviceFont() {
        runBlocking { container.nutritionPlans.saveActive(samplePlan().withDeviceGroceryList()) }
        rule.setMareaApp(container)
        rule.awaitTag(NavTags.NUTRITION)
        rule.onNodeWithTag(NavTags.NUTRITION).performClick()
        rule.awaitTag(NutritionTags.ACTIVE)
        rule.onNodeWithTag(NutritionTags.meal(2, 1)).performScrollTo().performClick()
        rule.awaitTag(NutritionTags.MEAL_DIALOG)

        assertDialogFits(
            texts = listOf("Salmón al horno con calabacín y arroz integral", "Histamina media"),
            actions = listOf("Cambiar este plato", "Cerrar"),
        )

        rule.onNodeWithTag(NutritionTags.CHANGE_MEAL).performClick()
        rule.awaitTag(NutritionTags.MESSAGE)
        rule.onNodeWithTag(NutritionTags.MESSAGE).performTextInput("Sin lácteos y algo que pueda cocinar en poco tiempo, por favor")

        assertDialogFits(texts = listOf("¿Qué quieres cambiar?"), actions = listOf("Enviar", "Cancelar"))
        rule.onNodeWithTag(NutritionTags.MESSAGE).assertInside(rule.onNode(isDialog()))
    }

    @Test
    fun startOverConfirmationFitsWithLargeDeviceFont() {
        container.storageError = StorageLockedException()
        rule.setMareaApp(container)
        rule.awaitTag(StorageRecoveryTags.START_OVER)
        rule.onNodeWithTag(StorageRecoveryTags.START_OVER).performScrollTo().performClick()
        rule.awaitTag(StorageRecoveryTags.CONFIRM)

        assertDialogFits(
            texts = listOf(
                "¿Empezar de nuevo?",
                "Se borrará para siempre todo lo que Marea guarda en este teléfono: registros, perfil, consentimiento y la clave de cifrado. No existe ninguna copia.",
            ),
            actions = listOf("Sí, empezar de nuevo", "Cancelar"),
        )
    }

    /**
     * P10-S1: the date picker on a 320 dp window at 200 %. The dialog stays inside the window, its date field is
     * reachable inside it and its actions are fully visible and work.
     */
    @Test
    fun lastPeriodDatePickerFitsWithLargeDeviceFont() {
        rule.setMareaApp(container)
        rule.awaitTag(NavTags.SETTINGS)
        rule.onNodeWithTag(NavTags.SETTINGS).performClick()
        rule.awaitText("Editar perfil")
        rule.onNodeWithText("Editar perfil").performScrollTo().performClick()
        rule.awaitTag(ProfileTags.LAST_PERIOD)
        rule.onNodeWithTag(ProfileTags.LAST_PERIOD).performScrollTo().performClick()
        rule.waitUntil(5_000L) { rule.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }

        val dialog = rule.onNode(isDialog())
        val size = dialog.fetchSemanticsNode().size
        val metrics = ApplicationProvider.getApplicationContext<Context>().resources.displayMetrics
        assertTrue("dialog ${size.width} px is wider than the window ${metrics.widthPixels} px", size.width <= metrics.widthPixels)
        assertTrue("dialog ${size.height} px is taller than the window ${metrics.heightPixels} px", size.height <= metrics.heightPixels)
        assertDialogFits(texts = emptyList(), actions = listOf("Aceptar", "Cancelar"))
        rule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performScrollTo().assertIsDisplayed().assertInside(dialog)

        rule.onNode(hasText("Aceptar") and hasAnyAncestor(isDialog()), useUnmergedTree = true).performClick()
        rule.onAllNodes(isDialog()).assertCountEquals(0)
        rule.onNodeWithTag(ProfileTags.LAST_PERIOD).assertIsDisplayed()
    }

    /** R4: the export range picker on a 320 dp window at 200 %: the dialog fits and its actions are fully visible. */
    @Test
    fun exportRangePickerFitsWithLargeDeviceFont() {
        rule.setMareaApp(container)
        rule.awaitTag(HomeTags.EXPORT)
        rule.onNodeWithTag(HomeTags.EXPORT).performScrollTo().performClick()
        rule.awaitTag(ExportTags.FROM)
        rule.onNodeWithTag(ExportTags.FROM).performScrollTo().performClick()
        rule.waitUntil(5_000L) { rule.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }

        val size = rule.onNode(isDialog()).fetchSemanticsNode().size
        val metrics = ApplicationProvider.getApplicationContext<Context>().resources.displayMetrics
        assertTrue("dialog ${size.width} px is wider than the window", size.width <= metrics.widthPixels)
        assertTrue("dialog ${size.height} px is taller than the window", size.height <= metrics.heightPixels)
        assertDialogFits(texts = emptyList(), actions = listOf("Aceptar", "Cancelar"))

        rule.onNode(hasText("Cancelar") and hasAnyAncestor(isDialog()), useUnmergedTree = true).performClick()
        rule.onAllNodes(isDialog()).assertCountEquals(0)
    }

    private fun openReminderEditor(existing: Boolean) {
        if (existing) runBlocking { container.reminders.save(Reminder("r-1", "Paseo", listOf(510), listOf(1), AlertOffset.AT_TIME)) }
        rule.setMareaApp(container)
        rule.awaitTag(NavTags.SETTINGS)
        rule.onNodeWithTag(NavTags.SETTINGS).performClick()
        rule.awaitTag(SettingsTags.REMINDERS)
        rule.onNodeWithTag(SettingsTags.REMINDERS).performScrollTo().performClick()
        if (existing) {
            rule.awaitTag(RemindersTags.reminder("r-1"))
            rule.onNodeWithTag(RemindersTags.reminder("r-1")).performScrollTo().performClick()
        } else {
            rule.awaitTag(RemindersTags.ADD)
            rule.onNodeWithTag(RemindersTags.ADD).performScrollTo().performClick()
        }
        rule.awaitTag(ReminderEditorTags.ADD_TIME)
    }

    /** S2: deleting a reminder asks first; the dialog fits at 200 % and its actions are fully visible. */
    @Test
    fun reminderDeleteConfirmationFitsWithLargeDeviceFont() {
        openReminderEditor(existing = true)
        rule.awaitTag(ReminderEditorTags.DELETE)
        rule.onNodeWithTag(ReminderEditorTags.DELETE).performScrollTo().performClick()
        rule.awaitTag(ReminderEditorTags.DELETE_CONFIRM)

        assertDialogFits(
            texts = listOf("¿Eliminar este recordatorio?", "Dejarás de recibir sus avisos. Lo que ya marcaste como hecho se conserva."),
            actions = listOf("Eliminar", "Cancelar"),
        )
    }

    /** S2: the time picker on a 320 dp window at 200 %: the dialog fits, its fields are reachable and its actions visible. */
    @Test
    fun reminderTimePickerFitsWithLargeDeviceFont() {
        openReminderEditor(existing = false)
        rule.onNodeWithTag(ReminderEditorTags.ADD_TIME).performScrollTo().performClick()
        rule.waitUntil(5_000L) { rule.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }

        val dialog = rule.onNode(isDialog())
        val size = dialog.fetchSemanticsNode().size
        val metrics = ApplicationProvider.getApplicationContext<Context>().resources.displayMetrics
        assertTrue("dialog is wider than the window", size.width <= metrics.widthPixels)
        assertTrue("dialog is taller than the window", size.height <= metrics.heightPixels)
        assertDialogFits(texts = listOf("Hora 1"), actions = listOf("Aceptar", "Cancelar"))
        rule.onNodeWithTag(TimePickerTags.FIELD).performScrollTo().assertIsDisplayed().assertInside(dialog).assertContentDescriptionContains("Hora 1")
        rule.onNode(hasText("09:00") and hasAnyAncestor(isDialog()), useUnmergedTree = true).assertTextFits().assertInside(dialog)

        // A time out of range cannot be accepted; a valid one can.
        rule.onNodeWithTag(TimePickerTags.FIELD).performTextReplacement("24:00")
        rule.onNodeWithTag(TimePickerTags.CONFIRM).assertIsNotEnabled()
        rule.onNodeWithTag(TimePickerTags.FIELD).performTextReplacement("21:15")
        rule.onNodeWithTag(TimePickerTags.CONFIRM).assertIsEnabled().performClick()
        rule.onAllNodes(isDialog()).assertCountEquals(0)
        rule.awaitTag(ReminderEditorTags.time(21 * 60 + 15))
    }
}
