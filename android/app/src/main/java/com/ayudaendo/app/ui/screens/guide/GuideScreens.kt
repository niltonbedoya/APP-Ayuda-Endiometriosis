package com.ayudaendo.app.ui.screens.guide

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.ayudaendo.app.R
import com.ayudaendo.app.ui.components.Labels
import com.ayudaendo.app.ui.components.MareaPreviews
import com.ayudaendo.app.ui.components.QuestionTitle
import com.ayudaendo.app.ui.components.ScreenColumn
import com.ayudaendo.app.ui.components.ScreenTitle
import com.ayudaendo.app.ui.components.SupportingText
import com.ayudaendo.app.ui.theme.Marea
import com.ayudaendo.app.ui.theme.MareaTheme
import com.ayudaendo.shared.knowledge.EditorialReview
import com.ayudaendo.shared.knowledge.KnowledgeArticle
import com.ayudaendo.shared.knowledge.KnowledgeSource
import com.ayudaendo.shared.knowledge.KnowledgeSupplement
import com.ayudaendo.shared.knowledge.ReviewStatus
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.EvidenceLevel
import com.ayudaendo.shared.model.SupplementFactSheet
import com.ayudaendo.app.domain.knowledge.KnowledgeSearchResult

object GuideTags {
    const val SEARCH = "guide_search"
    const val NO_RESULTS = "guide_no_results"
    const val UNAVAILABLE = "guide_unavailable"
    const val NOT_MEDICAL = "guide_not_medical"
    const val DETAIL_TITLE = "guide_detail_title"
    const val PROFILE_NOTES = "guide_profile_notes"
    const val EVIDENCE = "guide_evidence"
    const val TARGET = "guide_target"
    const val BIOAVAILABILITY = "guide_bioavailability"
    const val DISCLAIMER = "guide_disclaimer"
    const val SUMMARY = "guide_summary"

    fun article(id: String): String = "guide_article_$id"

    fun sheet(id: String): String = "guide_sheet_$id"

    fun itemTitle(id: String): String = "guide_item_title_$id"

    fun itemEvidence(id: String): String = "guide_item_evidence_$id"

    fun draft(id: String): String = "guide_draft_$id"

    fun profileNote(disclaimer: Disclaimer): String = "guide_profile_note_${disclaimer.name.lowercase()}"

    fun warning(index: Int): String = "guide_warning_$index"

    fun paragraph(index: Int): String = "guide_paragraph_$index"

    fun source(index: Int): String = "guide_source_$index"

    fun sourceMeta(index: Int): String = "guide_source_meta_$index"

    fun sourceUrl(index: Int): String = "guide_source_url_$index"
}

/**
 * "Guía" (P7-S6): a destination reached from Home and Settings, never a tab. A search field, then "Artículos" and
 * "Suplementos". Everything shown is curated content from the bundled file; nothing is generated and nothing is sent.
 */
@Composable
fun GuideScreen(state: GuideUiState, actions: GuideActions, contentPadding: PaddingValues) {
    ScreenColumn(contentPadding) {
        ScreenTitle(stringResource(R.string.guide_title), onBack = actions::back)
        SupportingText(stringResource(R.string.guide_intro))
        val searchDescription = stringResource(R.string.guide_search_cd)
        OutlinedTextField(
            value = state.query,
            onValueChange = actions::onQueryChange,
            label = { Text(stringResource(R.string.guide_search_label)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Search),
            textStyle = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Marea.spacing.touchTarget)
                .semantics { contentDescription = searchDescription }
                .testTag(GuideTags.SEARCH),
        )
        SupportingText(stringResource(R.string.guide_search_note))

        val result = state.result
        when {
            state.loading -> Unit
            state.failed || result == null -> CalmText(R.string.guide_unavailable, GuideTags.UNAVAILABLE)
            result.isEmpty -> CalmText(R.string.guide_no_results, GuideTags.NO_RESULTS)
            else -> Results(result, actions)
        }
        NotMedicalNote()
    }
}

@Composable
private fun Results(result: KnowledgeSearchResult, actions: GuideActions) {
    if (result.articles.isNotEmpty()) {
        QuestionTitle(stringResource(R.string.guide_articles))
        result.articles.forEach { article ->
            ItemCard(article.id, article.title, article.review, GuideTags.article(article.id), onClick = { actions.openArticle(article.id) }) {
                SupportingText(article.summary)
            }
        }
    }
    if (result.supplements.isNotEmpty()) {
        QuestionTitle(stringResource(R.string.guide_supplements))
        result.supplements.forEach { supplement ->
            ItemCard(supplement.id, supplement.sheet.compound, supplement.review, GuideTags.sheet(supplement.id), onClick = { actions.openSheet(supplement.id) }) {
                Text(
                    text = stringResource(Labels.evidence(supplement.sheet.evidenceLevel)),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(GuideTags.itemEvidence(supplement.id)),
                )
            }
        }
    }
}

