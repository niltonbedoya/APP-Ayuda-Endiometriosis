package com.ayudaendo.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.domain.knowledge.KnowledgeIndex
import com.ayudaendo.app.fakes.bundledKnowledge
import com.ayudaendo.app.ui.screens.guide.GuideArticleScreen
import com.ayudaendo.app.ui.screens.guide.GuideArticleUiState
import com.ayudaendo.app.ui.screens.guide.GuideScreen
import com.ayudaendo.app.ui.screens.guide.GuideSheetScreen
import com.ayudaendo.app.ui.screens.guide.GuideSheetUiState
import com.ayudaendo.app.ui.screens.guide.GuideTags
import com.ayudaendo.app.ui.screens.guide.GuideUiState
import com.ayudaendo.app.ui.screens.guide.NoGuideActions
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.knowledge.KnowledgeSource
import com.ayudaendo.shared.model.Disclaimer
import org.junit.Test
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * S7 for the guide: a 320 dp phone at 200 % text. Every card, label and paragraph stays inside the screen and renders
 * without clipping. Each node is scrolled into view on its own before its bounds are checked.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h568dp")
class GuideFitTest {
    @get:Rule
    val rule = createComposeRule()

    private val content = bundledKnowledge()

    private fun show(screen: @Composable () -> Unit) {
        rule.setContent { WithFontScale(LARGE_FONT_SCALE) { MareaTheme { screen() } } }
    }

    private fun assertTextFits(tag: String) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule).assertTextFits()
    }

    private fun sourceTags(sources: List<KnowledgeSource>): List<String> = sources.flatMapIndexed { index, source ->
        listOfNotNull(GuideTags.source(index), GuideTags.sourceMeta(index), source.url?.let { GuideTags.sourceUrl(index) })
    }

    @Test
    fun theGuideListFitsWithLargeText() {
        val all = KnowledgeIndex(content).search("")
        show { GuideScreen(GuideUiState(loading = false, result = all), NoGuideActions, contentPadding = PaddingValues()) }

        rule.onNodeWithTag(GuideTags.SEARCH).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule).assertHeightIsAtLeast(48.dp)
        assertTextFits(GuideTags.NOT_MEDICAL)
        (content.articles.map { GuideTags.article(it.id) to it.id } + content.supplements.map { GuideTags.sheet(it.id) to it.id }).forEach { (tag, id) ->
            val card = rule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertHorizontallyInside(rule).assertHeightIsAtLeast(48.dp)
            listOf(GuideTags.itemTitle(id), GuideTags.draft(id)).forEach { inner ->
                rule.onNodeWithTag(inner, useUnmergedTree = true).performScrollTo().assertTextFits().assertInside(card)
            }
        }
        content.supplements.forEach { assertTextFits(GuideTags.itemEvidence(it.id)) }
    }

    @Test
    fun theNoResultsMessageFitsWithLargeText() {
        val none = KnowledgeIndex(content).search("xilofono")
        show { GuideScreen(GuideUiState(loading = false, query = "xilofono", result = none), NoGuideActions, contentPadding = PaddingValues()) }

        assertTextFits(GuideTags.NO_RESULTS)
    }

    @Test
    fun aLongSheetWithEveryProfileNoteFitsWithLargeText() {
        val sheet = content.supplements.maxBy { it.disclaimerFlags.size * 10_000 + it.sheet.warnings.sumOf(String::length) }
        val notes = listOf(Disclaimer.ANTICOAGULANTS, Disclaimer.BREASTFEEDING, Disclaimer.PREGNANCY).filter { it in sheet.disclaimerFlags }
        show { GuideSheetScreen(GuideSheetUiState(loading = false, sheet = sheet, profileNotes = notes), onBack = {}, contentPadding = PaddingValues()) }

        val tags = listOf(GuideTags.DETAIL_TITLE, GuideTags.draft(sheet.id)) +
            notes.map(GuideTags::profileNote) +
            listOf(GuideTags.EVIDENCE, GuideTags.TARGET, GuideTags.BIOAVAILABILITY) +
            sheet.sheet.warnings.indices.map(GuideTags::warning) +
            listOf(GuideTags.DISCLAIMER) +
            sourceTags(sheet.sources) +
            listOf(GuideTags.NOT_MEDICAL)
        tags.forEach(::assertTextFits)
        rule.onNodeWithTag(GuideTags.PROFILE_NOTES).performScrollTo().assertHorizontallyInside(rule)
    }

    @Test
    fun aLongArticleFitsWithLargeText() {
        val article = content.articles.maxBy { it.paragraphs.sumOf(String::length) }
        show { GuideArticleScreen(GuideArticleUiState(loading = false, article = article), onBack = {}, contentPadding = PaddingValues()) }

        val tags = listOf(GuideTags.DETAIL_TITLE, GuideTags.draft(article.id), GuideTags.SUMMARY) +
            article.paragraphs.indices.map(GuideTags::paragraph) +
            sourceTags(article.sources) +
            listOf(GuideTags.NOT_MEDICAL)
        tags.forEach(::assertTextFits)
    }
}
