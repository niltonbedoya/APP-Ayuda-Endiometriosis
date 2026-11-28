package com.ayudaendo.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.domain.consent.ConsentPolicy
import com.ayudaendo.app.domain.model.ConsentRecord
import com.ayudaendo.app.fakes.sampleProfile
import com.ayudaendo.app.ui.navigation.NavTags
import com.ayudaendo.app.ui.screens.home.HomeTags
import com.ayudaendo.app.ui.screens.onboarding.ConsentTags
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

/**
 * Consent version 2 (Phase 5): the menu feature sends a minimal summary to the edge, so the text changed
 * materially and everyone who accepted version 1 is asked again before the app opens.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ConsentUpdateFlowTest {
    @get:Rule
    val rule = createComposeRule()

    private val container = TestAppContainer()

    @After
    fun closeDatabase() = container.database.close()

    private fun tap(text: String) = rule.onNodeWithText(text).performScrollTo().performClick()

    private fun acceptedAnEarlierText(version: Int = 1) = runBlocking {
        container.consents.save(ConsentRecord(version = version, acceptedAt = Instant.EPOCH))
        container.profiles.save(sampleProfile())
    }

    @Test
    fun anAcceptanceOfThePreviousTextRoutesBackToTheConsentScreen() {
        // Version 3 covered sending only for menus, not for personalizing the movement session.
        acceptedAnEarlierText(version = 3)
        rule.setMareaApp(container)

        rule.awaitTag(ConsentTags.ACCEPT)
        rule.onNodeWithText("Hemos actualizado este texto. Léelo de nuevo para seguir usando Marea.").assertIsDisplayed()
        rule.onNodeWithTag(NavTags.HOME).assertDoesNotExist()
        rule.onNodeWithText("Versión 4 del consentimiento").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun acceptingTheNewTextOpensTheApp() {
        acceptedAnEarlierText()
        rule.setMareaApp(container)
        rule.awaitTag(ConsentTags.ACCEPT)

        tap("Entiendo que Marea no es un dispositivo médico y no sustituye a una consulta.")
        tap(
            "Doy mi consentimiento explícito para que Marea guarde mis datos de salud cifrados en este dispositivo y, solo cuando pida " +
                "un menú, cambiar un plato o personalizar mi sesión de movimiento, envíe el resumen descrito para prepararlo (artículo 9.2.a del RGPD).",
        )
        rule.onNodeWithTag(ConsentTags.ACCEPT).performScrollTo().performClick()

        rule.awaitTag(HomeTags.CHECK_IN)
        assertEquals(4, runBlocking { container.consents.observe().first() }!!.version)
    }

    @Test
    fun theConsentTextSaysWhatLeavesThePhoneAndWhatNeverDoes() {
        rule.setMareaApp(container)
        rule.awaitTag(ConsentTags.ACCEPT)

        rule.onNodeWithText("sin servidores", substring = true).assertDoesNotExist()
        rule.onNodeWithText(
            "Tus registros, tu ciclo y tu perfil son datos de salud. Se guardan cifrados y solo en este teléfono, " +
                "sin cuenta, sin publicidad y sin analítica, y no se incluyen en las copias de seguridad.",
        ).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(
            "Solo cuando pides un menú, cambias un plato o personalizas tu sesión de movimiento, Marea envía a nuestro servidor un resumen mínimo y sin tu nombre: " +
                "los valores de tu registro de hoy, las fases de tu ciclo y si has indicado embarazo, lactancia o anticoagulantes. " +
                "Si cambias un plato, también tu menú actual y el mensaje que escribas. Nuestro servidor no guarda nada y lo pasa " +
                "a un servicio externo de inteligencia artificial (actualmente, Google Gemini) solo para preparar el menú o elegir ejercicios de nuestro catálogo. " +
                "Nunca se envían tus notas, tu nombre ni tu historial.",
        ).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(
            "Doy mi consentimiento explícito para que Marea guarde mis datos de salud cifrados en este dispositivo y, solo cuando pida " +
                "un menú, cambiar un plato o personalizar mi sesión de movimiento, envíe el resumen descrito para prepararlo (artículo 9.2.a del RGPD).",
        ).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("en el servidor no se guarda nada", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Todo lo demás funciona sin conexión.").performScrollTo().assertIsDisplayed()
        assertEquals(4, ConsentPolicy.CURRENT_VERSION)
    }
}
