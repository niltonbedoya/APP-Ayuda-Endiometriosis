package com.ayudaendo.app.domain

import com.ayudaendo.app.domain.knowledge.FindKnowledgeItemUseCase
import com.ayudaendo.app.domain.knowledge.KnowledgeIndex
import com.ayudaendo.app.domain.knowledge.SearchKnowledgeUseCase
import com.ayudaendo.app.domain.knowledge.profileNotes
import com.ayudaendo.app.domain.port.KnowledgeRepository
import com.ayudaendo.shared.knowledge.EditorialReview
import com.ayudaendo.shared.knowledge.KnowledgeArticle
import com.ayudaendo.shared.knowledge.KnowledgeContent
import com.ayudaendo.shared.knowledge.KnowledgeSource
import com.ayudaendo.shared.knowledge.KnowledgeSupplement
import com.ayudaendo.shared.knowledge.ReviewStatus
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.EvidenceLevel
import com.ayudaendo.shared.model.SupplementFactSheet
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val SOURCE = KnowledgeSource("A source", "A publisher", 2024)
private val DRAFT = EditorialReview(ReviewStatus.DRAFT)

private fun sheet(
    id: String,
    compound: String,
    target: String = "Actúa sobre la inflamación.",
    notes: String = "Se absorbe mejor con comida.",
    warnings: List<String> = listOf("Consulta con tu equipo médico."),
    flags: List<Disclaimer> = emptyList(),
) = KnowledgeSupplement(
    id = id,
    sheet = SupplementFactSheet(compound, target, EvidenceLevel.PRELIMINARY, notes, warnings, "Información general."),
    disclaimerFlags = flags,
    sources = listOf(SOURCE),
    review = DRAFT,
)

private fun article(id: String, title: String, summary: String = "Un resumen.", paragraphs: List<String> = listOf("Un párrafo.")) =
    KnowledgeArticle(id, title, summary, paragraphs, tags = emptyList(), sources = listOf(SOURCE), review = DRAFT)

private fun content(supplements: List<KnowledgeSupplement>, articles: List<KnowledgeArticle>) =
    KnowledgeContent(contentVersion = "1", locale = "es-ES", notes = "test", supplements = supplements, articles = articles)

private class FixedKnowledge(private val value: KnowledgeContent) : KnowledgeRepository {
    var loads = 0

    override suspend fun content(): KnowledgeContent {
        loads++
        return value
    }
}

class KnowledgeSearchTest {
    private val turmeric = sheet("turmeric", "Cúrcuma (curcumina)")
    private val magnesium = sheet("magnesium", "Magnesio", warnings = listOf("Puede dar molestias digestivas si hay problemas de riñón."))
    private val sleep = article("sleep", "El sueño y el dolor")
    private val diary = article("diary", "Diario de dolor", paragraphs = listOf("Anota también cómo has dormido y tu sueño."))

    private val index = KnowledgeIndex(content(listOf(turmeric, magnesium), listOf(sleep, diary)))

    @Test
    fun accentsAndCaseAreFoldedThroughTheSharedNormalizer() {
        assertEquals(listOf("turmeric"), index.search("curcuma").supplements.map { it.id })
        assertEquals(listOf("turmeric"), index.search("CÚRCUMA").supplements.map { it.id })
        assertEquals(listOf("sleep", "diary"), index.search("SUENO").articles.map { it.id })
    }

    @Test
    fun sheetFieldsAndArticleParagraphsAreSearched() {
        assertEquals(listOf("magnesium"), index.search("riñon").supplements.map { it.id })
        assertEquals(listOf("diary"), index.search("dormido").articles.map { it.id })
    }

    @Test
    fun titleMatchesComeFirstThenSummaryThenBodyThenId() {
        val byTitle = article("zeta", "Dolor y descanso")
        val bySummary = article("alpha", "Otra cosa", summary = "Habla de descanso.")
        val byBody = article("aaa", "Tercera", paragraphs = listOf("El descanso importa."))
        val alsoByTitle = article("beta", "Descanso activo")
        val ranked = KnowledgeIndex(content(listOf(turmeric), listOf(byBody, bySummary, byTitle, alsoByTitle))).search("descanso")

        assertEquals(listOf("beta", "zeta", "alpha", "aaa"), ranked.articles.map { it.id })
    }

    @Test
    fun everyWordOfTheQueryMustMatch() {
        assertEquals(listOf("diary"), index.search("dolor diario").articles.map { it.id })
        assertTrue(index.search("dolor curcuma").articles.isEmpty())
    }

    @Test
    fun anEmptyQueryShowsEverythingInContentOrder() {
        listOf("", "   ", "¿?").forEach { query ->
            val all = index.search(query)
            assertEquals(listOf("turmeric", "magnesium"), all.supplements.map { it.id })
            assertEquals(listOf("sleep", "diary"), all.articles.map { it.id })
        }
    }

    @Test
    fun noMatchGivesAnEmptyResult() {
        val none = index.search("xilofono")
        assertTrue(none.isEmpty)
        assertTrue(none.articles.isEmpty() && none.supplements.isEmpty())
    }

    @Test
    fun searchUseCaseLoadsTheContentOnceAndSearchesIt() = runTest {
        val repository = FixedKnowledge(content(listOf(turmeric, magnesium), listOf(sleep, diary)))
        val search = SearchKnowledgeUseCase(repository)

        assertEquals(listOf("turmeric"), search("curcuma").supplements.map { it.id })
        assertEquals(2, search("").articles.size)
        assertEquals(1, repository.loads)
    }

    /** P7-S5: queries are never stored, logged or sent. Search depends on the read-only content port and nothing else. */
    @Test
    fun searchHasNoPersistenceOrNetworkDependency() {
        val parameters = SearchKnowledgeUseCase::class.java.constructors.single().parameterTypes.toList()
        assertEquals(listOf(KnowledgeRepository::class.java), parameters)
        // The port can only hand content out: no method takes an argument, so a query can never reach it.
        KnowledgeRepository::class.java.declaredMethods.forEach { method ->
            val arguments = method.parameterTypes.filterNot { it.name == "kotlin.coroutines.Continuation" }
            assertTrue("${method.name} takes $arguments", arguments.isEmpty())
        }
    }

    @Test
    fun findReturnsASheetOrAnArticleById() = runTest {
        val find = FindKnowledgeItemUseCase(FixedKnowledge(content(listOf(turmeric), listOf(sleep))))
        assertEquals(turmeric, find.sheet("turmeric"))
        assertEquals(sleep, find.article("sleep"))
        assertNull(find.sheet("sleep"))
        assertNull(find.article("missing"))
    }

    /** SAF-5: a profile note shows only when the profile has the topic and the sheet flags it, in the profile's order. */
    @Test
    fun profileNotesAreTheProfileDisclaimersTheSheetFlags() {
        val flagged = sheet("nac", "NAC", flags = listOf(Disclaimer.PREGNANCY, Disclaimer.ANTICOAGULANTS))
        val profile = listOf(Disclaimer.ANTICOAGULANTS, Disclaimer.BREASTFEEDING, Disclaimer.PREGNANCY)

        assertEquals(listOf(Disclaimer.ANTICOAGULANTS, Disclaimer.PREGNANCY), flagged.profileNotes(profile))
        assertTrue(flagged.profileNotes(emptyList()).isEmpty())
        assertTrue(magnesium.profileNotes(profile).isEmpty())
        assertTrue(flagged.profileNotes(listOf(Disclaimer.GENERAL_NOT_MEDICAL_ADVICE)).isEmpty())
    }
}
