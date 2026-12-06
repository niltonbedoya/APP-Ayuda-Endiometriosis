package com.ayudaendo.shared.infusion

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Moments and tastes an infusion is grouped by (decision D4). Never an effect on the body: a group says when the
 * cup fits the day or how it tastes, nothing more.
 */
@Serializable
enum class InfusionGroup { AFTER_MEAL, AFTERNOON, NIGHT, WARM_SPICED }

/** Everyday kitchen measures for the amount of plant. */
@Serializable
enum class PlantUnit { TEASPOON, TABLESPOON, SLICE, STICK, POD }

@Serializable
data class PlantAmount(
    @SerialName("quantity") val quantity: Int,
    @SerialName("unit") val unit: PlantUnit,
) {
    init {
        require(quantity >= 1) { "quantity must be >= 1, was $quantity" }
    }
}

/**
 * One infusion of `shared/contracts/catalog/infusions.json`. The name, taste description and preparation steps are
 * es-ES app resources keyed by [id]; the numbers below are shown next to them.
 */
@Serializable
data class Infusion(
    @SerialName("id") val id: String,
    @SerialName("group") val group: InfusionGroup,
    @SerialName("plant_amount") val plantAmount: PlantAmount,
    @SerialName("water_ml") val waterMl: Int,
    @SerialName("water_celsius") val waterCelsius: Int,
    @SerialName("steep_minutes") val steepMinutes: Int,
) {
    init {
        require(Regex("[a-z][a-z0-9_]*").matches(id)) { "infusion id must be snake_case, was \"$id\"" }
        require(waterMl in 150..400) { "$id: water_ml must be in 150..400, was $waterMl" }
        require(waterCelsius in 70..100) { "$id: water_celsius must be in 70..100, was $waterCelsius" }
        require(steepMinutes in 2..10) { "$id: steep_minutes must be in 2..10, was $steepMinutes" }
    }
}

/**
 * The static, offline list of everyday infusions. [DEFAULT] mirrors `shared/contracts/catalog/infusions.json`
 * exactly; a jvmTest parity check compares them entry by entry.
 */
class InfusionCatalog(val version: String, val infusions: List<Infusion>) {
    private val index: Map<String, Infusion> = infusions.associateBy { it.id }

    init {
        require(index.size == infusions.size) { "infusion ids must be unique" }
    }

    fun byId(id: String): Infusion? = index[id]

    fun inGroup(group: InfusionGroup): List<Infusion> = infusions.filter { it.group == group }

    companion object {
        private fun infusion(id: String, group: InfusionGroup, quantity: Int, unit: PlantUnit, waterMl: Int, waterCelsius: Int, steepMinutes: Int) =
            Infusion(id, group, PlantAmount(quantity, unit), waterMl, waterCelsius, steepMinutes)

        /** Catalog version 1, as committed in `shared/contracts/catalog/infusions.json`. */
        val DEFAULT: InfusionCatalog = InfusionCatalog(
            version = "1",
            infusions = listOf(
                infusion("chamomile", InfusionGroup.AFTER_MEAL, 1, PlantUnit.TABLESPOON, 250, 95, 5),
                infusion("peppermint", InfusionGroup.AFTER_MEAL, 1, PlantUnit.TABLESPOON, 250, 90, 5),
                infusion("fennel", InfusionGroup.AFTER_MEAL, 1, PlantUnit.TEASPOON, 250, 100, 8),
                infusion("rooibos", InfusionGroup.AFTERNOON, 1, PlantUnit.TEASPOON, 250, 95, 6),
                infusion("lemon_verbena", InfusionGroup.AFTERNOON, 1, PlantUnit.TABLESPOON, 250, 90, 5),
                infusion("poleo_mint", InfusionGroup.AFTERNOON, 1, PlantUnit.TEASPOON, 200, 90, 4),
                infusion("linden", InfusionGroup.NIGHT, 1, PlantUnit.TABLESPOON, 250, 90, 8),
                infusion("lemon_balm", InfusionGroup.NIGHT, 1, PlantUnit.TABLESPOON, 250, 90, 6),
                infusion("lavender", InfusionGroup.NIGHT, 1, PlantUnit.TEASPOON, 250, 85, 4),
                infusion("ginger_lemon", InfusionGroup.WARM_SPICED, 3, PlantUnit.SLICE, 300, 100, 8),
                infusion("cinnamon", InfusionGroup.WARM_SPICED, 1, PlantUnit.STICK, 300, 100, 10),
                infusion("cardamom", InfusionGroup.WARM_SPICED, 2, PlantUnit.POD, 250, 100, 7),
            ),
        )
    }
}
