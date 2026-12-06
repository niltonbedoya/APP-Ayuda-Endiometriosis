package com.ayudaendo.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.domain.port.GatewayFailure
import com.ayudaendo.app.domain.workout.MovementDay
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.fakes.pick
import com.ayudaendo.app.fakes.samplePlan
import com.ayudaendo.app.fakes.sampleProfile
import com.ayudaendo.app.R
import com.ayudaendo.app.ui.navigation.NavTags
import com.ayudaendo.app.ui.screens.infusions.InfusionCopy
import com.ayudaendo.app.ui.screens.infusions.InfusionsTags
import com.ayudaendo.app.ui.screens.calendar.CalendarTags
import com.ayudaendo.app.ui.screens.checkin.CheckInTags
import com.ayudaendo.app.ui.screens.export.ExportScreen
import com.ayudaendo.app.ui.screens.export.ExportTags
import com.ayudaendo.app.ui.screens.export.ExportUiState
import com.ayudaendo.app.ui.screens.export.NoExportActions
import com.ayudaendo.app.ui.screens.help.HelpScreen
import com.ayudaendo.app.ui.screens.help.HelpTags
import com.ayudaendo.app.ui.screens.home.HomeTags
import com.ayudaendo.app.ui.screens.notes.DayNoteTags
import com.ayudaendo.app.ui.screens.movement.MovementScreen
import com.ayudaendo.app.ui.screens.movement.MovementTags
import com.ayudaendo.app.ui.screens.movement.MovementUiState
import com.ayudaendo.app.ui.screens.movement.NoMovementActions
import com.ayudaendo.app.ui.screens.nutrition.NoNutritionActions
import com.ayudaendo.app.ui.screens.nutrition.NutritionScreen
import com.ayudaendo.app.ui.screens.nutrition.NutritionTags
import com.ayudaendo.app.ui.screens.nutrition.NutritionUiState
import com.ayudaendo.app.ui.screens.nutrition.PlanProposal
import com.ayudaendo.app.ui.screens.onboarding.ConsentTags
import com.ayudaendo.shared.consent.ConsentDocument
import com.ayudaendo.app.ui.screens.onboarding.ProfileTags
import com.ayudaendo.app.ui.screens.reminders.NoReminderEditorActions
import com.ayudaendo.app.ui.screens.reminders.NoRemindersActions
import com.ayudaendo.app.ui.screens.reminders.NotificationNote
import com.ayudaendo.app.ui.screens.reminders.ReminderEditorScreen
import com.ayudaendo.app.ui.screens.reminders.ReminderEditorTags
import com.ayudaendo.app.ui.screens.reminders.ReminderEditorUiState
import com.ayudaendo.app.ui.screens.reminders.NoReminderExportActions
import com.ayudaendo.app.ui.screens.reminders.ReminderExportScreen
import com.ayudaendo.app.ui.screens.reminders.ReminderExportTags
import com.ayudaendo.app.ui.screens.reminders.ReminderExportUiState
import com.ayudaendo.app.ui.screens.reminders.ReminderLabels
import com.ayudaendo.app.ui.screens.reminders.RemindersScreen
import com.ayudaendo.app.ui.screens.reminders.RemindersTags
import com.ayudaendo.app.ui.screens.reminders.RemindersUiState
import com.ayudaendo.app.ui.screens.settings.SettingsTags
import com.ayudaendo.shared.reminder.AlertOffset
import com.ayudaendo.shared.reminder.DayItem
import com.ayudaendo.shared.reminder.Reminder
import com.ayudaendo.shared.reminder.ReminderError
import com.ayudaendo.shared.reminder.ReminderLog
import com.ayudaendo.shared.reminder.ReminderLogEntry
import com.ayudaendo.shared.reminder.ReminderSchedule
import androidx.test.core.app.ApplicationProvider
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.export.ExportDay
import com.ayudaendo.shared.infusion.InfusionCatalog
import com.ayudaendo.shared.infusion.InfusionGroup
import com.ayudaendo.shared.model.FlowLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.ReplaceTarget
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.nutrition.withDeviceGroceryList
import com.ayudaendo.shared.workout.ExerciseCatalog
import com.ayudaendo.shared.workout.PersonalizeNotice
import com.ayudaendo.shared.workout.SetTimerState
import com.ayudaendo.shared.workout.TimerPhase
import com.ayudaendo.shared.workout.TimerPlan
import com.ayudaendo.shared.workout.toSession
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * S7 "menus inside their boxes, nothing oversized": a small phone (320 × 568 dp) at 200 % font
 * scale. Every primary action must be reachable by scrolling, stay inside the screen and render its
 * label without clipping; bottom-navigation labels must fit inside their items.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h568dp")
class UiFitTest {
    @get:Rule
    val rule = createComposeRule()

    private val container = TestAppContainer()

    @After
    fun closeDatabase() = container.database.close()

