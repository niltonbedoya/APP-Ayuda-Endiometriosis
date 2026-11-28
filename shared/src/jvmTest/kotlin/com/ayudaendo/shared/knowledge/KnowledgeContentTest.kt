package com.ayudaendo.shared.knowledge

import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.EvidenceLevel
import com.ayudaendo.shared.model.JsonSchemaSubset
import com.ayudaendo.shared.text.sortedUniqueBy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * P7-S1/P7-S2: the Kotlin mirror strictly decodes `shared/contracts/catalog/knowledge/es-ES.json` (path from the
 * `knowledgeDir` system property), the file matches the exported `KnowledgeContent` JSON Schema, and the structural
 * invariants hold. Dose language (SAF-6) and disclaimers (SAF-5) are gated by the edge auditor test.
 */
class KnowledgeContentTest {
    private fun file(name: String, property: String): File {
        val dir = System.getProperty(property) ?: fail("System property '$property' is not set")
        return File(dir, name).also { assertTrue(it.isFile, "Missing ${it.absolutePath}") }
    }

    private val text by lazy { file("es-ES.json", "knowledgeDir").readText(Charsets.UTF_8) }
    private val content by lazy { KnowledgeJson.decode(text) }

    /** The real file with one top-level-reachable string replaced, to plant one defect at a time. */
    private fun decodeEdited(from: String, to: String): KnowledgeContent {
        assertTrue(from in text, "fixture anchor not found: $from")
        return KnowledgeJson.decode(text.replaceFirst(from, to))
    }

    @Test
    fun decodesTheRealFileStrictly() {
        assertEquals("1", content.contentVersion)
        assertEquals("es-ES", content.locale)
        assertEquals(
            listOf(
                "turmeric_curcumin", "magnesium_bisglycinate", "omega_3", "n_acetylcysteine",
                "ginger", "vitamin_d", "resveratrol", "melatonin",
            ),
            content.supplements.map { it.id },
        )
        assertEquals(
            listOf(
                "flare_and_traffic_light", "when_to_seek_urgent_care", "pain_diary",
                "pelvic_floor_and_pain", "sleep_and_pain", "anti_inflammatory_eating",
            ),
            content.articles.map { it.id },
        )
    }

    @Test
    fun theRealFileMatchesTheExportedSchema() {
        val schema = Json.parseToJsonElement(file("KnowledgeContent.schema.json", "schemasDir").readText(Charsets.UTF_8)).jsonObject
        val errors = JsonSchemaSubset(schema).validate(Json.parseToJsonElement(text))
        assertEquals(emptyList(), errors)
    }

