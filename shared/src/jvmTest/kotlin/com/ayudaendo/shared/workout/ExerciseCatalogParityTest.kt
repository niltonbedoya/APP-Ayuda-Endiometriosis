package com.ayudaendo.shared.workout

import com.ayudaendo.shared.model.Modality
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * P6-S1: the Kotlin [ExerciseCatalog.DEFAULT] equals `shared/contracts/catalog/exercises.json`, the single source of
 * truth, entry by entry and in order. The file sits next to the golden vectors (`vectorsDir` system property).
 */
class ExerciseCatalogParityTest {
    private val json = Json { ignoreUnknownKeys = false }

    private fun catalogFile(): CatalogFile {
        val vectors = System.getProperty("vectorsDir") ?: fail("System property 'vectorsDir' is not set")
        val file = File(vectors).resolveSibling("catalog").resolve("exercises.json")
        assertTrue(file.isFile, "Missing catalog file ${file.absolutePath}")
        return json.decodeFromString(CatalogFile.serializer(), file.readText(Charsets.UTF_8))
    }

    @Test
    fun theKotlinCatalogEqualsTheJsonCatalog() {
        val file = catalogFile()
        val kotlin = ExerciseCatalog.DEFAULT
        assertEquals(file.catalogVersion, kotlin.version, "catalog_version")
        assertEquals(file.exercises.map { it.id }, kotlin.exercises.map { it.id }, "exercise ids and order")
        file.exercises.zip(kotlin.exercises).forEach { (expected, actual) -> assertEquals(expected, actual, expected.id) }
        assertEquals(file.defaultSessions.keys, kotlin.defaultSessions.keys, "default_sessions modalities")
        file.defaultSessions.forEach { (modality, ids) -> assertEquals(ids, kotlin.defaultSessions[modality], "default_sessions.$modality") }
    }
}

@Serializable
private data class CatalogFile(
    @SerialName("catalog_version") val catalogVersion: String,
    val notes: String,
    val exercises: List<CatalogExercise>,
    @SerialName("default_sessions") val defaultSessions: Map<Modality, List<String>>,
)