    private fun assertActionFits(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule)
    }

    private fun assertButtonLabelFits(text: String) {
        rule.onNodeWithText(text, useUnmergedTree = true).assertTextFits().assertHorizontallyInside(rule)
    }

    /** The sheet is a separate window, so [assertHorizontallyInside] (one root) does not apply: 320 dp is the screen. */
    private fun SemanticsNodeInteraction.assertInsideScreenWidth(): SemanticsNodeInteraction {
        val bounds = fetchSemanticsNode().boundsInWindow
        assertTrue("node $bounds exceeds the 320 dp screen", bounds.left >= 0f && bounds.right <= 320f + 1f)
        return this
    }

    private fun assertNavigationFits() {
        listOf(
            NavTags.HOME to "Hoy",
            NavTags.CALENDAR to "Calendario",
            NavTags.NUTRITION to "Menús",
            NavTags.MOVEMENT to "Ejercicios",
            NavTags.MOTIVATION to "Motivación",
        ).forEach { (tag, label) ->
            val item = rule.onNodeWithTag(tag).assertIsDisplayed().assertHorizontallyInside(rule).assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
            rule.onNode(hasText(label) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true)
                .assertIsDisplayed()
                .assertTextFits()
                .assertInside(item)
        }
    }

    @Test
    fun homeFitsWithLargeText() {
        container.onboarded()
        rule.setMareaApp(container, fontScale = LARGE_FONT_SCALE)
        rule.awaitTag(HomeTags.CHECK_IN)

        rule.onNodeWithTag(HomeTags.RING).assertHorizontallyInside(rule)
        assertActionFits(HomeTags.CHECK_IN)
        assertButtonLabelFits("Registrar cómo estoy")
        // S4: the visible path to today's note fits at 320 dp and 200 % and is at least 48 dp tall.
        assertActionFits(HomeTags.TODAY_NOTE)
        rule.onNodeWithTag(HomeTags.TODAY_NOTE).assertHeightIsAtLeast(48.dp)
        assertButtonLabelFits("Nota de hoy")
        assertNavigationFits()
    }

    @Test
    fun theDayNoteSheetFitsWithLargeText() {
        container.onboarded()
        runBlocking { container.dayNotes.save(TODAY, "Una nota con varias palabras para comprobar que el texto nunca se corta") }
        rule.setMareaApp(container, fontScale = LARGE_FONT_SCALE)
        rule.awaitTag(HomeTags.TODAY_NOTE)
        rule.onNodeWithTag(HomeTags.TODAY_NOTE).performScrollTo().performClick()
        rule.awaitTag(DayNoteTags.DELETE)

        listOf(DayNoteTags.FIELD, DayNoteTags.SAVE, DayNoteTags.DELETE, DayNoteTags.CLOSE).forEach { tag ->
            rule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertInsideScreenWidth().assertHeightIsAtLeast(48.dp)
        }
        rule.onNodeWithTag(DayNoteTags.TITLE).assertInsideScreenWidth().assertTextFits()
        // The sheet is its own window, so the labels are checked for clipping only.
        rule.onNodeWithText("Guardar", useUnmergedTree = true).assertTextFits()
        rule.onNodeWithText("Borrar nota", useUnmergedTree = true).assertTextFits()
    }

    @Test
    fun theCalendarNoteButtonFitsWithLargeText() {
        container.onboarded()
        rule.setMareaApp(container, fontScale = LARGE_FONT_SCALE)
        rule.awaitTag(NavTags.CALENDAR)
        rule.onNodeWithTag(NavTags.CALENDAR).performClick()
        rule.awaitTag(CalendarTags.GRID)
        rule.onNodeWithTag(CalendarTags.day(TODAY)).performScrollTo().performClick()
        rule.awaitTag(CalendarTags.NOTE_BUTTON)

        rule.onNodeWithTag(CalendarTags.NOTE_BUTTON).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule).assertHeightIsAtLeast(48.dp)
        assertButtonLabelFits("Añadir nota")
    }

    @Test
    fun homeForecastFitsWithLargeText() {
        container.onboarded()
        // Overdue, low confidence and projected status: every forecast line Home can show at once.
        runBlocking { container.profiles.save(sampleProfile(lastPeriodStart = TODAY.minusDays(40))) }
        rule.setMareaApp(container, fontScale = LARGE_FONT_SCALE)
        rule.awaitTag(HomeTags.RISK_WINDOW)

        listOf(HomeTags.PHASE, HomeTags.OVERDUE, HomeTags.RISK_WINDOW, HomeTags.LOW_CONFIDENCE).forEach { tag ->
            rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule).assertTextFits()
        }
        rule.onNodeWithText("Previsto para hoy", useUnmergedTree = true).performScrollTo().assertTextFits().assertHorizontallyInside(rule)
        rule.onNodeWithTag(HomeTags.STATUS).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule)
        rule.onNodeWithTag(HomeTags.RING).assertHorizontallyInside(rule)
        assertActionFits(HomeTags.CHECK_IN)
        assertButtonLabelFits("Registrar cómo estoy")
        assertNavigationFits()
    }

    @Test
    fun checkInFitsWithLargeText() {
        container.onboarded()
        rule.setMareaApp(container, fontScale = LARGE_FONT_SCALE)
        rule.awaitTag(HomeTags.CHECK_IN)
        rule.onNodeWithTag(HomeTags.CHECK_IN).performScrollTo().performClick()
        rule.awaitTag(CheckInTags.SAVE)

        rule.onNodeWithText("10").performScrollTo().assertHorizontallyInside(rule).performClick()
        rule.onNodeWithText("Sin energía").performScrollTo().assertHorizontallyInside(rule).assertTextFits()
        rule.onNodeWithText("Empapo una compresa o tampón en una hora").performScrollTo().assertHorizontallyInside(rule).assertTextFits()
        assertActionFits(CheckInTags.SAVE)
        assertButtonLabelFits("Guardar")
    }

    @Test
    fun calendarDayCellsAreTaggedLabelledAndAtLeast48dpTall() {
        container.onboarded()
        rule.setMareaApp(container)
        rule.awaitTag(NavTags.CALENDAR)
        rule.onNodeWithTag(NavTags.CALENDAR).performClick()
        rule.awaitTag(CalendarTags.GRID)

        // Seven columns at 320 dp cannot all be 48 dp wide: width is the documented exception, height is not.
        val cell = rule.onNodeWithTag(CalendarTags.day(TODAY)).assertIsDisplayed().assertHorizontallyInside(rule)
        cell.assertHeightIsAtLeast(48.dp)
        cell.assert(hasContentDescription("sin registro", substring = true))
        cell.assertHasClickAction()
    }

    @Test
    fun theCalendarTitleStaysPinnedBelowTheStatusBarWhileTheMonthScrolls() {
        container.onboarded()
        rule.setMareaApp(container, fontScale = LARGE_FONT_SCALE)
        rule.awaitTag(NavTags.CALENDAR)
        rule.onNodeWithTag(NavTags.CALENDAR).performClick()
        rule.awaitTag(CalendarTags.GRID)

        val title = rule.onNode(hasText("Calendario") and isHeading())
        val before = title.getUnclippedBoundsInRoot()
        rule.onNodeWithText("Día de descanso", useUnmergedTree = true).performScrollTo()

        // S1: the title never scrolls under the status bar; it stays whole at the top of the screen.
        assertEquals(before.top, title.getUnclippedBoundsInRoot().top)
        title.assertIsDisplayed().assertTextFits()
    }

    @Test
    fun calendarAndSettingsFitWithLargeText() {
        container.onboarded()
        rule.setMareaApp(container, fontScale = LARGE_FONT_SCALE)
        rule.awaitTag(NavTags.CALENDAR)

        rule.onNodeWithTag(NavTags.CALENDAR).performClick()
        rule.awaitTag(CalendarTags.GRID)
        rule.onNodeWithTag(CalendarTags.GRID).assertHorizontallyInside(rule)
        rule.onNodeWithTag(CalendarTags.PREVIOUS).assertIsDisplayed().assertHorizontallyInside(rule)
        rule.onNodeWithTag(CalendarTags.NEXT).assertIsDisplayed().assertHorizontallyInside(rule)
        rule.onNodeWithText("Día de descanso", useUnmergedTree = true).performScrollTo().assertTextFits()
        assertNavigationFits()

        rule.onNodeWithTag(NavTags.SETTINGS).performClick()
        rule.awaitTag(SettingsTags.ERASE)
        // Ajustes is a pushed screen: no bar, a 48 dp back button that fits at 320 dp and 200 %.
        rule.onNodeWithContentDescription("Volver").assertIsDisplayed().assertHorizontallyInside(rule).assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        assertActionFits(SettingsTags.REMINDER)
        assertActionFits(SettingsTags.REMINDERS)
        assertButtonLabelFits("Abrir recordatorios")
        assertActionFits(SettingsTags.ERASE)
        assertButtonLabelFits("Borrar todos mis datos")
        assertButtonLabelFits("Leer el consentimiento")
        rule.onNodeWithText(
            "Tus datos de salud están cifrados y solo en este teléfono. Solo cuando pides un menú, cambias un plato o personalizas tu sesión de movimiento se envía un " +
                "resumen mínimo sin tu nombre ni tus notas (al cambiar un plato, también tu menú y el mensaje que escribas) a nuestro " +
                "servidor, que no guarda nada y lo pasa a un servicio externo de inteligencia artificial para prepararlo.",
            useUnmergedTree = true,
        ).performScrollTo().assertTextFits().assertHorizontallyInside(rule)
    }

    @Test
    fun onboardingFitsWithLargeText() {
        rule.setMareaApp(container, fontScale = LARGE_FONT_SCALE)
        rule.awaitTag(ConsentTags.ACCEPT)
        assertActionFits(ConsentTags.ACCEPT)
        assertButtonLabelFits("Aceptar y continuar")
        // Consent v5: each document's link and its checkbox fit at 320 dp with font scale 2.0, as 48 dp targets.
        for (document in ConsentDocument.entries) {
            rule.onNodeWithTag(ConsentTags.link(document)).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule)
                .assertHeightIsAtLeast(48.dp)
            rule.onNodeWithTag(ConsentTags.check(document)).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule)
                .assertHeightIsAtLeast(48.dp)
        }
        listOf(
            "Leer el aviso completo en el navegador",
            "Leer los términos completos en el navegador",
            "Leer la política de privacidad completa en el navegador",
            "He leído y acepto los términos de uso.",
        ).forEach { label -> rule.onNodeWithText(label, useUnmergedTree = true).performScrollTo().assertTextFits().assertHorizontallyInside(rule) }
    }

    @Test
    fun profileFitsWithLargeText() {
        container.onboarded()
        rule.setMareaApp(container, fontScale = LARGE_FONT_SCALE)
        rule.awaitTag(NavTags.SETTINGS)
        rule.onNodeWithTag(NavTags.SETTINGS).performClick()
        rule.awaitText("Editar perfil")
        rule.onNodeWithText("Editar perfil").performScrollTo().performClick()
        rule.awaitTag(ProfileTags.SAVE)

        assertActionFits(ProfileTags.LAST_PERIOD)
        rule.onNodeWithContentDescription("Sumar un día a Duración media de tu ciclo")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHorizontallyInside(rule)
        rule.onNodeWithText("28 días").assertTextFits().assertHorizontallyInside(rule)
        assertActionFits(ProfileTags.SAVE)
        assertButtonLabelFits("Guardar cambios")
    }

