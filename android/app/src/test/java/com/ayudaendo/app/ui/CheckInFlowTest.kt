package com.ayudaendo.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.ui.navigation.NavTags
import com.ayudaendo.app.ui.screens.checkin.CheckInTags
import com.ayudaendo.app.ui.screens.home.HomeTags
import com.ayudaendo.app.ui.screens.onboarding.ConsentTags
import com.ayudaendo.app.ui.screens.onboarding.ProfileTags
import com.ayudaendo.shared.consent.ConsentDocument
import com.ayudaendo.shared.model.TrafficLight
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CheckInFlowTest {
    @get:Rule
    val rule = createComposeRule()

    private val container = TestAppContainer()

    @After
    fun closeDatabase() = container.database.close()

    private fun tap(text: String) = rule.onNodeWithText(text).performScrollTo().performClick()

    private fun openCheckIn() {
        rule.awaitTag(HomeTags.CHECK_IN)
        rule.onNodeWithTag(HomeTags.CHECK_IN).performScrollTo().performClick()
        rule.awaitTag(CheckInTags.SAVE)
    }

    /** WEL-1: no checklist and no onset question; discomfort 10 with heavy flow is a RED day and nothing else happens. */
    @Test
    fun theCheckInHasNoSymptomChecklistNorOnsetQuestionAndATenIsJustARedDay() {
        container.onboarded()
        rule.setMareaApp(container)
        openCheckIn()

        rule.onNodeWithContentDescription("Molestia 10 de 10").performScrollTo().performClick()
        listOf(
            "¿Cómo ha empezado este dolor?",
            "De golpe",
            "Poco a poco",
            "¿Tienes ahora alguno de estos síntomas?",
            "Fiebre",
            "Me he desmayado",
            "Abdomen duro o rígido",
        ).forEach { rule.onNodeWithText(it).assertDoesNotExist() }
        tap("Algo")
        tap("Nada")
        tap("Abundante")
        rule.onNodeWithTag(CheckInTags.SAVE).performScrollTo().assertIsEnabled().performClick()

        rule.awaitText("Registrado hoy")
        rule.onNodeWithTag(NavTags.BAR).assertIsDisplayed()
        assertEquals(TrafficLight.RED, runBlocking { container.checkIns.observe(TODAY).first() }!!.trafficLight)
    }

    @Test
    fun ordinaryCheckInReturnsHomeAndShowsTodaysStatus() {
        container.onboarded()
        rule.setMareaApp(container)
        openCheckIn()

        rule.onNodeWithTag(CheckInTags.SAVE).performScrollTo().assertIsNotEnabled()
        rule.onNodeWithContentDescription("Molestia 2 de 10").performScrollTo().performClick()
        rule.onNodeWithText("De golpe").assertDoesNotExist()
        tap("Mucha")
        tap("Un poco")
        tap("Leve")
        rule.onNodeWithTag(CheckInTags.SAVE).performScrollTo().performClick()

        rule.awaitText("Registrado hoy")
        rule.onNodeWithContentDescription("Buen día").performScrollTo().assertIsDisplayed()
        assertEquals(TrafficLight.GREEN, runBlocking { container.checkIns.observe(TODAY).first() }!!.trafficLight)
    }

    @Test
    fun onboardingRequiresTheThreeConsentsThenAProfile() {
        rule.setMareaApp(container)

        rule.awaitTag(ConsentTags.ACCEPT)
        rule.onNodeWithTag(ConsentTags.ACCEPT).performScrollTo().assertIsNotEnabled()
        tap("Acepto el aviso de bienestar: entiendo que Marea no es un dispositivo médico y no sustituye a una consulta.")
        rule.onNodeWithTag(ConsentTags.ACCEPT).performScrollTo().assertIsNotEnabled()
        tap("He leído y acepto los términos de uso.")
        rule.onNodeWithTag(ConsentTags.ACCEPT).performScrollTo().assertIsNotEnabled()
        rule.onNodeWithTag(ConsentTags.check(ConsentDocument.PRIVACY_POLICY)).performScrollTo().performClick()
        rule.onNodeWithTag(ConsentTags.ACCEPT).performScrollTo().assertIsEnabled().performClick()

        rule.awaitTag(ProfileTags.SAVE)
        rule.onNodeWithTag(ProfileTags.SAVE).performScrollTo().performClick()
        rule.awaitText("Elige la fecha en que empezó tu última regla.")

        rule.onNodeWithTag(ProfileTags.LAST_PERIOD).performScrollTo().performClick()
        rule.onNodeWithText("Aceptar").performClick()
        rule.onNodeWithTag(ProfileTags.SAVE).performScrollTo().performClick()

        rule.awaitText("Día 1 del ciclo")
        rule.onNodeWithTag(NavTags.HOME).assertIsDisplayed()
    }
}
