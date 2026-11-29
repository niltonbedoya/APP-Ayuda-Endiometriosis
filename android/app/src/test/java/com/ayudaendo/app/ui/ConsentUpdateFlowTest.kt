package com.ayudaendo.app.ui

import android.app.Application
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.BuildConfig
import com.ayudaendo.app.domain.consent.ConsentPolicy
import com.ayudaendo.app.domain.model.ConsentRecord
import com.ayudaendo.app.fakes.sampleProfile
import com.ayudaendo.app.ui.navigation.NavTags
import com.ayudaendo.app.ui.screens.home.HomeTags
import com.ayudaendo.app.ui.screens.onboarding.ConsentTags
import com.ayudaendo.shared.consent.ConsentDocument
import com.ayudaendo.shared.consent.ConsentRules
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

/**
 * Consent v5 (M6): the privacy policy, the terms of use and the wellness disclaimer, each accepted with its own
 * checkbox. Everyone who accepted an earlier text (v4 included) is asked again before the app opens, and until then
 * nothing is sent to the edge.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ConsentUpdateFlowTest {
    @get:Rule
    val rule = createComposeRule()

    private val container = TestAppContainer()

    @After
    fun closeDatabase() = container.database.close()

    private fun acceptedAnEarlierText(version: Int) = runBlocking {
        container.consents.save(ConsentRecord(version = version, acceptedAt = Instant.EPOCH))
        container.profiles.save(sampleProfile())
    }

    private fun check(document: ConsentDocument) = rule.onNodeWithTag(ConsentTags.check(document)).performScrollTo().performClick()

    private fun acceptButton() = rule.onNodeWithTag(ConsentTags.ACCEPT).performScrollTo()

    @Test
    fun aVersion4AcceptanceRoutesToTheVersion5ScreenAndNothingIsSent() {
        acceptedAnEarlierText(version = 4)
        rule.setMareaApp(container)

        rule.awaitTag(ConsentTags.ACCEPT)
        rule.onNodeWithText("Hemos actualizado estos textos. Léelos de nuevo para seguir usando Marea.").assertIsDisplayed()
        rule.onNodeWithTag(NavTags.HOME).assertDoesNotExist()
        rule.onNodeWithText("Versión 5 del consentimiento").performScrollTo().assertIsDisplayed()
        // The gate offers no menu or workout action. The real guard, that the gateway itself sends nothing before v5,
        // is pinned by HttpAgentGatewayTest.withAVersion4ConsentNothingIsSentUntilVersion5IsAccepted.
        assertEquals("the gate reaches no plan screen, so nothing is asked of the gateway", emptyList<Any>(), container.agentGateway.requests)
        assertEquals(4, runBlocking { container.consents.observe().first() }!!.version)
    }

    @Test
    fun theAcceptButtonStaysDisabledUntilAllThreeAreCheckedThenOpensTheApp() {
        acceptedAnEarlierText(version = 4)
        rule.setMareaApp(container)
        rule.awaitTag(ConsentTags.ACCEPT)

        acceptButton().assertIsNotEnabled()
        rule.onNodeWithText("Marca las tres casillas para continuar.").performScrollTo().assertIsDisplayed()
        check(ConsentDocument.WELLNESS_DISCLAIMER)
        acceptButton().assertIsNotEnabled()
        check(ConsentDocument.TERMS_OF_USE)
        acceptButton().assertIsNotEnabled()
        check(ConsentDocument.PRIVACY_POLICY)
        acceptButton().assertIsEnabled()
        check(ConsentDocument.TERMS_OF_USE)
        acceptButton().assertIsNotEnabled()
        check(ConsentDocument.TERMS_OF_USE)
        acceptButton().assertIsEnabled().performClick()

        rule.awaitTag(HomeTags.CHECK_IN)
        assertEquals(5, runBlocking { container.consents.observe().first() }!!.version)
    }

    @Test
    fun eachDocumentHasAnExplicitCheckboxASummaryAndALinkToItsPublicPage() {
        rule.setMareaApp(container)
        rule.awaitTag(ConsentTags.ACCEPT)

        rule.onNodeWithText("Acepto el aviso de bienestar: entiendo que Marea no es un dispositivo médico y no sustituye a una consulta.")
            .performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("He leído y acepto los términos de uso.").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(
            "He leído la política de privacidad y doy mi consentimiento explícito para que Marea guarde mis datos de salud cifrados en este " +
                "dispositivo y, solo cuando pida un menú, cambiar un plato o personalizar mi sesión de movimiento, envíe el resumen descrito " +
                "para prepararlo (artículo 9.2.a del RGPD).",
        ).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("sin finalidad médica ni diagnóstica", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Cuándo consultar", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("legislación española", substring = true).performScrollTo().assertIsDisplayed()

        val application = ApplicationProvider.getApplicationContext<Application>()
        for (document in ConsentDocument.entries) {
            rule.onNodeWithTag(ConsentTags.link(document)).performScrollTo().assertIsDisplayed().performClick()
            val opened = shadowOf(application).nextStartedActivity
            assertEquals(Intent.ACTION_VIEW, opened.action)
            assertEquals(ConsentRules.documentUrl(BuildConfig.EDGE_BASE_URL, document), opened.dataString)
        }
        assertTrue(ConsentRules.documentUrl(BuildConfig.EDGE_BASE_URL, ConsentDocument.PRIVACY_POLICY)!!.endsWith("/legal/privacidad"))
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
                "los valores de tu registro de hoy y las fases de tu ciclo. " +
                "Si cambias un plato, también tu menú actual y el mensaje que escribas. Nuestro servidor no guarda nada y lo pasa " +
                "a un servicio externo de inteligencia artificial (actualmente, Google Gemini) solo para preparar el menú o elegir ejercicios de nuestro catálogo. " +
                "Nunca se envían tus notas, tu nombre ni tu historial.",
        ).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("en el servidor no se guarda nada", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Todo lo demás funciona sin conexión.").performScrollTo().assertIsDisplayed()
        assertEquals(5, ConsentPolicy.CURRENT_VERSION)
    }
}
