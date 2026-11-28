package com.ayudaendo.app.ui

import android.app.Application
import android.content.Intent
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.ui.components.WellnessNoticeTags
import com.ayudaendo.app.ui.navigation.NavTags
import com.ayudaendo.app.ui.screens.help.HelpTags
import com.ayudaendo.app.ui.screens.home.HomeTags
import com.ayudaendo.app.ui.screens.settings.SettingsTags
import com.ayudaendo.shared.checkin.TrafficLightClassifier
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

/**
 * WEL-1 on Android: the static "Cuándo consultar" page, reachable from Home and Settings, offline and the same for any
 * records, and the wellness notice on the menu, movement and calendar screens.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WellnessFlowTest {
    @get:Rule
    val rule = createComposeRule()

    // The fake gateway answers OFFLINE by default: every test here runs without a network.
    private val container = TestAppContainer().onboarded()

    @After
    fun closeDatabase() = container.database.close()

    private fun openHelpFromHome() {
        rule.awaitTag(HomeTags.HELP)
        rule.onNodeWithTag(HomeTags.HELP).performScrollTo().performClick()
        rule.awaitTag(HelpTags.SCREEN)
    }

    private fun assertHelpContent() {
        listOf(
            "Cuándo consultar",
            "Marea te ayuda a conocer tus propios patrones de energía y bienestar. No evalúa lo que registras ni sustituye a un profesional sanitario.",
            "Si notas algo que te preocupa o que es muy distinto de lo habitual en ti, habla con tu profesional sanitario.",
            "Si crees que se trata de una urgencia, llama al 112.",
        ).forEach { rule.onNodeWithText(it).performScrollTo().assertIsDisplayed() }
        rule.onNodeWithTag(HelpTags.CALL).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Llamar al 112").assertIsDisplayed()
    }

    private fun save(pain: Int) = runBlocking {
        val checkIn = CheckIn(painScore = pain, energy = 3, bloating = 0, bleedingLevel = BleedingLevel.NONE)
        container.checkIns.save(DailyCheckIn(TODAY, checkIn, note = "nota $pain", trafficLight = TrafficLightClassifier.classify(checkIn)))
    }

    /** Every text on the help page, in tree order. */
    private fun helpTexts(): List<String> {
        rule.waitForIdle()
        val texts = mutableListOf<String>()
        fun collect(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { texts += it.text }
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { texts += it }
            node.children.forEach(::collect)
        }
        collect(rule.onNodeWithTag(HelpTags.SCREEN, useUnmergedTree = true).fetchSemanticsNode())
        return texts
    }

    @Test
    fun theHelpPageOpensFromHomeOfflineAndBackReturnsHome() {
        rule.setMareaApp(container)
        // The single primary action stays; the help entry is secondary.
        rule.awaitTag(HomeTags.CHECK_IN)
        rule.onNodeWithTag(HomeTags.CHECK_IN).performScrollTo().assertIsDisplayed()
        openHelpFromHome()

        assertHelpContent()
        assertTrue(container.agentGateway.requests.isEmpty())
        rule.onNodeWithContentDescription("Volver").performScrollTo().performClick()
        rule.awaitTag(HomeTags.CHECK_IN)
    }

    @Test
    fun theHelpPageOpensFromSettings() {
        rule.setMareaApp(container)
        rule.awaitTag(NavTags.SETTINGS)
        rule.onNodeWithTag(NavTags.SETTINGS).performClick()
        rule.awaitTag(SettingsTags.HELP)
        rule.onNodeWithTag(SettingsTags.HELP).performScrollTo().performClick()
        rule.awaitTag(HelpTags.SCREEN)

        assertHelpContent()
        assertTrue(container.agentGateway.requests.isEmpty())
    }

    @Test
    fun theHelpPageIsTheSameWhateverTheUserRecorded() {
        rule.setMareaApp(container)
        openHelpFromHome()
        val withoutRecords = helpTexts()

        save(pain = 0)
        val calmDay = helpTexts()
        save(pain = 10)
        val hardDay = helpTexts()

        assertTrue(withoutRecords.isNotEmpty())
        assertEquals(withoutRecords, calmDay)
        assertEquals(withoutRecords, hardDay)
        assertTrue(hardDay.none { "nota 10" in it })

        // Home, still on the back stack, did read the records: only the help page ignores them.
        rule.onNodeWithContentDescription("Volver").performScrollTo().performClick()
        rule.awaitText("Registrado hoy")
    }

    @Test
    fun theCallButtonOpensTheDialerWith112AndNeverCalls() {
        rule.setMareaApp(container)
        openHelpFromHome()

        rule.onNodeWithTag(HelpTags.CALL).performScrollTo().performClick()

        val started = shadowOf(ApplicationProvider.getApplicationContext<Application>()).nextStartedActivity
        assertEquals(Intent.ACTION_DIAL, started.action)
        assertEquals("tel:112", started.dataString)
    }

    @Test
    fun theWellnessNoticeShowsOnTheMenuMovementAndCalendarScreens() {
        val notice = "Marea es una herramienta de bienestar y hábitos. No sustituye la consulta con un profesional sanitario."
        rule.setMareaApp(container)
        listOf(NavTags.NUTRITION, NavTags.MOVEMENT, NavTags.CALENDAR).forEach { tab ->
            rule.awaitTag(tab)
            rule.onNodeWithTag(tab).performClick()
            rule.awaitTag(WellnessNoticeTags.NOTICE)
            rule.onNodeWithTag(WellnessNoticeTags.NOTICE).performScrollTo().assertIsDisplayed()
            rule.onNodeWithText(notice).assertIsDisplayed()
        }
    }
}