/** One list entry: the whole card is the touch target (at least 48 dp) and TalkBack reads it as one item. */
@Composable
private fun ItemCard(id: String, title: String, review: EditorialReview, tag: String, onClick: () -> Unit, details: @Composable () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Marea.spacing.touchTarget)
            .testTag(tag),
    ) {
        Row(Modifier.padding(Marea.spacing.md), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Marea.spacing.xs)) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag(GuideTags.itemTitle(id)))
                details()
                DraftLabel(id, review)
            }
            Spacer(Modifier.width(Marea.spacing.sm))
            Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** P7-S2: a DRAFT item always says so, in words, in the list and on its detail. */
@Composable
private fun DraftLabel(id: String, review: EditorialReview) {
    if (review.status != ReviewStatus.DRAFT) return
    val description = stringResource(R.string.guide_draft_cd)
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Text(
            text = stringResource(R.string.guide_draft_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .padding(horizontal = Marea.spacing.sm, vertical = Marea.spacing.xs)
                .semantics { contentDescription = description }
                .testTag(GuideTags.draft(id)),
        )
    }
}

@Composable
private fun CalmText(@StringRes text: Int, tag: String) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag(tag),
    )
}

@Composable
private fun NotMedicalNote() {
    SupportingText(stringResource(R.string.guide_not_medical_device), modifier = Modifier.testTag(GuideTags.NOT_MEDICAL))
}

@Composable
private fun DetailHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier
            .semantics { heading() }
            .testTag(GuideTags.DETAIL_TITLE),
    )
}

@Composable
private fun Body(text: String, tag: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.testTag(tag))
}

/**
 * A supplement sheet: SAF-5 profile notes first, then the evidence level in words, what is known, absorption notes,
 * the warnings as a list, the mandatory disclaimer and the sources. SAF-6: curated text only, never a composed dose.
 */
@Composable
fun GuideSheetScreen(state: GuideSheetUiState, onBack: () -> Unit, contentPadding: PaddingValues) {
    ScreenColumn(contentPadding) {
        ScreenTitle(stringResource(R.string.guide_title), onBack = onBack)
        if (state.loading) return@ScreenColumn
        val supplement = state.sheet
        if (supplement == null) {
            CalmText(R.string.guide_unavailable, GuideTags.UNAVAILABLE)
            return@ScreenColumn
        }
        val sheet = supplement.sheet
        DetailHeading(sheet.compound)
        DraftLabel(supplement.id, supplement.review)
        if (state.profileNotes.isNotEmpty()) ProfileNotes(state.profileNotes)
        Text(
            text = stringResource(Labels.evidence(sheet.evidenceLevel)),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.testTag(GuideTags.EVIDENCE),
        )
        QuestionTitle(stringResource(R.string.guide_sheet_target))
        Body(sheet.biologicalTarget, GuideTags.TARGET)
        QuestionTitle(stringResource(R.string.guide_sheet_bioavailability))
        Body(sheet.suggestedBioavailabilityNotes, GuideTags.BIOAVAILABILITY)
        QuestionTitle(stringResource(R.string.guide_sheet_warnings))
        Column(verticalArrangement = Arrangement.spacedBy(Marea.spacing.sm)) {
            sheet.warnings.forEachIndexed { index, warning ->
                Row {
                    Text("•", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
                    Spacer(Modifier.width(Marea.spacing.sm))
                    Text(
                        text = warning,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(GuideTags.warning(index)),
                    )
                }
            }
        }
        QuestionTitle(stringResource(R.string.guide_sheet_disclaimer))
        Body(sheet.mandatoryDisclaimer, GuideTags.DISCLAIMER)
        Sources(supplement.sources)
        NotMedicalNote()
    }
}

/** SAF-5: one sentence per matching profile topic, highlighted with a heavier outline and a heading (never color alone). */
@Composable
private fun ProfileNotes(notes: List<Disclaimer>) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(GuideTags.PROFILE_NOTES),
    ) {
        Column(Modifier.padding(Marea.spacing.md), verticalArrangement = Arrangement.spacedBy(Marea.spacing.sm)) {
            QuestionTitle(stringResource(R.string.guide_profile_notes_title))
            notes.forEach { disclaimer ->
                profileNoteText(disclaimer)?.let { text ->
                    Text(stringResource(text), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag(GuideTags.profileNote(disclaimer)))
                }
            }
        }
    }
}