private fun setNutrition(state: NutritionUiState) {
        rule.setContent {
            WithFontScale(LARGE_FONT_SCALE) {
                MareaTheme { NutritionScreen(state, NoNutritionActions, contentPadding = PaddingValues()) }
            }
        }
    }

    @Test
    fun nutritionIntroFitsWithLargeText() {
        container.onboarded()
        rule.setMareaApp(container, fontScale = LARGE_FONT_SCALE)
        rule.awaitTag(NavTags.NUTRITION)
        rule.onNodeWithTag(NavTags.NUTRITION).performClick()
        rule.awaitTag(NutritionTags.GENERATE)

        assertActionFits(NutritionTags.BATCH)
        rule.onNodeWithText("Cocinar por lotes", useUnmergedTree = true).performScrollTo().assertTextFits().assertHorizontallyInside(rule)
        assertActionFits(NutritionTags.GENERATE)
        assertButtonLabelFits("Crear mi menú de 7 días")
        rule.onNodeWithText("(actualmente, Google Gemini)", substring = true, useUnmergedTree = true)
            .performScrollTo().assertTextFits().assertHorizontallyInside(rule)
        assertNavigationFits()
    }

    /** S10: the Infusiones card and screen at 320 dp and 200 %: the card is a 48 dp target, every card and its texts fit. */
    @Test
    fun infusionsFitWithLargeText() {
        container.onboarded()
        rule.setMareaApp(container, fontScale = LARGE_FONT_SCALE)
        rule.awaitTag(NavTags.NUTRITION)
        rule.onNodeWithTag(NavTags.NUTRITION).performClick()
        rule.awaitTag(NutritionTags.INFUSIONS)
        assertActionFits(NutritionTags.INFUSIONS)
        rule.onNodeWithTag(NutritionTags.INFUSIONS).assertHeightIsAtLeast(48.dp)
        rule.onNodeWithTag(NutritionTags.INFUSIONS).performClick()
        rule.awaitTag(InfusionsTags.SCREEN)

        val resources = ApplicationProvider.getApplicationContext<android.content.Context>().resources
        InfusionGroup.entries.forEach { group ->
            rule.onNode(hasText(resources.getString(InfusionCopy.group(group))) and isHeading()).performScrollTo().assertTextFits().assertHorizontallyInside(rule)
        }
        InfusionCatalog.DEFAULT.infusions.forEach { infusion ->
            val card = hasTestTag(InfusionsTags.card(infusion.id))
            rule.onNode(card).performScrollTo().assertHorizontallyInside(rule)
            val texts = listOf(resources.getString(InfusionCopy.name(infusion.id)!!), resources.getString(InfusionCopy.taste(infusion.id)!!)) +
                resources.getStringArray(InfusionCopy.steps(infusion.id)!!).mapIndexed { i, step -> "${i + 1}. $step" } +
                resources.getString(R.string.infusions_steep, infusion.steepMinutes)
            texts.forEach { text ->
                rule.onNode(hasText(text) and hasAnyAncestor(card), useUnmergedTree = true).performScrollTo().assertTextFits().assertHorizontallyInside(rule)
            }
        }
        rule.onNodeWithText(resources.getString(R.string.infusions_footer), useUnmergedTree = true).performScrollTo().assertTextFits().assertHorizontallyInside(rule)
    }

    @Test
    fun nutritionProposalFitsWithLargeText() {
        setNutrition(
            NutritionUiState(
                loading = false,
                proposal = PlanProposal(samplePlan().withDeviceGroceryList(), ReplaceTarget(2, 1)),
            ),
        )

        rule.onNodeWithTag(NutritionTags.meal(2, 1)).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule)
        rule.onNodeWithTag(NutritionTags.CHANGED_LABEL, useUnmergedTree = true).performScrollTo().assertTextFits().assertHorizontallyInside(rule)
        rule.onAllNodesWithText("Salmón al horno con calabacín y arroz integral", useUnmergedTree = true)[0]
            .performScrollTo().assertTextFits().assertHorizontallyInside(rule)
        rule.onAllNodesWithText("Sin lácteos ni caseína", useUnmergedTree = true)[0].performScrollTo().assertTextFits().assertHorizontallyInside(rule)
        rule.onNodeWithText("La calabaza y la pera están en temporada en otoño.", useUnmergedTree = true).performScrollTo().assertTextFits()
        assertActionFits(NutritionTags.ACCEPT)
        assertButtonLabelFits("Usar este menú")
        assertActionFits(NutritionTags.DISCARD)
        assertButtonLabelFits("Mantener mi menú actual")
    }

    @Test
    fun nutritionActivePlanAndGroceryListFitWithLargeText() {
        container.onboarded()
        runBlocking { container.nutritionPlans.saveActive(samplePlan().withDeviceGroceryList()) }
        rule.setMareaApp(container, fontScale = LARGE_FONT_SCALE)
        rule.awaitTag(NavTags.NUTRITION)
        rule.onNodeWithTag(NavTags.NUTRITION).performClick()
        rule.awaitTag(NutritionTags.ACTIVE)

        rule.onNodeWithTag(NutritionTags.meal(7, 2)).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule).assertHeightIsAtLeast(48.dp)
        val plan = runBlocking { container.nutritionPlans.getActive()!! }
        plan.groceryList.forEach { item ->
            rule.onNodeWithTag(NutritionTags.grocery(item)).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule).assertHeightIsAtLeast(48.dp)
        }
        rule.onNodeWithText("Aceite de oliva virgen extra ·", substring = true, useUnmergedTree = true).performScrollTo().assertTextFits().assertHorizontallyInside(rule)
        rule.onNodeWithText("Verduras y hortalizas", useUnmergedTree = true).performScrollTo().assertTextFits()
        assertActionFits(NutritionTags.GENERATE)
        assertButtonLabelFits("Crear un menú nuevo")
        assertNavigationFits()
    }

    @Test
    fun nutritionFailureAndWorkingStatesFitWithLargeText() {
        setNutrition(NutritionUiState(loading = false, active = samplePlan().withDeviceGroceryList(), failure = GatewayFailure.TIMEOUT, replaceUnchanged = true))

        rule.onNodeWithText("Está tardando más de lo normal. Inténtalo de nuevo en un rato.", useUnmergedTree = true).performScrollTo().assertTextFits()
        rule.onNodeWithText("No hemos podido cambiar el plato ahora. Tu menú sigue igual.", useUnmergedTree = true).performScrollTo().assertTextFits()
        assertActionFits(NutritionTags.RETRY)
        assertButtonLabelFits("Reintentar")
    }

    private fun setMovement(state: MovementUiState) {
        rule.setContent {
            WithFontScale(LARGE_FONT_SCALE) {
                MareaTheme { MovementScreen(state, NoMovementActions, onCheckIn = {}, contentPadding = PaddingValues()) }
            }
        }
    }

    private fun assertTargetFits(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule).assertHeightIsAtLeast(48.dp)
    }

    private fun assertExerciseCardsFit(ids: List<String>) {
        ids.forEach { id ->
            rule.onNodeWithTag(MovementTags.exercise(id)).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule)
            // At 200 % a card can be taller than the viewport, so each line is scrolled into view on its own.
            listOf(MovementTags.exerciseName(id), MovementTags.exerciseDose(id)).forEach { tag ->
                rule.onNode(hasTestTag(tag), useUnmergedTree = true).performScrollTo().assertIsDisplayed().assertTextFits().assertHorizontallyInside(rule)
            }
            rule.onNode(hasTestTag(MovementTags.exerciseIllustration(id)), useUnmergedTree = true).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule)
            assertTargetFits(MovementTags.start(id))
            rule.onNode(hasText("Empezar") and hasAnyAncestor(hasTestTag(MovementTags.start(id))), useUnmergedTree = true).assertTextFits()
        }
    }

    /** S7 + S8 at 320 dp and 200 %: the avatar buttons, the note and every category header fit and keep 48 dp targets. */
    @Test
    fun exploreByTypeAndTheAvatarFitWithLargeText() {
        setMovement(MovementUiState(loading = false, day = MovementDay(TODAY, TrafficLight.RED, aiConsent = true)))

        assertTargetFits(MovementTags.AVATAR_CHOOSE)
        assertButtonLabelFits("Elegir foto")
        rule.onNodeWithTag(MovementTags.EXPLORE_NOTE).performScrollTo().assertTextFits().assertHorizontallyInside(rule)
        com.ayudaendo.shared.model.ExerciseCategory.entries.forEach { assertTargetFits(MovementTags.categoryHeader(it.name)) }
        rule.onNodeWithTag(MovementTags.categoryReason("STRENGTH")).performScrollTo().assertTextFits().assertHorizontallyInside(rule)
    }

    @Test
    fun movementWithoutACheckInFitsWithLargeText() {
        container.onboarded()
        rule.setMareaApp(container, fontScale = LARGE_FONT_SCALE)
        rule.awaitTag(NavTags.MOVEMENT)
        rule.onNodeWithTag(NavTags.MOVEMENT).performClick()
        rule.awaitTag(MovementTags.SESSION)

        rule.onNodeWithText("Aún no has registrado cómo estás hoy", useUnmergedTree = true).performScrollTo().assertTextFits().assertHorizontallyInside(rule)
        assertActionFits(MovementTags.CHECK_IN)
        assertButtonLabelFits("Registrar cómo estoy")
        rule.onNodeWithTag(MovementTags.GUIDANCE, useUnmergedTree = true).performScrollTo().assertTextFits().assertHorizontallyInside(rule)
        rule.onNodeWithTag(MovementTags.STOP, useUnmergedTree = true).performScrollTo().assertTextFits().assertHorizontallyInside(rule)
        rule.onNodeWithTag(MovementTags.PERSONALIZE_UNAVAILABLE, useUnmergedTree = true).performScrollTo().assertTextFits().assertHorizontallyInside(rule)
        assertExerciseCardsFit(ExerciseCatalog.DEFAULT.defaultSessions.getValue(Modality.GENTLE))
        assertNavigationFits()
    }

    @Test
    fun movementPersonalizedWithNoticeFitsWithLargeText() {
        val day = MovementDay(TODAY, TrafficLight.GREEN, aiConsent = true)
        val ids = ExerciseCatalog.DEFAULT.exercises.filter { it.modality == Modality.STRENGTH }.map { it.id }
        setMovement(
            MovementUiState(
                loading = false,
                day = day,
                session = ids.map { ExerciseCatalog.DEFAULT.byId(it)!! }.map { pick(it.id, sets = it.maxSets) }.toSession(ExerciseCatalog.DEFAULT),
                personalized = true,
                notice = PersonalizeNotice.TIMEOUT,
            ),
        )

        rule.onNodeWithTag(MovementTags.DAY).performScrollTo().assertHorizontallyInside(rule)
        rule.onNodeWithText("Buen día", useUnmergedTree = true).performScrollTo().assertTextFits()
        rule.onNodeWithText("Está tardando más de lo normal. Seguimos con la sesión de hoy.", useUnmergedTree = true).performScrollTo().assertTextFits()
        assertActionFits(MovementTags.DISMISS)
        assertButtonLabelFits("Entendido")
        assertActionFits(MovementTags.PERSONALIZE)
        assertButtonLabelFits("Personalizar")
        rule.onNodeWithText("(actualmente, Google Gemini)", substring = true, useUnmergedTree = true).performScrollTo().assertTextFits().assertHorizontallyInside(rule)
        assertActionFits(MovementTags.USE_DEFAULT)
        assertButtonLabelFits("Volver a la sesión de hoy")
        assertExerciseCardsFit(ids)
    }

    @Test
    fun movementTimerFitsWithLargeText() {
        val plan = ExerciseCatalog.DEFAULT.byId("dead_bug")!!.let { TimerPlan(it.id, it.maxSets, it.dose.kind, it.dose.amount, it.restSeconds) }
        val day = MovementDay(TODAY, TrafficLight.YELLOW, aiConsent = true)
        val states = listOf(
            SetTimerState(plan, set = 1, phase = TimerPhase.WORK, remainingSeconds = null),
            SetTimerState(plan, set = 3, phase = TimerPhase.REST, remainingSeconds = 45, paused = true),
            SetTimerState(plan, set = 4, phase = TimerPhase.FINISHED, remainingSeconds = null),
        )
        var shown by mutableStateOf(states.first())
        rule.setContent {
            WithFontScale(LARGE_FONT_SCALE) {
                MareaTheme {
                    MovementScreen(
                        MovementUiState(loading = false, day = day, session = emptyList(), timer = shown),
                        NoMovementActions,
                        onCheckIn = {},
                        contentPadding = PaddingValues(),
                    )
                }
            }
        }

        rule.onNodeWithText("Bicho muerto", useUnmergedTree = true).assertTextFits().assertHorizontallyInside(rule)
        rule.onNodeWithTag(MovementTags.TIMER_ILLUSTRATION, useUnmergedTree = true).assertHorizontallyInside(rule)
        rule.onNodeWithTag(MovementTags.TIMER_SET, useUnmergedTree = true).assertTextFits().assertHorizontallyInside(rule)
        rule.onNodeWithTag(MovementTags.TIMER_PHASE, useUnmergedTree = true).assertTextFits().assertHorizontallyInside(rule)
        listOf(MovementTags.TIMER_SET_DONE, MovementTags.TIMER_PAUSE, MovementTags.TIMER_FINISH).forEach(::assertTargetFits)
        assertButtonLabelFits("Serie hecha")

        shown = states[1]
        rule.onNodeWithText("En pausa", substring = true, useUnmergedTree = true).assertTextFits()
        rule.onNodeWithTag(MovementTags.TIMER_SECONDS, useUnmergedTree = true).assertTextFits().assertHorizontallyInside(rule)
        listOf(MovementTags.TIMER_RESUME, MovementTags.TIMER_SKIP_REST, MovementTags.TIMER_FINISH).forEach(::assertTargetFits)
        assertButtonLabelFits("Saltar descanso")

        shown = states[2]
        rule.onNodeWithText("Has terminado este ejercicio", useUnmergedTree = true).assertTextFits().assertHorizontallyInside(rule)
        assertTargetFits(MovementTags.TIMER_CLOSE)
        assertButtonLabelFits("Volver a la sesión")
    }

    private fun setExport(state: ExportUiState) {
        rule.setContent { WithFontScale(LARGE_FONT_SCALE) { MareaTheme { ExportScreen(state, NoExportActions, PaddingValues()) } } }
    }

    private fun assertMessageFits(tag: String) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule).assertTextFits()
    }

    /** R4: "Exportar mis registros" at 320 dp and 200 %: both ranges, both actions and every message fit. */
    @Test
    fun exportFitsWithLargeText() {
        val row = ExportDay(Math.toIntExact(TODAY.toEpochDay()), CheckIn(3, 3, 1, FlowLevel.LIGHT), TrafficLight.GREEN, null)
        setExport(ExportUiState(today = TODAY, from = TODAY.minusDays(89), to = TODAY, loading = false, rows = listOf(row), exportFailed = true))

        listOf(ExportTags.FROM, ExportTags.TO, ExportTags.PDF, ExportTags.CSV).forEach(::assertTargetFits)
        assertButtonLabelFits("Exportar PDF")
        assertButtonLabelFits("Exportar CSV")
        assertMessageFits(ExportTags.EXPORT_FAILED)
        assertMessageFits(ExportTags.SHARE_NOTE)
    }

    @Test
    fun exportMessagesFitWithLargeText() {
        var shown by mutableStateOf(ExportUiState(today = TODAY, from = TODAY.minusDays(89), to = TODAY, loading = false))
        rule.setContent { WithFontScale(LARGE_FONT_SCALE) { MareaTheme { ExportScreen(shown, NoExportActions, PaddingValues()) } } }
        assertMessageFits(ExportTags.EMPTY)

        shown = shown.copy(from = TODAY, to = TODAY.minusDays(1))
        assertMessageFits(ExportTags.RANGE_INVALID)

        shown = shown.copy(from = TODAY.minusDays(1), to = TODAY, failed = true)
        assertMessageFits(ExportTags.UNAVAILABLE)
    }

    private fun setReminders(state: RemindersUiState) {
        rule.setContent { WithFontScale(LARGE_FONT_SCALE) { MareaTheme { RemindersScreen(state, NotificationNote.OFF, NoRemindersActions, PaddingValues()) } } }
    }

    /** S2, S3: "Recordatorios" at 320 dp and 200 %: both notes, "Hecho", "Deshacer", a long name and every action fit. */
    @Test
    fun remindersFitWithLargeText() {
        val reminder = Reminder("r-1", LONG_REMINDER_NAME, listOf(510, 1_200), listOf(1, 3, 6), AlertOffset.MIN_60)
        val day = Math.toIntExact(TODAY.toEpochDay())
        val (morning, evening) = ReminderSchedule.dayOccurrences(listOf(reminder), day)
        val items = listOf(DayItem(morning, ReminderLog.entry(morning, day, 515)), DayItem(evening, null))
        setReminders(RemindersUiState(TODAY, loading = false, todayItems = items, reminders = listOf(reminder), exactAlarmsAllowed = false))

        listOf(
            RemindersTags.EXACT_OPEN,
            RemindersTags.undo(morning.key),
            RemindersTags.done(evening.key),
            RemindersTags.reminder("r-1"),
            RemindersTags.ADD,
            RemindersTags.EXPORT,
        ).forEach(::assertTargetFits)
        listOf("Hecho", "Deshacer", "Añadir recordatorio", "Exportar recordatorios", "Permitir avisos a la hora exacta")
            .forEach(::assertButtonLabelFits)
        assertMessageFits(RemindersTags.marked(morning.key))
        rule.onAllNodesWithText(LONG_REMINDER_NAME, useUnmergedTree = true).fetchSemanticsNodes().indices.forEach { index ->
            rule.onAllNodesWithText(LONG_REMINDER_NAME, useUnmergedTree = true)[index].performScrollTo().assertTextFits().assertHorizontallyInside(rule)
        }
    }

    @Test
    fun remindersMessagesFitWithLargeText() {
        var shown by mutableStateOf(RemindersUiState(TODAY, loading = false))
        rule.setContent { WithFontScale(LARGE_FONT_SCALE) { MareaTheme { RemindersScreen(shown, NotificationNote.OFF, NoRemindersActions, PaddingValues()) } } }
        assertMessageFits(RemindersTags.TODAY_EMPTY)
        assertMessageFits(RemindersTags.LIST_EMPTY)
        rule.onNodeWithText(
            "Las notificaciones de Marea están desactivadas. Puedes activarlas en los ajustes del teléfono; mientras tanto, tus recordatorios siguen aquí.",
            useUnmergedTree = true,
        )
            .performScrollTo().assertTextFits().assertHorizontallyInside(rule)

        shown = shown.copy(failed = true)
        assertMessageFits(RemindersTags.UNAVAILABLE)
    }

    /** S2: the editor at 320 dp and 200 %: the name, its counter, the times, the seven days, the alerts, every error and every action fit. */
    @Test
    fun reminderEditorFitsWithLargeText() {
        val state = ReminderEditorUiState(
            isNew = false,
            name = LONG_REMINDER_NAME,
            times = listOf(510, 1_200),
            days = listOf(1, 3),
            alertOffset = AlertOffset.MIN_10,
            errors = ReminderError.entries,
            saveFailed = true,
        )
        rule.setContent { WithFontScale(LARGE_FONT_SCALE) { MareaTheme { ReminderEditorScreen(state, NoReminderEditorActions, PaddingValues()) } } }

        (
            listOf(ReminderEditorTags.NAME, ReminderEditorTags.time(510), ReminderEditorTags.removeTime(510), ReminderEditorTags.ADD_TIME) +
                (1..7).map(ReminderEditorTags::day) +
                listOf(ReminderEditorTags.SAVE, ReminderEditorTags.DELETE, ReminderEditorTags.CANCEL)
            ).forEach(::assertTargetFits)
        (1..7).forEach { rule.onNodeWithTag(ReminderEditorTags.day(it)).assertWidthIsAtLeast(48.dp) }
        listOf("Guardar", "Eliminar recordatorio", "Cancelar", "Añadir otra hora", "08:30", "A la hora", "5 min antes", "30 min antes", "1 h antes")
            .forEach(::assertButtonLabelFits)
        listOf(ReminderEditorTags.COUNTER, ReminderEditorTags.SAVE_FAILED).forEach(::assertMessageFits)
        rule.onNodeWithTag(ReminderEditorTags.ERRORS).performScrollTo().assertHorizontallyInside(rule)
        ReminderError.entries.forEach { error ->
            rule.onNodeWithText(ApplicationProvider.getApplicationContext<android.content.Context>().let { ReminderLabels.errorText(it.resources, error) }, useUnmergedTree = true)
                .performScrollTo().assertTextFits().assertHorizontallyInside(rule)
        }
    }

    /** S4: "Exportar recordatorios" at 320 dp and 200 %: both ranges, the action and every message fit. */
    @Test
    fun reminderExportFitsWithLargeText() {
        val day = Math.toIntExact(TODAY.toEpochDay())
        val row = ReminderLogEntry("r-1", LONG_REMINDER_NAME, day, 510, day, 515)
        rule.setContent {
            WithFontScale(LARGE_FONT_SCALE) {
                MareaTheme {
                    ReminderExportScreen(
                        ReminderExportUiState(today = TODAY, from = TODAY.minusDays(89), to = TODAY, loading = false, rows = listOf(row), exportFailed = true),
                        NoReminderExportActions,
                        PaddingValues(),
                    )
                }
            }
        }

        listOf(ReminderExportTags.FROM, ReminderExportTags.TO, ReminderExportTags.PDF).forEach(::assertTargetFits)
        assertButtonLabelFits("Exportar PDF")
        assertMessageFits(ReminderExportTags.EXPORT_FAILED)
        assertMessageFits(ReminderExportTags.SHARE_NOTE)
        rule.onNodeWithText("Crea un PDF con lo que marcaste como hecho entre las fechas que elijas. Solo sale del teléfono si tú lo compartes.", useUnmergedTree = true)
            .performScrollTo().assertTextFits().assertHorizontallyInside(rule)
    }

    @Test
    fun reminderExportMessagesFitWithLargeText() {
        var shown by mutableStateOf(ReminderExportUiState(today = TODAY, from = TODAY.minusDays(89), to = TODAY, loading = false))
        rule.setContent { WithFontScale(LARGE_FONT_SCALE) { MareaTheme { ReminderExportScreen(shown, NoReminderExportActions, PaddingValues()) } } }
        assertMessageFits(ReminderExportTags.EMPTY)

        shown = shown.copy(from = TODAY, to = TODAY.minusDays(1))
        assertMessageFits(ReminderExportTags.RANGE_INVALID)

        shown = shown.copy(from = TODAY.minusDays(1), to = TODAY, failed = true)
        assertMessageFits(ReminderExportTags.UNAVAILABLE)

        shown = shown.copy(failed = false, rows = listOf(ReminderLogEntry("r-1", "Paseo", 1, 510, 1, 515)), exporting = true)
        assertMessageFits(ReminderExportTags.EXPORTING)
    }

    private companion object {
        const val LONG_REMINDER_NAME = "Paseo largo por el parque antes de cenar, con calma y sin prisa"
    }
}
