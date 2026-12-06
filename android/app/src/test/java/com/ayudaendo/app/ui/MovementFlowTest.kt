package com.ayudaendo.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.domain.workout.MovementDay
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.fakes.pick
import com.ayudaendo.app.fakes.plan
import com.ayudaendo.app.fakes.sampleProfile
import com.ayudaendo.app.fakes.storedCheckIn
import com.ayudaendo.app.fakes.workoutCompleted
import com.ayudaendo.app.ui.navigation.NavTags
import com.ayudaendo.app.ui.screens.checkin.CheckInTags
import com.ayudaendo.app.ui.screens.home.HomeTags
import com.ayudaendo.app.ui.screens.movement.MovementScreen
import com.ayudaendo.app.ui.screens.movement.MovementTags
import com.ayudaendo.app.ui.screens.movement.MovementUiState
import com.ayudaendo.app.ui.screens.movement.NoMovementActions
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.model.AgentRequestType
import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.workout.DoseKind
import com.ayudaendo.shared.workout.ExerciseCatalog
import com.ayudaendo.shared.workout.ExerciseDose
import com.ayudaendo.shared.workout.SessionExercise
import com.ayudaendo.shared.workout.SetTimerState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MovementFlowTest {
    @get:Rule
    val rule = createComposeRule()

    private val container = TestAppContainer().onboarded()
    private val gateway = container.agentGateway

    @After
    fun closeDatabase() = container.database.close()

    private fun openMovement() {
        rule.awaitTag(NavTags.MOVEMENT)
        rule.onNodeWithTag(NavTags.MOVEMENT).performClick()
        rule.awaitTag(MovementTags.SESSION)
    }

    private fun checkInToday(light: TrafficLight) = runBlocking { container.checkIns.save(storedCheckIn(light)) }

    @Test
    fun anExerciseWithoutCopyStillHasATitleAndAnAnnouncedStartButton() {
        val unknown = SessionExercise("unknown_exercise", 2, ExerciseDose(DoseKind.REPS, 10), 30, Modality.STRENGTH, emptyList())
        var state by mutableStateOf(
            MovementUiState(
                loading = false,
                day = MovementDay(TODAY, TrafficLight.GREEN, aiConsent = true),
                session = listOf(unknown),
            ),
        )
        rule.setContent { MareaTheme { MovementScreen(state, NoMovementActions, onCheckIn = {}, contentPadding = PaddingValues()) } }

        rule.onNodeWithTag(MovementTags.exerciseName("unknown_exercise"), useUnmergedTree = true).performScrollTo().assertTextEquals("Ejercicio")
        rule.onNodeWithTag(MovementTags.start("unknown_exercise")).performScrollTo().assertContentDescriptionEquals("Empezar Ejercicio")
        rule.onNodeWithTag(MovementTags.exerciseIllustration("unknown_exercise"), useUnmergedTree = true).assertDoesNotExist()

        state = state.copy(timer = SetTimerState.start(unknown.timerPlan))
        rule.awaitTag(MovementTags.TIMER)
        rule.onNodeWithText("Ejercicio", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag(MovementTags.TIMER_ILLUSTRATION, useUnmergedTree = true).assertDoesNotExist()
    }

    /** S1: every card and the timer show the posture drawing next to the cues, and TalkBack hears nothing new. */
    @Test
    fun everyExerciseCardAndTheTimerShowADecorativeIllustrationAboveTheCues() {
        val all = ExerciseCatalog.DEFAULT.exercises.map {
            SessionExercise(it.id, it.defaultSets, it.dose, it.restSeconds, it.modality, it.loadTags)
        }
        var state by mutableStateOf(
            MovementUiState(loading = false, day = MovementDay(TODAY, TrafficLight.GREEN, aiConsent = true), session = all),
        )
        rule.setContent { MareaTheme { MovementScreen(state, NoMovementActions, onCheckIn = {}, contentPadding = PaddingValues()) } }
        val decorative = SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription)

        all.forEach { item ->
            rule.onNodeWithTag(MovementTags.exerciseIllustration(item.exerciseId), useUnmergedTree = true)
                .performScrollTo().assertIsDisplayed().assert(decorative)
        }
        // The drawing never replaces the cues.
        rule.onNodeWithText("Sube la cadera al soltar el aire.", useUnmergedTree = true).performScrollTo().assertIsDisplayed()

        state = state.copy(timer = SetTimerState.start(all.first { it.exerciseId == "glute_bridge" }.timerPlan))
        rule.awaitTag(MovementTags.TIMER)
        rule.onNodeWithText("Puente de glúteos", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag(MovementTags.TIMER_ILLUSTRATION, useUnmergedTree = true).performScrollTo().assertIsDisplayed().assert(decorative)
    }

    @Test
    fun theBottomBarHasFiveDestinationsAndAddsEjercicios() {
        rule.setMareaApp(container)
        rule.awaitTag(HomeTags.CHECK_IN)

        listOf(
            NavTags.HOME to "Hoy",
            NavTags.CALENDAR to "Calendario",
            NavTags.NUTRITION to "Menús",
            NavTags.MOVEMENT to "Ejercicios",
            NavTags.MOTIVATION to "Motivación",
        ).forEach { (tag, label) ->
            rule.onNode(hasText(label) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true).assertIsDisplayed()
        }
        openMovement()
        rule.onNode(hasText("Ejercicios") and isHeading()).assertIsDisplayed()
        rule.onNodeWithTag(NavTags.HOME).performClick()
        rule.awaitTag(HomeTags.CHECK_IN)
    }

    @Test
    fun withoutACheckInTheOfflineGentleSessionShowsWithACalmPromptToCheckIn() {
        rule.setMareaApp(container)
        openMovement()

        rule.onNodeWithText("Aún no has registrado cómo estás hoy").assertIsDisplayed()
        rule.onNodeWithText("Movimiento suave", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Respiración diafragmática").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Al tomar aire, deja que la tripa suba y el suelo pélvico baje.", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("3 series · 60 s", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Para si notas más molestia, si te mareas o si algo no te sienta bien. Ir más despacio también cuenta.")
            .performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Marea es una herramienta de bienestar", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag(MovementTags.PERSONALIZE_UNAVAILABLE, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag(MovementTags.PERSONALIZE).assertDoesNotExist()
        // No video button while there are no real videos.
        rule.onAllNodesWithText("vídeo", substring = true, ignoreCase = true).fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        assertTrue(gateway.requests.isEmpty())

        rule.onNodeWithTag(MovementTags.CHECK_IN).performScrollTo().performClick()
        rule.awaitTag(CheckInTags.SAVE)
    }

    @Test
    fun personalizeShowsOnlyCatalogCopyForTheAcceptedAnswer() {
        checkInToday(TrafficLight.GREEN)
        gateway.answer(workoutCompleted(plan(Modality.STRENGTH, pick("wall_push_up", sets = 2), pick("band_row"), pick("bird_dog"))))
        rule.setMareaApp(container)
        openMovement()

        rule.onNodeWithText("Buen día", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Fuerza progresiva", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("(actualmente, Google Gemini)", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag(MovementTags.PERSONALIZE).performScrollTo().assertIsEnabled().performClick()
        rule.awaitText("Tu sesión personalizada")

        assertEquals(AgentRequestType.WORKOUT_PLAN, gateway.requests.single().type)
        rule.onNodeWithText("Flexiones en la pared").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("2 series · 10 repeticiones", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithText("Texto del modelo", substring = true).fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        rule.onAllNodesWithText("Nota libre", substring = true).fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }

        rule.onNodeWithTag(MovementTags.USE_DEFAULT).performScrollTo().performClick()
        rule.awaitText("Tu sesión de hoy")
    }

    @Test
    fun aRejectedAnswerKeepsTheSessionWithACalmNotice() {
        checkInToday(TrafficLight.RED)
        gateway.answer(workoutCompleted(plan(Modality.STRENGTH, pick("glute_bridge"))))
        rule.setMareaApp(container)
        openMovement()

        rule.onNodeWithText("Hoy es un día para ir con calma", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag(MovementTags.PERSONALIZE).performScrollTo().performClick()
        rule.awaitTag(MovementTags.NOTICE)
        rule.onNodeWithText("No hemos podido personalizar la sesión ahora. Seguimos con la sesión de hoy.").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Tu sesión de hoy").performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithText("Puente de glúteos").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
    }

    @Test
    fun theNoticeShowsNextToThePersonalizeButtonWithoutScrolling() {
        checkInToday(TrafficLight.RED)
        gateway.answer(workoutCompleted(plan(Modality.STRENGTH, pick("glute_bridge"))))
        rule.setMareaApp(container)
        openMovement()

        rule.onNodeWithTag(MovementTags.PERSONALIZE).performScrollTo().performClick()
        rule.awaitTag(MovementTags.NOTICE)
        // The button sits at the end of the screen: the answer must show where the user tapped, not above the fold.
        rule.onNodeWithTag(MovementTags.NOTICE).assertIsDisplayed()
    }

    @Test
    fun theTimerShowsTheSetThePhaseInWordsAndTheRemainingSeconds() {
        checkInToday(TrafficLight.GREEN)
        rule.setMareaApp(container)
        openMovement()

        rule.onNodeWithTag(MovementTags.start("glute_bridge")).performScrollTo().performClick()
        rule.awaitTag(MovementTags.TIMER)
        rule.onNodeWithText("Serie 1 de 3", substring = true, useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Haz las repeticiones a tu ritmo", useUnmergedTree = true).assertIsDisplayed()

        rule.onNodeWithTag(MovementTags.TIMER_SET_DONE).performScrollTo().performClick()
        rule.awaitText("Descanso")
        rule.onNodeWithTag(MovementTags.TIMER_SECONDS, useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag(MovementTags.TIMER_SKIP_REST).performScrollTo().performClick()
        rule.awaitText("Serie 2 de 3")
        rule.onNodeWithTag(MovementTags.TIMER_FINISH).performScrollTo().performClick()
        rule.awaitText("Has terminado este ejercicio")
        rule.onNodeWithTag(MovementTags.TIMER_CLOSE).performScrollTo().performClick()
        rule.awaitTag(MovementTags.SESSION)
    }
}
