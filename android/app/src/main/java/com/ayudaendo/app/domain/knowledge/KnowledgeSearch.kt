package com.ayudaendo.app.domain.knowledge

import com.ayudaendo.app.domain.port.KnowledgeRepository
import com.ayudaendo.shared.knowledge.KnowledgeArticle
import com.ayudaendo.shared.knowledge.KnowledgeContent
import com.ayudaendo.shared.knowledge.KnowledgeSupplement
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.text.TextNormalizer
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Matches, best first: the order is part of the ranking. */
private enum class MatchTier { TITLE, SUMMARY, BODY }

/** What the guide lists for a query: articles and supplement sheets, each ranked on its own. */
data class KnowledgeSearchResult(val articles: List<KnowledgeArticle>, val supplements: List<KnowledgeSupplement>) {
    val isEmpty: Boolean get() = articles.isEmpty() && supplements.isEmpty()
}

/** One searchable item, its text folded once by the shared [TextNormalizer] (accents and case). */
private class Entry<T>(val id: String, val item: T, title: String, summary: String, body: List<String>) {
    private val fields: List<Pair<MatchTier, String>> =
        listOf(MatchTier.TITLE to title, MatchTier.SUMMARY to summary) + body.map { MatchTier.BODY to it }
    private val folded: List<Pair<MatchTier, String>> = fields.map { (tier, text) -> tier to TextNormalizer.normalize(text) }
    private val all: String = folded.joinToString(" ") { it.second }

    /**
     * The best field that holds every query word, or [MatchTier.BODY] when the words are spread over several fields;
     * null when a word is missing.
     */
    fun tier(words: List<String>): MatchTier? {
        if (words.any { it !in all }) return null
        return folded.firstOrNull { (_, text) -> words.all { it in text } }?.first ?: MatchTier.BODY
    }
}

/**
 * P7-S5 (ADR-0006): on-device full-text search over the curated content, in memory. Titles, summaries, every sheet
 * field and every article paragraph are searched; a sheet's title is its compound and its summary its biological
 * target. Every query word must appear (as part of a word). Ranking is deterministic: title, then summary, then body,
 * then id. A query with no letters or digits shows everything, in content order. The query is never kept.
 */
class KnowledgeIndex(private val content: KnowledgeContent) {
    private val articles = content.articles.map { Entry(it.id, it, it.title, it.summary, it.paragraphs) }
    private val supplements = content.supplements.map {
        val sheet = it.sheet
        Entry(it.id, it, sheet.compound, sheet.biologicalTarget, listOf(sheet.suggestedBioavailabilityNotes) + sheet.warnings + sheet.mandatoryDisclaimer)
    }

    fun search(query: String): KnowledgeSearchResult {
        val words = TextNormalizer.normalize(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return KnowledgeSearchResult(content.articles, content.supplements)
        return KnowledgeSearchResult(rank(articles, words), rank(supplements, words))
    }

    private fun <T> rank(entries: List<Entry<T>>, words: List<String>): List<T> = entries
        .mapNotNull { entry -> entry.tier(words)?.let { tier -> Triple(tier, entry.id, entry.item) } }
        .sortedWith(compareBy<Triple<MatchTier, String, T>> { it.first }.thenBy { it.second })
        .map { it.third }
}

/** Builds the index once from the bundled content and searches it. Nothing is stored, logged or sent. */
class SearchKnowledgeUseCase(private val repository: KnowledgeRepository) {
    private val lock = Mutex()
    private var index: KnowledgeIndex? = null

    suspend operator fun invoke(query: String): KnowledgeSearchResult = index().search(query)

    private suspend fun index(): KnowledgeIndex = lock.withLock {
        index ?: KnowledgeIndex(repository.content()).also { index = it }
    }
}

/** Detail screens open an item by its stable id. */
class FindKnowledgeItemUseCase(private val repository: KnowledgeRepository) {
    suspend fun sheet(id: String): KnowledgeSupplement? = repository.content().supplements.firstOrNull { it.id == id }

    suspend fun article(id: String): KnowledgeArticle? = repository.content().articles.firstOrNull { it.id == id }
}

/**
 * SAF-5 on a sheet: the profile disclaimers ([com.ayudaendo.app.domain.safety.ObserveProfileDisclaimersUseCase]) that
 * this compound flags as a specific concern, in the profile's order.
 */
fun KnowledgeSupplement.profileNotes(profileDisclaimers: List<Disclaimer>): List<Disclaimer> =
    profileDisclaimers.filter { it != Disclaimer.GENERAL_NOT_MEDICAL_ADVICE && it in disclaimerFlags }
