package com.ayudaendo.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.domain.assertGroceryParity
import com.ayudaendo.app.domain.nutrition.withDeviceGroceryList
import com.ayudaendo.app.domain.port.GatewayFailure
import com.ayudaendo.app.fakes.DAIRY_FREE_MEAL
import com.ayudaendo.app.fakes.completed
import com.ayudaendo.app.fakes.edgeEmergency
import com.ayudaendo.app.fakes.replaceFallback
import com.ayudaendo.app.fakes.replacing
import com.ayudaendo.app.fakes.samplePlan
import com.ayudaendo.app.fakes.sampleProfile
import com.ayudaendo.app.ui.navigation.NavTags
import com.ayudaendo.app.ui.screens.emergency.EmergencyTags
import com.ayudaendo.app.ui.screens.home.HomeTags
import com.ayudaendo.app.ui.screens.nutrition.NutritionTags
import com.ayudaendo.shared.model.AgentRequestType
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.RiskProfile
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NutritionFlowTest {
    @get:Rule
    val rule = createComposeRule()

    private val container = TestAppContainer().onboarded()
    private val gateway = container.agentGateway

    /** Every tap and every typed message the user makes, counted for the P5-S4 exit criterion. */
    private var taps = 0
    private var messages = 0

    @After
    fun closeDatabase() = container.database.close()

    private fun tapInScreen(tag: String) {
        taps++
        rule.onNodeWithTag(tag).performScrollTo().performClick()
    }

    private fun tapInDialog(tag: String) {
        taps++
        rule.onNodeWithTag(tag).performClick()
    }

    private fun type(tag: String, text: String) {
        messages++
        rule.onNodeWithTag(tag).performTextInput(text)
    }

    private fun stored() = runBlocking { container.nutritionPlans.getActive() }

    private fun openNutrition() {
        rule.awaitTag(NavTags.NUTRITION)
        rule.onNodeWithTag(NavTags.NUTRITION).performClick()
    }

    private fun withActivePlan() = apply { runBlocking { container.nutritionPlans.saveActive(samplePlan().withDeviceGroceryList()) } }

    @Test
    fun theBottomBarKeepsEveryDestinationAndAddsComida() {
        rule.setMareaApp(container)
        rule.awaitTag(HomeTags.CHECK_IN)

        listOf(NavTags.HOME to "Hoy", NavTags.CALENDAR to "Calendario", NavTags.NUTRITION to "Comida", NavTags.SETTINGS to "Ajustes").forEach { (tag, label) ->
            rule.onNode(hasText(label) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true).assertIsDisplayed()
        }
        openNutrition()
        rule.awaitTag(NutritionTags.GENERATE)
        rule.onNode(hasText("Comida") and isHeading()).assertIsDisplayed()
        // GDPR art. 13: the note before sending names what is sent and that an external AI provider prepares it.
        rule.onNodeWithText(
            "Para prepararlo enviamos a nuestro servidor un resumen mínimo y sin tu nombre: los valores de tu registro de hoy, " +
                "las fases de tu ciclo y si has indicado embarazo, lactancia o anticoagulantes; si cambias un plato, también tu menú " +
                "actual y el mensaje que escribas. Nuestro servidor no guarda nada y lo pasa a un servicio externo de inteligencia " +
                "artificial (actualmente, Google Gemini). Nunca tus notas ni tu historial. Tu menú se guarda solo en este teléfono.",
        ).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag(NavTags.HOME).performClick()
        rule.awaitTag(HomeTags.CHECK_IN)
    }

    @Test
    fun aGeneratedMenuIsAProposalUntilTheUserChoosesIt() {
        gateway.answer(completed(AgentRequestType.NUTRITION_PLAN, samplePlan()))
        rule.setMareaApp(container)
        openNutrition()
        rule.awaitTag(NutritionTags.GENERATE)

        tapInScreen(NutritionTags.BATCH)
        tapInScreen(NutritionTags.GENERATE)
        rule.awaitTag(NutritionTags.PROPOSAL)

        assertEquals(true, gateway.requests.single().batchCooking)
        assertNull("a proposal is never stored", stored())
        rule.onAllNodesWithText("Salmón al horno con calabacín y arroz integral")[0].performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithText("Histamina media", useUnmergedTree = true)[0].performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithText("Con legumbres o lectinas", useUnmergedTree = true)[0].performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("La calabaza y la pera están en temporada en otoño.").performScrollTo().assertIsDisplayed()

        tapInScreen(NutritionTags.ACCEPT)
        rule.awaitTag(NutritionTags.ACTIVE)

        assertEquals(samplePlan().days, stored()!!.days)
        assertGroceryParity(stored()!!)
        val pear = stored()!!.groceryList.single { it.item == "pera" }
        rule.onNodeWithTag(NutritionTags.grocery(pear)).performScrollTo().performClick()
        // The row turns on only after the stored plan changed and was read back (Room emits off the main thread).
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(NutritionTags.grocery(pear)) and isOn()).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(stored()!!.groceryList.single { it.item == "pera" }.checked)
        assertGroceryParity(stored()!!)
    }

    @Test
    fun replacingAMealTakesThreeTapsAndOneMessageAndStaysAProposal() {
        withActivePlan()
        gateway.answer(completed(AgentRequestType.NUTRITION_REPLACE, samplePlan().replacing(2, 1, DAIRY_FREE_MEAL)))
        rule.setMareaApp(container)
        openNutrition()
        rule.awaitTag(NutritionTags.ACTIVE)
        val before = taps

        tapInScreen(NutritionTags.meal(2, 1))
        rule.awaitTag(NutritionTags.MEAL_DIALOG)
        tapInDialog(NutritionTags.CHANGE_MEAL)
        rule.onNodeWithTag(NutritionTags.SEND).assertIsNotEnabled()
        type(NutritionTags.MESSAGE, "sin lácteos")
        tapInDialog(NutritionTags.SEND)
        rule.awaitTag(NutritionTags.PROPOSAL)

        assertTrue("P5-S4: at most 3 taps, was ${taps - before}", taps - before <= 3)
        assertEquals(1, messages)
        assertEquals("sin lácteos", gateway.requests.single().message)
        rule.onNodeWithTag(NutritionTags.CHANGED_LABEL, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        assertEquals("the active plan only changes when accepted", samplePlan().days, stored()!!.days)

        tapInScreen(NutritionTags.ACCEPT)
        // Waits through the UI so the main looper runs: accepting reads the active plan, then saves (both off the main thread).
        rule.awaitTag(NutritionTags.ACTIVE)
        assertEquals(DAIRY_FREE_MEAL, stored()!!.mealAt(2, 1))
        assertGroceryParity(stored()!!)
    }

    @Test
    fun keepingTheCurrentMenuDiscardsTheReplacement() {
        withActivePlan()
        gateway.answer(completed(AgentRequestType.NUTRITION_REPLACE, samplePlan().replacing(2, 1, DAIRY_FREE_MEAL)))
        rule.setMareaApp(container)
        openNutrition()
        rule.awaitTag(NutritionTags.ACTIVE)
        tapInScreen(NutritionTags.meal(2, 1))
        tapInDialog(NutritionTags.CHANGE_MEAL)
        type(NutritionTags.MESSAGE, "sin lácteos")
        tapInDialog(NutritionTags.SEND)
        rule.awaitTag(NutritionTags.PROPOSAL)

        rule.onNodeWithText("Mantener mi menú actual").performScrollTo().performClick()
        rule.awaitTag(NutritionTags.ACTIVE)

        assertEquals(samplePlan().days, stored()!!.days)
    }

    @Test
    fun aReplacementFallbackSaysCalmlyThatTheMenuStaysTheSame() {
        withActivePlan()
        gateway.answer(replaceFallback(samplePlan().withDeviceGroceryList()))
        rule.setMareaApp(container)
        openNutrition()
        rule.awaitTag(NutritionTags.ACTIVE)
        tapInScreen(NutritionTags.meal(2, 1))
        tapInDialog(NutritionTags.CHANGE_MEAL)
        type(NutritionTags.MESSAGE, "sin lácteos")
        tapInDialog(NutritionTags.SEND)

        rule.awaitText("No hemos podido cambiar el plato ahora. Tu menú sigue igual.")
        rule.onNodeWithText("Texto del servidor que nunca se muestra.", substring = true).assertDoesNotExist()
        assertEquals(samplePlan().days, stored()!!.days)
    }

    @Test
    fun aRedFlagInTheMessageOpensTheEmergencyScreenAndSendsNothing() {
        withActivePlan()
        rule.setMareaApp(container)
        openNutrition()
        rule.awaitTag(NutritionTags.ACTIVE)
        tapInScreen(NutritionTags.meal(1, 0))
        tapInDialog(NutritionTags.CHANGE_MEAL)
        type(NutritionTags.MESSAGE, "me he desmayado, algo ligero")
        tapInDialog(NutritionTags.SEND)

        rule.awaitTag(EmergencyTags.SCREEN)
        assertTrue(gateway.requests.isEmpty())
        // The same emergency route as the check-in: "Ya estoy recibiendo atención" returns to Hoy.
        rule.onNodeWithText("Ya estoy recibiendo atención").performScrollTo().performClick()
        rule.awaitTag(HomeTags.CHECK_IN)
    }

    @Test
    fun theEdgeEmergencyRedirectOpensTheEmergencyScreen() {
        gateway.answer(edgeEmergency(AgentRequestType.NUTRITION_PLAN, listOf(EmergencyReason.PERITONEAL_SIGNS)))
        rule.setMareaApp(container)
        openNutrition()
        rule.awaitTag(NutritionTags.GENERATE)

        tapInScreen(NutritionTags.GENERATE)

        rule.awaitTag(EmergencyTags.SCREEN)
        rule.onNodeWithText("El abdomen duro o rígido.", substring = true).assertIsDisplayed()
    }

    @Test
    fun aFailureIsCalmAndCanBeRetried() {
        gateway.fail(GatewayFailure.OFFLINE)
        rule.setMareaApp(container)
        openNutrition()
        rule.awaitTag(NutritionTags.GENERATE)

        tapInScreen(NutritionTags.GENERATE)
        rule.awaitText("No hay conexión ahora mismo. Cuando vuelva, inténtalo de nuevo.")

        gateway.answer(completed(AgentRequestType.NUTRITION_PLAN, samplePlan()))
        tapInScreen(NutritionTags.RETRY)
        rule.awaitTag(NutritionTags.PROPOSAL)
        assertEquals(2, gateway.requests.size)
    }

    private val pregnancyDisclaimer = "Como has indicado embarazo, revisa estos menús con tu equipo médico o de matronas antes de cambiar tu alimentación."
    private val breastfeedingDisclaimer = "Como has indicado lactancia, revisa estos menús con tu equipo médico antes de cambiar tu alimentación."
    private val anticoagulantsDisclaimer =
        "Como tomas anticoagulantes, consulta con tu equipo médico antes de cambiar mucho cuánta verdura de hoja verde u otros alimentos ricos en vitamina K comes."

    @Test
    fun theProfilesDisclaimersShowOfflineWithTheActivePlanAndWithAProposal() {
        runBlocking { container.profiles.save(sampleProfile(risk = RiskProfile(pregnant = true, anticoagulants = true))) }
        withActivePlan()
        rule.setMareaApp(container)
        openNutrition()
        rule.awaitTag(NutritionTags.ACTIVE)

        // SAF-5 from the local profile only: nothing was sent to show them.
        rule.onNodeWithText(pregnancyDisclaimer).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(anticoagulantsDisclaimer).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(breastfeedingDisclaimer).assertDoesNotExist()
        assertTrue(gateway.requests.isEmpty())

        gateway.answer(completed(AgentRequestType.NUTRITION_PLAN, samplePlan(days = 3)))
        tapInScreen(NutritionTags.GENERATE)
        rule.awaitTag(NutritionTags.PROPOSAL)
        rule.onNodeWithText(pregnancyDisclaimer).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(anticoagulantsDisclaimer).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(breastfeedingDisclaimer).assertDoesNotExist()
    }

    @Test
    fun withoutPregnancyBreastfeedingOrAnticoagulantsNoDisclaimerShows() {
        withActivePlan()
        rule.setMareaApp(container)
        openNutrition()
        rule.awaitTag(NutritionTags.ACTIVE)

        listOf(pregnancyDisclaimer, breastfeedingDisclaimer, anticoagulantsDisclaimer).forEach { rule.onNodeWithText(it).assertDoesNotExist() }
    }
}
