package com.ayudaendo.shared.knowledge

import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.ExerciseId
import com.ayudaendo.shared.model.SupplementFactSheet
import com.ayudaendo.shared.text.isNonBlankForEdge
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

private val ISO_DATE = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")

/** A `YYYY-MM-DD` that names a real day, leap years included; the same rule as the edge contract. */
private fun isCalendarDate(value: String): Boolean {
    val (year, month, day) = value.split('-').map(String::toInt)
    if (month !in 1..12) return false
    val leap = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0
    val days = when (month) {
        2 -> if (leap) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }
    return day in 1..days
}
private val LOCALE = Regex("[a-z]{2}-[A-Z]{2}")
private const val HTTPS = "https://"

/** P7-S2 editorial workflow: every item is [DRAFT] until a clinical reviewer signs it off. */
@Serializable
enum class ReviewStatus { DRAFT, REVIEWED }

/** `REVIEWED` requires [reviewedBy] and an ISO [reviewedOn] (`YYYY-MM-DD`); `DRAFT` carries neither. */
@Serializable
data class EditorialReview(
    @SerialName("status") val status: ReviewStatus,
    @SerialName("reviewed_by") val reviewedBy: String? = null,
    @SerialName("reviewed_on") val reviewedOn: String? = null,
) {
    init {
        when (status) {
            ReviewStatus.DRAFT -> require(reviewedBy == null && reviewedOn == null) { "a DRAFT review carries no reviewer or date" }
            ReviewStatus.REVIEWED -> {
                require(reviewedBy?.isNonBlankForEdge() == true) { "a REVIEWED item needs reviewed_by" }
                require(reviewedOn != null && ISO_DATE.matches(reviewedOn) && isCalendarDate(reviewedOn)) { "a REVIEWED item needs reviewed_on as YYYY-MM-DD, was $reviewedOn" }
            }
        }
    }
}

/** A published source; [url] (https, no whitespace) only when it was checked to resolve. */
@Serializable
data class KnowledgeSource(
    @SerialName("title") val title: String,
    @SerialName("publisher") val publisher: String,
    @SerialName("year") val year: Int,
    @SerialName("url") val url: String? = null,
) {
    init {
        require(title.isNonBlankForEdge()) { "source title must not be blank" }
        require(publisher.isNonBlankForEdge()) { "source publisher must not be blank" }
        require(year in 1900..2100) { "source year must be in 1900..2100, was $year" }
        require(url == null || (url.startsWith(HTTPS) && url.length > HTTPS.length && url.drop(HTTPS.length).all { it.toString().isNonBlankForEdge() })) {
            "source url must be https without whitespace, was $url"
        }
    }
}

/**
 * A curated supplement sheet: the [SupplementFactSheet] contract plus the SAF-5 topics with a specific concern for
 * this compound ([disclaimerFlags], never the always-on general disclaimer), its sources and its review.
 */
@Serializable
data class KnowledgeSupplement(
    @SerialName("id") val id: String,
    @SerialName("sheet") val sheet: SupplementFactSheet,
    @SerialName("disclaimer_flags") val disclaimerFlags: List<Disclaimer>,
    @SerialName("sources") val sources: List<KnowledgeSource>,
    @SerialName("review") val review: EditorialReview,
) {
    init {
        require(ExerciseId.isValid(id)) { "knowledge id must match ${ExerciseId.PATTERN}, was \"$id\"" }
        require(Disclaimer.GENERAL_NOT_MEDICAL_ADVICE !in disclaimerFlags) { "$id: the general disclaimer always applies and is never a flag" }
        require(disclaimerFlags.toSet().size == disclaimerFlags.size) { "$id: repeated disclaimer flag" }
        require(sources.isNotEmpty()) { "$id: at least one source is required" }
    }
}

@Serializable
data class KnowledgeArticle(
    @SerialName("id") val id: String,
    @SerialName("title") val title: String,
    @SerialName("summary") val summary: String,
    @SerialName("paragraphs") val paragraphs: List<String>,
    @SerialName("tags") val tags: List<String>,
    @SerialName("sources") val sources: List<KnowledgeSource>,
    @SerialName("review") val review: EditorialReview,
) {
    init {
        require(ExerciseId.isValid(id)) { "knowledge id must match ${ExerciseId.PATTERN}, was \"$id\"" }
        require(title.isNonBlankForEdge() && summary.isNonBlankForEdge()) { "$id: title and summary must not be blank" }
        require(paragraphs.isNotEmpty() && paragraphs.all { it.isNonBlankForEdge() }) { "$id: paragraphs must be non-empty and not blank" }
        require(tags.all { it.isNonBlankForEdge() }) { "$id: tags must not be blank" }
        require(sources.isNotEmpty()) { "$id: at least one source is required" }
    }
}

/**
 * `shared/contracts/catalog/knowledge/<locale>.json` (P7-S1), mirroring `edge/src/core/contracts/knowledge-content.ts`:
 * curated user-facing content, never generated by a model (P7-S4). Ids are unique across sheets and articles.
 */
@Serializable
data class KnowledgeContent(
    @SerialName("content_version") val contentVersion: String,
    @SerialName("locale") val locale: String,
    @SerialName("notes") val notes: String,
    @SerialName("supplements") val supplements: List<KnowledgeSupplement>,
    @SerialName("articles") val articles: List<KnowledgeArticle>,
) {
    init {
        require(contentVersion == "1") { "unsupported content_version $contentVersion" }
        require(LOCALE.matches(locale)) { "locale must look like es-ES, was $locale" }
        require(supplements.isNotEmpty() && articles.isNotEmpty()) { "supplements and articles must not be empty" }
        val ids = supplements.map { it.id } + articles.map { it.id }
        require(ids.toSet().size == ids.size) { "knowledge ids must be unique across sheets and articles" }
    }
}

/**
 * Strict decoding: an unknown key (a dose field, say) fails instead of being dropped, and an explicit `null` fails
 * as it does in the edge schema, where optional fields are omitted, never null.
 */
object KnowledgeJson {
    val json: Json = Json {
        ignoreUnknownKeys = false
        explicitNulls = false
    }

    fun decode(text: String): KnowledgeContent {
        val element = json.parseToJsonElement(text)
        require(!element.containsNull()) { "knowledge content must omit optional fields, not set them to null" }
        return json.decodeFromJsonElement(KnowledgeContent.serializer(), element)
    }

    private fun JsonElement.containsNull(): Boolean = when (this) {
        is JsonNull -> true
        is JsonObject -> values.any { it.containsNull() }
        is JsonArray -> any { it.containsNull() }
        else -> false
    }
}
