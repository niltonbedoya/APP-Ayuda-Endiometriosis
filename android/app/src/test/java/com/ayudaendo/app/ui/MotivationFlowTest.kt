package com.ayudaendo.app.ui

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.R
import com.ayudaendo.app.ui.navigation.NavTags
import com.ayudaendo.app.ui.screens.calendar.CalendarTags
import com.ayudaendo.app.ui.screens.home.HomeTags
import com.ayudaendo.app.ui.screens.motivation.MotivationCopy
import com.ayudaendo.app.ui.screens.motivation.MotivationTags
import com.ayudaendo.app.ui.screens.movement.MovementTags
import com.ayudaendo.app.ui.screens.nutrition.NutritionTags
import com.ayudaendo.app.ui.screens.settings.SettingsTags
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * S5 (five tabs, Ajustes behind a gear on every main screen) and S6 (the Motivación screen: five themed blocks of
 * affirmations, the client's reference phrases, decorative stars, no condition or healing words).
 */
@RunWith(AndroidJUnit4::class)
class MotivationFlowTest {
    @get:Rule
    val rule = createComposeRule()

    private val container = TestAppContainer().onboarded()
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources

    @After
    fun closeDatabase() = container.database.close()

    private fun openMotivation() {
        rule.awaitTag(NavTags.MOTIVATION)
        rule.onNodeWithTag(NavTags.MOTIVATION).performClick()
        rule.awaitTag(MotivationTags.SCREEN)
    }

    @Test
    fun theBottomBarHasExactlyFiveTabsAndAjustesIsNotOneOfThem() {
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
        // The only "nav_settings" node is the gear in the title row, not a bar item.
        assertEquals(1, rule.onAllNodesWithTag(NavTags.SETTINGS).fetchSemanticsNodes().size)
        assertTrue(
            rule.onAllNodes(hasTestTag(NavTags.SETTINGS) and hasAnyAncestor(hasTestTag(NavTags.BAR))).fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun theGearOnEveryMainScreenOpensAjustesAndBackReturns() {
        rule.setMareaApp(container)
        rule.awaitTag(HomeTags.CHECK_IN)

        listOf(
            NavTags.HOME to HomeTags.CHECK_IN,
            NavTags.CALENDAR to CalendarTags.GRID,
            NavTags.NUTRITION to NutritionTags.GENERATE,
            NavTags.MOVEMENT to MovementTags.SESSION,
            NavTags.MOTIVATION to MotivationTags.SCREEN,
        ).forEach { (tab, marker) ->
            rule.onNodeWithTag(tab).performClick()
            rule.awaitTag(marker)
            rule.onNodeWithTag(NavTags.SETTINGS).assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            rule.onNodeWithTag(NavTags.SETTINGS).performClick()
            rule.awaitTag(SettingsTags.ERASE)
            rule.onNode(hasText("Ajustes") and isHeading()).assertIsDisplayed()
            // Pushed screens hide the bar and show a back button.
            assertTrue(rule.onAllNodesWithTag(NavTags.BAR).fetchSemanticsNodes().isEmpty())
            rule.onNodeWithContentDescription("Volver").performClick()
            rule.awaitTag(marker)
            rule.onNodeWithTag(NavTags.BAR).assertIsDisplayed()
        }
    }

    @Test
    fun theScreenShowsTheFiveHeadingsAndTheThreeReferencePhrases() {
        rule.setMareaApp(container)
        openMotivation()

        rule.onNode(hasText("Motivación") and isHeading()).assertIsDisplayed()
        listOf(
            "Salud y hábitos sanos",
            "Inteligencia emocional",
            "Motivación y acción",
            "Amor propio y cuidado personal",
            "Límites sanos",
        ).forEach { heading ->
            rule.onNode(hasText(heading) and isHeading()).performScrollTo().assertIsDisplayed()
        }
        listOf(
            "Yo soy capaz de crear la vida que deseo.",
            "Yo soy capaz de cuidarme eligiendo cada día hábitos sanos.",
            "Yo soy valiente, fuerte y tengo la capacidad de lograr todos mis objetivos.",
        ).forEach { phrase -> rule.onNodeWithText(phrase).performScrollTo().assertIsDisplayed() }
    }

    @Test
    fun theStarsAreDecorativeAndEveryBlockHasSixAffirmations() {
        rule.setMareaApp(container)
        openMotivation()

        val stars = rule.onAllNodesWithTag(MotivationTags.STARS, useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue("the star layer is missing", stars.isNotEmpty())
        // Decorative: the layer exposes no text and no content description to TalkBack.
        stars.forEach { node ->
            assertFalse(node.config.contains(SemanticsProperties.ContentDescription))
            assertFalse(node.config.contains(SemanticsProperties.Text))
        }
        assertEquals(5, MotivationCopy.sections.size)
        MotivationCopy.sections.forEach { section ->
            assertEquals(6, resources.getStringArray(section.items).size)
        }
    }

    @Test
    fun theCopyNamesNoConditionNorHealingAndNeverScolds() {
        val banned = listOf("sanar", "curar", "enfermedad", "síntoma", "sintoma", "dolor", "diagnóstic", "endometriosis", "debes", "deberías", "culpa", "riesgo", "crisis", "patolog")
        val texts = MotivationCopy.sections.flatMap { section ->
            listOf(resources.getString(section.title)) + resources.getStringArray(section.items).toList()
        } + resources.getString(R.string.motivation_title)
        assertEquals(5 * 7 + 1, texts.size)
        texts.forEach { text ->
            banned.forEach { word -> assertFalse("«$text» contains «$word»", text.lowercase().contains(word)) }
        }
    }

    @Test
    fun theGearFitsOnEveryMainScreenAtTwiceTheFontSize() {
        rule.setMareaApp(container, fontScale = LARGE_FONT_SCALE)
        rule.awaitTag(HomeTags.CHECK_IN)
        listOf(NavTags.HOME, NavTags.CALENDAR, NavTags.NUTRITION, NavTags.MOVEMENT, NavTags.MOTIVATION).forEach { tab ->
            rule.onNodeWithTag(tab).performClick()
            rule.waitForIdle()
            rule.onNodeWithTag(NavTags.SETTINGS).assertIsDisplayed().assertHorizontallyInside(rule).assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
    }

    @Test
    fun motivationFitsAt320dpAndTwiceTheFontSize() {
        rule.setMareaApp(container, fontScale = LARGE_FONT_SCALE)
        openMotivation()
        rule.onNodeWithTag(NavTags.SETTINGS).assertIsDisplayed().assertHorizontallyInside(rule)
        MotivationCopy.sections.forEach { section ->
            val heading = resources.getString(section.title)
            rule.onNode(hasText(heading) and isHeading()).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule).assertTextFits()
            resources.getStringArray(section.items).forEach { text ->
                rule.onNodeWithText(text).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule).assertTextFits()
            }
        }
    }
}
