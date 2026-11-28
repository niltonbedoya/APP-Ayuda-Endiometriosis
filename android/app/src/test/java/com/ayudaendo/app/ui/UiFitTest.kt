package com.ayudaendo.app.ui

import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.domain.port.GatewayFailure
import com.ayudaendo.app.domain.workout.MovementDay
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.fakes.pick
import com.ayudaendo.app.fakes.samplePlan
import com.ayudaendo.app.fakes.sampleProfile
import com.ayudaendo.app.ui.components.Labels
import com.ayudaendo.app.ui.navigation.NavTags
import com.ayudaendo.app.ui.screens.calendar.CalendarTags
import com.ayudaendo.app.ui.screens.checkin.CheckInTags
import com.ayudaendo.app.ui.screens.emergency.EmergencyScreen
import com.ayudaendo.app.ui.screens.emergency.EmergencyTags
import com.ayudaendo.app.ui.screens.home.HomeTags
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
import com.ayudaendo.app.ui.screens.onboarding.ProfileTags
import com.ayudaendo.app.ui.screens.settings.SettingsTags
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.EmergencyReason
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
import kotlin.math.abs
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

    private fun assertNavigationFits() {
        listOf(
            NavTags.HOME to "Hoy",
            NavTags.CALENDAR to "Calendario",
            NavTags.NUTRITION to "Comida",
            NavTags.MOVEMENT to "Movimiento",
            NavTags.SETTINGS to "Ajustes",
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
        rule.onNodeWithTag(HomeTags.GUIDE).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule).assertHeightIsAtLeast(48.dp)
        assertButtonLabelFits("Guía: artículos y fichas de suplementos")
        assertNavigationFits()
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
        rule.onNodeWithText("Poco a poco").performScrollTo().assertHorizontallyInside(rule).assertTextFits()
        rule.onNodeWithText("Sin energía").performScrollTo().assertHorizontallyInside(rule).assertTextFits()
        rule.onNodeWithText("Empapo una compresa o tampón en una hora").performScrollTo().assertHorizontallyInside(rule).assertTextFits()
        rule.onNodeWithText("Abdomen duro o rígido").performScrollTo().assertHorizontallyInside(rule).assertTextFits()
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
    fun calendarAndSettingsFitWithLargeText() {
        container.onboarded()
        rule.setMareaApp(container, fontScale = LARGE_FONT_SCALE)
        rule.awaitTag(NavTags.CALENDAR)

        rule.onNodeWithTag(NavTags.CALENDAR).performClick()
        rule.awaitTag(CalendarTags.GRID)
        rule.onNodeWithTag(CalendarTags.GRID).assertHorizontallyInside(rule)
        rule.onNodeWithTag(CalendarTags.PREVIOUS).assertIsDisplayed().assertHorizontallyInside(rule)
        rule.onNodeWithTag(CalendarTags.NEXT).assertIsDisplayed().assertHorizontallyInside(rule)
        rule.onNodeWithText("Día de crisis", useUnmergedTree = true).performScrollTo().assertTextFits()
        assertNavigationFits()

        rule.onNodeWithTag(NavTags.SETTINGS).performClick()
        rule.awaitTag(SettingsTags.ERASE)
        assertActionFits(SettingsTags.REMINDER)
        assertActionFits(SettingsTags.ERASE)
        assertButtonLabelFits("Borrar todos mis datos")
        assertButtonLabelFits("Leer el consentimiento")
        assertActionFits(SettingsTags.GUIDE)
        assertButtonLabelFits("Abrir la guía")
        rule.onNodeWithText(
            "Tus datos de salud están cifrados y solo en este teléfono. Solo cuando pides un menú, cambias un plato o personalizas tu sesión de movimiento se envía un " +
                "resumen mínimo sin tu nombre ni tus notas (al cambiar un plato, también tu menú y el mensaje que escribas) a nuestro " +
                "servidor, que no guarda nada y lo pasa a un servicio externo de inteligencia artificial para prepararlo.",
            useUnmergedTree = true,
        ).performScrollTo().assertTextFits().assertHorizontallyInside(rule)
        assertNavigationFits()
    }

    @Test
    fun onboardingFitsWithLargeText() {
        rule.setMareaApp(container, fontScale = LARGE_FONT_SCALE)
        rule.awaitTag(ConsentTags.ACCEPT)
        assertActionFits(ConsentTags.ACCEPT)
        assertButtonLabelFits("Aceptar y continuar")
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

    @Test
    fun nutritionProposalFitsWithLargeText() {
        setNutrition(
            NutritionUiState(
                loading = false,
                proposal = PlanProposal(samplePlan().withDeviceGroceryList(), ReplaceTarget(2, 1)),
                disclaimers = listOf(Disclaimer.ANTICOAGULANTS, Disclaimer.BREASTFEEDING, Disclaimer.PREGNANCY),
            ),
        )

        listOf(Disclaimer.ANTICOAGULANTS, Disclaimer.BREASTFEEDING, Disclaimer.PREGNANCY).forEach { disclaimer ->
            rule.onNodeWithTag(NutritionTags.disclaimer(disclaimer), useUnmergedTree = true)
                .performScrollTo().assertIsDisplayed().assertTextFits().assertHorizontallyInside(rule)
        }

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
            assertTargetFits(MovementTags.start(id))
            rule.onNode(hasText("Empezar") and hasAnyAncestor(hasTestTag(MovementTags.start(id))), useUnmergedTree = true).assertTextFits()
        }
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
        assertExerciseCardsFit(ExerciseCatalog.DEFAULT.defaultSessions.getValue(Modality.RESTORATIVE))
        assertNavigationFits()
    }

    @Test
    fun movementPersonalizedWithDisclaimersAndNoticeFitsWithLargeText() {
        val day = MovementDay(TODAY, TrafficLight.GREEN, pregnant = true, aiConsent = true)
        val ids = ExerciseCatalog.DEFAULT.exercises.filter { it.modality == Modality.STRENGTH && !it.isPregnancyExcluded }.map { it.id }
        setMovement(
            MovementUiState(
                loading = false,
                day = day,
                session = ids.map { ExerciseCatalog.DEFAULT.byId(it)!! }.map { pick(it.id, sets = it.maxSets) }.toSession(ExerciseCatalog.DEFAULT),
                personalized = true,
                notice = PersonalizeNotice.TIMEOUT,
                disclaimers = listOf(Disclaimer.ANTICOAGULANTS, Disclaimer.BREASTFEEDING, Disclaimer.PREGNANCY),
            ),
        )

        listOf(Disclaimer.ANTICOAGULANTS, Disclaimer.BREASTFEEDING, Disclaimer.PREGNANCY).forEach { disclaimer ->
            rule.onNodeWithTag(MovementTags.disclaimer(disclaimer), useUnmergedTree = true)
                .performScrollTo().assertIsDisplayed().assertTextFits().assertHorizontallyInside(rule)
        }
        rule.onNodeWithTag(MovementTags.DAY).performScrollTo().assertHorizontallyInside(rule)
        rule.onNodeWithText("Día tranquilo", useUnmergedTree = true).performScrollTo().assertTextFits()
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
        val day = MovementDay(TODAY, TrafficLight.YELLOW, pregnant = false, aiConsent = true)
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

    @Test
    fun emergencyFitsWithLargeTextInDarkTheme() {
        rule.setContent {
            WithFontScale(LARGE_FONT_SCALE) {
                MareaTheme(darkTheme = true) {
                    EmergencyScreen(
                        reasons = EmergencyReason.entries,
                        dialerMissing = true,
                        onCall = {},
                        onInCare = {},
                        contentPadding = PaddingValues(),
                    )
                }
            }
        }

        assertActionFits(EmergencyTags.CALL)
        assertButtonLabelFits("Llamar al 112")
        rule.onNodeWithText("Ya estoy recibiendo atención").performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule)
        assertButtonLabelFits("Ya estoy recibiendo atención")
    }

    /** Each reason's bullet sits on the middle of the letters of its first line, also at 200 %. */
    @Test
    fun emergencyBulletsSitOnTheFirstLineWithLargeText() {
        rule.setContent {
            WithFontScale(LARGE_FONT_SCALE) {
                MareaTheme {
                    EmergencyScreen(
                        reasons = EmergencyReason.entries,
                        dialerMissing = false,
                        onCall = {},
                        onInCare = {},
                        contentPadding = PaddingValues(),
                    )
                }
            }
        }

        val bullets = rule.onAllNodesWithTag(EmergencyTags.BULLET, useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(EmergencyReason.entries.size, bullets.size)
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        EmergencyReason.entries.forEachIndexed { index, reason ->
            val text = rule.onNode(hasText(resources.getString(Labels.reason(reason))), useUnmergedTree = true).fetchSemanticsNode()
            val layouts = mutableListOf<TextLayoutResult>()
            text.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            val layout = layouts.single()
            val fontPx = with(layout.layoutInput.density) { layout.layoutInput.style.fontSize.toPx() }
            // Unclipped positions: the lower reasons lie below the visible part of the scrolling screen.
            val lettersMiddle = text.positionInRoot.y + layout.firstBaseline - LETTERS_MIDDLE_EM * fontPx
            val bulletMiddle = bullets[index].positionInRoot.y + bullets[index].size.height / 2f
            assertTrue(
                "bullet $index at $bulletMiddle px is off the first line's letters at $lettersMiddle px",
                abs(bulletMiddle - lettersMiddle) <= BULLET_TOLERANCE_EM * fontPx,
            )
        }
    }
}

// The middle of capitals and ascenders lies about 0.35 em above the baseline.
private const val LETTERS_MIDDLE_EM = 0.35f
private const val BULLET_TOLERANCE_EM = 0.1f