@StringRes
private fun profileNoteText(disclaimer: Disclaimer): Int? = when (disclaimer) {
    Disclaimer.PREGNANCY -> R.string.guide_profile_note_pregnancy
    Disclaimer.BREASTFEEDING -> R.string.guide_profile_note_breastfeeding
    Disclaimer.ANTICOAGULANTS -> R.string.guide_profile_note_anticoagulants
    // Every sheet carries its own mandatory disclaimer.
    Disclaimer.GENERAL_NOT_MEDICAL_ADVICE -> null
}

/** An article: title, summary, paragraphs and sources. Information only: it opens nothing, not even the emergency flow. */
@Composable
fun GuideArticleScreen(state: GuideArticleUiState, onBack: () -> Unit, contentPadding: PaddingValues) {
    ScreenColumn(contentPadding) {
        ScreenTitle(stringResource(R.string.guide_title), onBack = onBack)
        if (state.loading) return@ScreenColumn
        val article = state.article
        if (article == null) {
            CalmText(R.string.guide_unavailable, GuideTags.UNAVAILABLE)
            return@ScreenColumn
        }
        DetailHeading(article.title)
        DraftLabel(article.id, article.review)
        Text(
            text = article.summary,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.testTag(GuideTags.SUMMARY),
        )
        article.paragraphs.forEachIndexed { index, paragraph -> Body(paragraph, GuideTags.paragraph(index)) }
        Sources(article.sources)
        NotMedicalNote()
    }
}

/** Title, publisher and year; the URL is visible text only and opens nothing. */
@Composable
private fun Sources(sources: List<KnowledgeSource>) {
    QuestionTitle(stringResource(R.string.guide_sources))
    sources.forEachIndexed { index, source ->
        Column(verticalArrangement = Arrangement.spacedBy(Marea.spacing.xs)) {
            Text(source.title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.testTag(GuideTags.source(index)))
            SupportingText(stringResource(R.string.guide_source_meta, source.publisher, source.year), modifier = Modifier.testTag(GuideTags.sourceMeta(index)))
            source.url?.let { SupportingText(it, modifier = Modifier.testTag(GuideTags.sourceUrl(index))) }
        }
    }
}

private val previewSheet = KnowledgeSupplement(
    id = "ginger",
    sheet = SupplementFactSheet(
        compound = "Jengibre",
        biologicalTarget = "Actúa sobre vías de la inflamación y del dolor.",
        evidenceLevel = EvidenceLevel.MODERATE,
        suggestedBioavailabilityNotes = "Como especia en la cocina es distinto de un suplemento concentrado.",
        warnings = listOf("Puede aumentar el riesgo de sangrado si usas anticoagulantes."),
        mandatoryDisclaimer = "Esta ficha es información general, no una recomendación ni un consejo médico.",
    ),
    disclaimerFlags = listOf(Disclaimer.ANTICOAGULANTS),
    sources = listOf(KnowledgeSource("Ginger", "NCCIH", 2025, "https://www.nccih.nih.gov/health/ginger")),
    review = EditorialReview(ReviewStatus.DRAFT),
)

private val previewArticle = KnowledgeArticle(
    id = "sleep_and_pain",
    title = "El sueño y el dolor",
    summary = "Dormir mejor puede ayudar con el dolor.",
    paragraphs = listOf("El dolor y el sueño se influyen en las dos direcciones."),
    tags = emptyList(),
    sources = listOf(KnowledgeSource("Sleep", "NHS", 2024)),
    review = EditorialReview(ReviewStatus.DRAFT),
)

@MareaPreviews
@Composable
private fun GuideScreenPreview() {
    MareaTheme {
        GuideScreen(
            GuideUiState(loading = false, result = KnowledgeSearchResult(listOf(previewArticle), listOf(previewSheet))),
            NoGuideActions,
            PaddingValues(),
        )
    }
}

@MareaPreviews
@Composable
private fun GuideSheetScreenPreview() {
    MareaTheme {
        GuideSheetScreen(GuideSheetUiState(loading = false, sheet = previewSheet, profileNotes = listOf(Disclaimer.ANTICOAGULANTS)), {}, PaddingValues())
    }
}

@MareaPreviews
@Composable
private fun GuideArticleScreenPreview() {
    MareaTheme {
        GuideArticleScreen(GuideArticleUiState(loading = false, article = previewArticle), {}, PaddingValues())
    }
}
