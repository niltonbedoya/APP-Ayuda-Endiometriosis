package com.ayudaendo.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.ui.components.WellnessNoticeTags
import com.ayudaendo.app.ui.navigation.NavTags
import com.ayudaendo.app.ui.screens.infusions.InfusionsTags
import com.ayudaendo.app.ui.screens.nutrition.NutritionTags
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** S10 (decision D4): the offline "Infusiones" section inside Menús, grouped by moment and taste. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InfusionsFlowTest {
    @get:Rule
    val rule = createComposeRule()

    private val container = TestAppContainer().onboarded()

    @After
    fun closeDatabase() = container.database.close()

    private fun openMenus() {
        rule.setMareaApp(container)
        rule.awaitTag(NavTags.NUTRITION)
        rule.onNodeWithTag(NavTags.NUTRITION).performClick()
        rule.awaitTag(NutritionTags.INFUSIONS)
    }

    private fun openInfusions() {
        openMenus()
        rule.onNodeWithTag(NutritionTags.INFUSIONS).performScrollTo().performClick()
        rule.awaitTag(InfusionsTags.SCREEN)
    }

    @Test
    fun theMenusTabShowsTheInfusionsCardWithoutAMenu() {
        openMenus()
        rule.onNodeWithTag(NutritionTags.INFUSIONS).assertIsDisplayed()
        rule.onNodeWithText("Bebidas calientes para acompañar tus comidas y cenas.", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun theCardOpensTheScreenWithTheFourGroupsAndBackReturns() {
        openInfusions()

        listOf("Después de comer", "Para la tarde", "Para la noche", "Cálidas y especiadas").forEach { group ->
            rule.onNode(hasText(group) and isHeading()).performScrollTo().assertIsDisplayed()
        }
        rule.onNodeWithTag(WellnessNoticeTags.NOTICE).performScrollTo().assertIsDisplayed()

        rule.onNodeWithContentDescription("Volver").performScrollTo().performClick()
        rule.awaitTag(NutritionTags.INFUSIONS)
        rule.onNodeWithTag(NutritionTags.INFUSIONS).assertIsDisplayed()
    }

    @Test
    fun anInfusionShowsItsAmountWaterTemperatureSteepingTimeAndSteps() {
        openInfusions()

        val chamomile = hasTestTag(InfusionsTags.card("chamomile"))
        rule.onNode(chamomile).performScrollTo().assertIsDisplayed()
        listOf(
            "Manzanilla",
            "Cómo prepararla",
            "Cantidad: 1 cucharada",
            "Agua: 250 ml",
            "Temperatura: 95 °C",
            "Reposo: 5 min",
            "1. Calienta el agua hasta que empiece a hervir y apaga el fuego.",
        ).forEach { text ->
            assertEquals(text, 1, rule.onAllNodes(hasText(text) and hasAnyAncestor(chamomile), useUnmergedTree = true).fetchSemanticsNodes().size)
        }
    }
}
