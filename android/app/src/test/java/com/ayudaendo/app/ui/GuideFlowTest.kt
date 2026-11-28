package com.ayudaendo.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.fakes.bundledKnowledge
import com.ayudaendo.app.fakes.sampleProfile
import com.ayudaendo.app.ui.navigation.NavTags
import com.ayudaendo.app.ui.screens.guide.GuideSheetScreen
import com.ayudaendo.app.ui.screens.guide.GuideSheetUiState
import com.ayudaendo.app.ui.screens.guide.GuideTags
import com.ayudaendo.app.ui.screens.home.HomeTags
import com.ayudaendo.app.ui.screens.settings.SettingsTags
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.RiskProfile
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** P7-S6 "Guía": reached from Home and Settings, never a sixth tab; curated text only (SAF-6) with SAF-5 notes. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GuideFlowTest {
    @get:Rule
    val rule = createComposeRule()

    private val container = TestAppContainer().onboarded()
    private val content = bundledKnowledge()

    @After
    fun closeDatabase() = container.database.close()

    private fun openGuideFromHome() {
        rule.setMareaApp(container)
        rule.awaitTag(HomeTags.GUIDE)
        rule.onNodeWithTag(HomeTags.GUIDE).performScrollTo().performClick()
        rule.awaitTag(GuideTags.article(content.articles.first().id))
    }

    private fun back() = rule.onNodeWithContentDescription("Volver").performScrollTo().performClick()

    @Test
    fun homeOpensTheGuideAsADestinationNotATabAndBackReturnsHome() {
        rule.setMareaApp(container)
        rule.awaitTag(HomeTags.GUIDE)
        // The single primary action stays; the guide entry is secondary.
        rule.onNodeWithTag(HomeTags.CHECK_IN).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag(HomeTags.GUIDE).performScrollTo().performClick()
        rule.awaitTag(GuideTags.SEARCH)

        rule.onNode(hasText("Guía") and isHeading()).assertIsDisplayed()
        assertTrue(rule.onAllNodesTagged(NavTags.BAR).isEmpty())
        rule.onNode(hasText("Artículos") and isHeading()).performScrollTo().assertIsDisplayed()
        rule.onNode(hasText("Suplementos") and isHeading()).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Marea no es un dispositivo médico", substring = true).performScrollTo().assertIsDisplayed()

        back()
        rule.awaitTag(HomeTags.CHECK_IN)
        rule.onNodeWithTag(NavTags.BAR).assertIsDisplayed()
    }

    @Test
    fun settingsOpensTheGuide() {
        rule.setMareaApp(container)
        rule.awaitTag(NavTags.SETTINGS)
        rule.onNodeWithTag(NavTags.SETTINGS).performClick()
        rule.awaitTag(SettingsTags.GUIDE)
        rule.onNodeWithTag(SettingsTags.GUIDE).performScrollTo().performClick()
        rule.awaitTag(GuideTags.SEARCH)

        back()
        rule.awaitTag(SettingsTags.GUIDE)
    }

    /** P7-S2: every DRAFT item carries the visible editorial label in the list, also announced by TalkBack. */
    @Test
    fun everyDraftItemIsLabelledPendingClinicalReview() {
        openGuideFromHome()

        (content.articles.map { it.id } + content.supplements.map { it.id }).forEach { id ->
            rule.onNodeWithTag(GuideTags.draft(id), useUnmergedTree = true)
                .performScrollTo()
                .assertIsDisplayed()
                .assertContentDescriptionContains("Pendiente de revisión clínica", substring = true)
        }
    }

    @Test
    fun searchFoldsAccentsAndCaseAndShowsACalmMessageWithoutResults() {
        openGuideFromHome()
        rule.onNodeWithTag(GuideTags.SEARCH).assertContentDescriptionContains("Buscar en la guía", substring = true)

        rule.onNodeWithTag(GuideTags.SEARCH).performTextInput("curcuma")
        rule.awaitTag(GuideTags.sheet("turmeric_curcumin"))
        assertTrue(rule.onAllNodesTagged(GuideTags.sheet("magnesium_bisglycinate")).isEmpty())

        rule.onNodeWithTag(GuideTags.SEARCH).performTextClearance()
        rule.onNodeWithTag(GuideTags.SEARCH).performTextInput("SUENO")
        rule.awaitTag(GuideTags.article("sleep_and_pain"))

        rule.onNodeWithTag(GuideTags.SEARCH).performTextClearance()
        rule.onNodeWithTag(GuideTags.SEARCH).performTextInput("xilofono")
        rule.awaitTag(GuideTags.NO_RESULTS)
        rule.onNodeWithText("No hemos encontrado nada con esas palabras", substring = true).assertIsDisplayed()

        rule.onNodeWithTag(GuideTags.SEARCH).performTextClearance()
        rule.awaitTag(GuideTags.sheet("magnesium_bisglycinate"))
    }

    @Test
    fun aSheetShowsItsEvidenceInWordsItsWarningsItsDisclaimerAndPlainTextSources() {
        openGuideFromHome()
        val turmeric = content.supplements.first { it.id == "turmeric_curcumin" }
        rule.onNodeWithTag(GuideTags.sheet(turmeric.id)).performScrollTo().performClick()
        rule.awaitTag(GuideTags.EVIDENCE)

        rule.onNode(hasText(turmeric.sheet.compound) and isHeading()).assertIsDisplayed()
        rule.onNodeWithTag(GuideTags.draft(turmeric.id), useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Evidencia preliminar", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(turmeric.sheet.biologicalTarget, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(turmeric.sheet.suggestedBioavailabilityNotes, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        turmeric.sheet.warnings.forEach { rule.onNodeWithText(it, useUnmergedTree = true).performScrollTo().assertIsDisplayed() }
        rule.onNodeWithText(turmeric.sheet.mandatoryDisclaimer, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        turmeric.sources.forEach { source ->
            rule.onNodeWithText(source.title, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
            rule.onNodeWithText("${source.publisher} · ${source.year}", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
            // The URL is visible text only: nothing opens a browser.
            rule.onNodeWithText(source.url!!, useUnmergedTree = true).performScrollTo().assertIsDisplayed().assertHasNoClickAction()
        }
        rule.onNodeWithText("Marea no es un dispositivo médico", substring = true).performScrollTo().assertIsDisplayed()
        assertEquals("only the back button is clickable", 1, rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().size)

        back()
        rule.awaitTag(GuideTags.SEARCH)
    }

    /** The urgent-care article is information only: it links in-app to nothing, the emergency flow stays where it is. */
    @Test
    fun anArticleShowsItsTitleSummaryParagraphsAndSourcesAndLinksNowhere() {
        openGuideFromHome()
        val urgent = content.articles.first { it.id == "when_to_seek_urgent_care" }
        rule.onNodeWithTag(GuideTags.article(urgent.id)).performScrollTo().performClick()
        rule.awaitTag(GuideTags.SUMMARY)

        rule.onNode(hasText(urgent.title) and isHeading()).assertIsDisplayed()
        rule.onNodeWithTag(GuideTags.draft(urgent.id), useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText(urgent.summary, useUnmergedTree = true).assertIsDisplayed()
        urgent.paragraphs.forEach { rule.onNodeWithText(it, useUnmergedTree = true).performScrollTo().assertIsDisplayed() }
        urgent.sources.forEach { rule.onNodeWithText(it.title, useUnmergedTree = true).performScrollTo().assertIsDisplayed() }
        assertEquals("only the back button is clickable", 1, rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().size)

        back()
        rule.awaitTag(GuideTags.SEARCH)
    }

    /** SAF-5: the profile notes the sheet flags come first, highlighted; topics the sheet does not flag stay out. */
    @Test
    fun aSheetShowsTheMatchingProfileNotesFirst() {
        runBlocking { container.profiles.save(sampleProfile(risk = RiskProfile(pregnant = true, anticoagulants = true))) }
        openGuideFromHome()

        rule.onNodeWithTag(GuideTags.sheet("omega_3")).performScrollTo().performClick()
        rule.awaitTag(GuideTags.PROFILE_NOTES)
        // Omega-3 flags anticoagulants only.
        rule.onNodeWithTag(GuideTags.profileNote(Disclaimer.ANTICOAGULANTS), useUnmergedTree = true).assertIsDisplayed()
        assertTrue(rule.onAllNodesTagged(GuideTags.profileNote(Disclaimer.PREGNANCY)).isEmpty())
        val notesBottom = rule.onNodeWithTag(GuideTags.PROFILE_NOTES).fetchSemanticsNode().boundsInRoot.bottom
        val evidenceTop = rule.onNodeWithTag(GuideTags.EVIDENCE, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
        assertTrue("the profile notes come before the sheet", notesBottom <= evidenceTop)
        back()

        rule.awaitTag(GuideTags.SEARCH)
        rule.onNodeWithTag(GuideTags.sheet("turmeric_curcumin")).performScrollTo().performClick()
        rule.awaitTag(GuideTags.PROFILE_NOTES)
        rule.onNodeWithTag(GuideTags.profileNote(Disclaimer.PREGNANCY), useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag(GuideTags.profileNote(Disclaimer.ANTICOAGULANTS), useUnmergedTree = true).assertIsDisplayed()
        assertTrue(rule.onAllNodesTagged(GuideTags.profileNote(Disclaimer.BREASTFEEDING)).isEmpty())
        back()

        rule.awaitTag(GuideTags.SEARCH)
        rule.onNodeWithTag(GuideTags.sheet("magnesium_bisglycinate")).performScrollTo().performClick()
        rule.awaitTag(GuideTags.EVIDENCE)
        assertTrue(rule.onAllNodesTagged(GuideTags.PROFILE_NOTES).isEmpty())
    }

    /** SAF-6: a sheet detail renders curated text only and never composes a dose, whatever the profile. */
    @Test
    fun noSheetDetailRendersDoseLanguage() {
        assertTrue("the check catches a planted dose", DOSE.containsMatchIn("Toma 500 mg al día"))
        var state by mutableStateOf(GuideSheetUiState())
        rule.setContent { MareaTheme { GuideSheetScreen(state, onBack = {}, contentPadding = PaddingValues()) } }

        content.supplements.forEach { sheet ->
            state = GuideSheetUiState(loading = false, sheet = sheet, profileNotes = sheet.disclaimerFlags)
            rule.waitForIdle()
            val texts = rule.onRoot(useUnmergedTree = true).fetchSemanticsNode().let { root ->
                generateSequence(listOf(root)) { level -> level.flatMap { it.children }.takeIf { it.isNotEmpty() } }.flatten()
            }.flatMap { node ->
                (node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }) +
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            }.toList()
            assertTrue("${sheet.id} rendered nothing", texts.any { it == sheet.sheet.compound })
            texts.forEach { text -> assertFalse("${sheet.id} renders dose language: '$text'", DOSE.containsMatchIn(text)) }
        }
    }

    private fun ComposeContentTestRule.onAllNodesTagged(tag: String) =
        onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes()

    private companion object {
        val DOSE = Regex("""\b(mg|UI)\b|µg|cápsula|gotas|al día""", RegexOption.IGNORE_CASE)
    }
}
