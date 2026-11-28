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
import com.ayudaendo.app.ui.screens.emergency.EmergencyTags
import com.ayudaendo.app.ui.screens.home.HomeTags
import com.ayudaendo.app.ui.screens.onboarding.ConsentTags
import com.ayudaendo.app.ui.screens.onboarding.ProfileTags
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.SafetyStatus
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

    @Test
    fun suddenMaximumPainRoutesStraightToTheEmergencyScreen() {
        container.onboarded()
        rule.setMareaApp(container)
        openCheckIn()

        rule.onNodeWithContentDescription("Dolor 10 de 10").performScrollTo().performClick()
        tap("De golpe")
        tap("Algo")
        tap("Nada")
        tap("Sin sangrado")
        rule.onNodeWithTag(CheckInTags.SAVE).performScrollTo().assertIsEnabled().performClick()

        rule.awaitTag(EmergencyTags.SCREEN)
        rule.onNodeWithText("Necesitas atención médica ahora").assertIsDisplayed()
        rule.onNodeWithText("Un dolor muy intenso que ha empezado de golpe.").assertIsDisplayed()
        rule.onNodeWithTag(EmergencyTags.CALL).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Ya estoy recibiendo atención").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag(NavTags.BAR).assertDoesNotExist()

        val stored = runBlocking { container.checkIns.observe(TODAY).first() }!!
        assertEquals(SafetyStatus.EMERGENCY_REDIRECT, stored.safetyStatus)
        assertEquals(listOf(EmergencyReason.SUDDEN_SEVERE_PAIN), stored.emergencyReasons)

        tap("Ya estoy recibiendo atención")
        rule.awaitTag(HomeTags.CHECK_IN)
        rule.onNodeWithTag(NavTags.BAR).assertIsDisplayed()
    }

    @Test
    fun ordinaryCheckInReturnsHomeAndShowsTodaysStatus() {
        container.onboarded()
        rule.setMareaApp(container)
        openCheckIn()

        rule.onNodeWithTag(CheckInTags.SAVE).performScrollTo().assertIsNotEnabled()
        rule.onNodeWithContentDescription("Dolor 2 de 10").performScrollTo().performClick()
        rule.onNodeWithText("De golpe").assertDoesNotExist()
        tap("Mucha")
        tap("Un poco")
        tap("Leve")
        rule.onNodeWithTag(CheckInTags.SAVE).performScrollTo().performClick()

        rule.awaitText("Registrado hoy")
        rule.onNodeWithContentDescription("Día tranquilo").performScrollTo().assertIsDisplayed()
        assertEquals(TrafficLight.GREEN, runBlocking { container.checkIns.observe(TODAY).first() }!!.trafficLight)
    }

    @Test
    fun onboardingRequiresBothConsentsThenAProfile() {
        rule.setMareaApp(container)

        rule.awaitTag(ConsentTags.ACCEPT)
        rule.onNodeWithTag(ConsentTags.ACCEPT).performScrollTo().assertIsNotEnabled()
        tap("Entiendo que Marea no es un dispositivo médico y no sustituye a una consulta.")
        rule.onNodeWithTag(ConsentTags.ACCEPT).performScrollTo().assertIsNotEnabled()
        tap(
            "Doy mi consentimiento explícito para que Marea guarde mis datos de salud cifrados en este dispositivo y, solo cuando pida " +
                "un menú, cambiar un plato o personalizar mi sesión de movimiento, envíe el resumen descrito para prepararlo (artículo 9.2.a del RGPD).",
        )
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
