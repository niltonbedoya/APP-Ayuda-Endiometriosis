package com.ayudaendo.shared.infusion

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * S10 (decision D4): the infusion catalog is a static, offline list grouped by moment and taste. The Kotlin
 * [InfusionCatalog.DEFAULT] equals `shared/contracts/catalog/infusions.json` entry by entry, every id belongs to a
 * group and every number sits in a sane kitchen range.
 */
class InfusionCatalogTest {
    private val json = Json { ignoreUnknownKeys = false }

    private fun file(): InfusionFile {
        val vectors = System.getProperty("vectorsDir") ?: fail("System property 'vectorsDir' is not set")
        val file = File(vectors).resolveSibling("catalog").resolve("infusions.json")
        assertTrue(file.isFile, "Missing catalog file ${file.absolutePath}")
        return json.decodeFromString(InfusionFile.serializer(), file.readText(Charsets.UTF_8))
    }

    @Test
    fun theKotlinCatalogEqualsTheJsonCatalog() {
        val file = file()
        val kotlin = InfusionCatalog.DEFAULT
        assertEquals(file.catalogVersion, kotlin.version, "catalog_version")
        assertEquals(file.infusions.map { it.id }, kotlin.infusions.map { it.id }, "infusion ids and order")
        file.infusions.zip(kotlin.infusions).forEach { (expected, actual) -> assertEquals(expected, actual, expected.id) }
    }

    @Test
    fun aboutTenToTwelveInfusionsWithUniqueIds() {
        val infusions = InfusionCatalog.DEFAULT.infusions
        assertTrue(infusions.size in 10..12, "size ${infusions.size}")
        assertEquals(infusions.size, infusions.map { it.id }.toSet().size, "ids are unique")
    }

    @Test
    fun everyGroupHasInfusionsAndEveryIdHasAGroup() {
        val catalog = InfusionCatalog.DEFAULT
        InfusionGroup.entries.forEach { group -> assertTrue(catalog.inGroup(group).isNotEmpty(), "empty group $group") }
        assertEquals(catalog.infusions.size, InfusionGroup.entries.sumOf { catalog.inGroup(it).size })
    }

    @Test
    fun everyNumberIsInASaneKitchenRange() {
        InfusionCatalog.DEFAULT.infusions.forEach {
            assertTrue(it.waterMl in 150..400, "${it.id} water ${it.waterMl}")
            assertTrue(it.waterCelsius in 70..100, "${it.id} temperature ${it.waterCelsius}")
            assertTrue(it.steepMinutes in 2..10, "${it.id} steeping ${it.steepMinutes}")
            assertTrue(it.plantAmount.quantity in 1..5, "${it.id} quantity ${it.plantAmount.quantity}")
        }
    }

    @Test
    fun noPlantSoldForMedicinalEffectsIsListed() {
        val banned = setOf("milk_thistle", "dandelion", "chasteberry", "licorice", "st_johns_wort", "senna", "star_anise")
        assertTrue(InfusionCatalog.DEFAULT.infusions.none { it.id in banned })
    }
}

@Serializable
private data class InfusionFile(
    @SerialName("catalog_version") val catalogVersion: String,
    val notes: String,
    val infusions: List<Infusion>,
)