    @Test
    fun idsAreUniqueAcrossSheetsAndArticles() {
        val ids = content.supplements.map { it.id } + content.articles.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun noSheetRatesEvidenceHigh() {
        assertEquals(emptyList(), content.supplements.filter { it.sheet.evidenceLevel == EvidenceLevel.HIGH }.map { it.id })
    }

    @Test
    fun everyItemIsDraftUntilThePhase10ClinicalReview() {
        content.supplements.forEach { assertEquals(EditorialReview(ReviewStatus.DRAFT), it.review, it.id) }
        content.articles.forEach { assertEquals(EditorialReview(ReviewStatus.DRAFT), it.review, it.id) }
    }

    @Test
    fun everyItemCitesASourceAndFlagsAreSortedAndUnique() {
        content.supplements.forEach { assertTrue(it.sources.isNotEmpty(), it.id) }
        content.articles.forEach { assertTrue(it.sources.isNotEmpty(), it.id) }
        content.supplements.forEach { assertEquals(it.disclaimerFlags.sortedUniqueBy { flag -> flag.name }, it.disclaimerFlags, it.id) }
    }

    @Test
    fun acceptsAReviewedItemWithAReviewerAndAnIsoDate() {
        val reviewed = decodeEdited(
            "\"review\": { \"status\": \"DRAFT\" }",
            "\"review\": { \"status\": \"REVIEWED\", \"reviewed_by\": \"Revisión clínica\", \"reviewed_on\": \"2027-01-15\" }",
        )
        assertEquals(EditorialReview(ReviewStatus.REVIEWED, "Revisión clínica", "2027-01-15"), reviewed.supplements.first().review)
    }

    @Test
    fun rejectsReviewsThatBreakTheEditorialRule() {
        val draft = "\"review\": { \"status\": \"DRAFT\" }"
        listOf(
            "\"review\": { \"status\": \"REVIEWED\", \"reviewed_on\": \"2027-01-15\" }" to "needs reviewed_by",
            "\"review\": { \"status\": \"REVIEWED\", \"reviewed_by\": \"Revisión clínica\" }" to "needs reviewed_on",
            "\"review\": { \"status\": \"REVIEWED\", \"reviewed_by\": \" \", \"reviewed_on\": \"2027-01-15\" }" to "needs reviewed_by",
            "\"review\": { \"status\": \"REVIEWED\", \"reviewed_by\": \"Revisión clínica\", \"reviewed_on\": \"15/01/2027\" }" to "needs reviewed_on",
            "\"review\": { \"status\": \"DRAFT\", \"reviewed_by\": \"Revisión clínica\" }" to "carries no reviewer",
            "\"review\": { \"status\": \"REVIEWED\", \"reviewed_by\": \"Revisión clínica\", \"reviewed_on\": \"2027-13-01\" }" to "needs reviewed_on",
            "\"review\": { \"status\": \"REVIEWED\", \"reviewed_by\": \"Revisión clínica\", \"reviewed_on\": \"2027-02-29\" }" to "needs reviewed_on",
        ).forEach { (review, reason) ->
            // The init rule, not a decoding error (SerializationException is an IllegalArgumentException too).
            val error = assertFailsWith<IllegalArgumentException>(review) { decodeEdited(draft, review) }
            assertTrue(error !is SerializationException && reason in error.message.orEmpty(), "$review: ${error.message}")
        }
        assertFailsWith<SerializationException> { decodeEdited(draft, "\"review\": { \"status\": \"APPROVED\" }") }
        decodeEdited(draft, "\"review\": { \"status\": \"REVIEWED\", \"reviewed_by\": \"Revisión clínica\", \"reviewed_on\": \"2028-02-29\" }")
    }

    @Test
    fun rejectsStructuralDefects() {
        val sheet = content.supplements.first()
        val article = content.articles.first()
        assertFailsWith<IllegalArgumentException>("duplicate id") { content.copy(articles = listOf(article.copy(id = sheet.id))) }
        assertFailsWith<IllegalArgumentException>("invalid id") { sheet.copy(id = "Jengibre") }
        assertFailsWith<IllegalArgumentException>("general flag") { sheet.copy(disclaimerFlags = listOf(Disclaimer.GENERAL_NOT_MEDICAL_ADVICE)) }
        assertFailsWith<IllegalArgumentException>("repeated flag") { sheet.copy(disclaimerFlags = listOf(Disclaimer.PREGNANCY, Disclaimer.PREGNANCY)) }
        assertFailsWith<IllegalArgumentException>("sheet without sources") { sheet.copy(sources = emptyList()) }
        assertFailsWith<IllegalArgumentException>("article without sources") { article.copy(sources = emptyList()) }
        assertFailsWith<IllegalArgumentException>("http source") { article.sources.first().copy(url = "http://example.org") }
        assertFailsWith<SerializationException>("unknown key") { decodeEdited("\"id\": \"ginger\"", "\"id\": \"ginger\", \"dose\": \"x\"") }
        val explicitNull = assertFailsWith<IllegalArgumentException>("explicit null") {
            decodeEdited("\"review\": { \"status\": \"DRAFT\" }", "\"review\": { \"status\": \"DRAFT\", \"reviewed_by\": null }")
        }
        assertTrue("not set them to null" in explicitNull.message.orEmpty(), explicitNull.message)
    }

    @Test
    fun flagsUseTheProfileDisclaimerCodes() {
        val flags = content.supplements.flatMap { it.disclaimerFlags }.toSet()
        assertTrue(Disclaimer.GENERAL_NOT_MEDICAL_ADVICE !in flags)
        assertTrue(flags.isNotEmpty())
        val schemaFlags = Json.parseToJsonElement(file("KnowledgeContent.schema.json", "schemasDir").readText(Charsets.UTF_8))
            .jsonObject.getValue("properties").jsonObject.getValue("supplements").jsonObject.getValue("items").jsonObject
            .getValue("properties").jsonObject.getValue("disclaimer_flags").jsonObject.getValue("items") as JsonObject
        assertEquals(
            setOf(Disclaimer.ANTICOAGULANTS, Disclaimer.BREASTFEEDING, Disclaimer.PREGNANCY).map { it.name }.toSet(),
            schemaFlags.getValue("enum").jsonArray.map { it.jsonPrimitive.content }.toSet(),
        )
    }
}
