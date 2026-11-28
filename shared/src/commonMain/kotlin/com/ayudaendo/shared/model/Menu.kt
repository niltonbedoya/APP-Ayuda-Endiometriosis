package com.ayudaendo.shared.model

import com.ayudaendo.shared.text.TextNormalizer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Ingredient units (rules-v1 §4). [wire] is the JSON value. */
@Serializable
enum class MeasureUnit(val wire: String) {
    @SerialName("g") G("g"),
    @SerialName("kg") KG("kg"),
    @SerialName("ml") ML("ml"),
    @SerialName("l") L("l"),
    @SerialName("unit") UNIT("unit"),
    @SerialName("tbsp") TBSP("tbsp"),
    @SerialName("tsp") TSP("tsp"),
    @SerialName("clove") CLOVE("clove"),
    @SerialName("bunch") BUNCH("bunch"),
    @SerialName("pinch") PINCH("pinch"),
    ;

    /** Unit that grocery lines are expressed in: mass in grams, volume in millilitres, others unchanged. */
    val baseUnit: MeasureUnit
        get() = when (this) {
            KG -> G
            L -> ML
            else -> this
        }

    /** Multiplier from this unit to [baseUnit]. */
    val toBaseFactor: Double
        get() = when (this) {
            KG, L -> 1000.0
            else -> 1.0
        }
}

/** Grocery aisle. The entry name is the wire code. */
@Serializable
enum class GroceryCategory {
    PRODUCE, FRUIT, FISH, MEAT, EGGS, DAIRY, DAIRY_ALT, LEGUMES, GRAINS, NUTS, SPICES, PANTRY, FROZEN, OTHER,
}

@Serializable
data class Ingredient(
    @SerialName("name") val name: String,
    @SerialName("quantity") val quantity: Double,
    @SerialName("unit") val unit: MeasureUnit,
    @SerialName("category") val category: GroceryCategory,
) {
    init {
        require(quantity.isFinite() && quantity > 0.0) { "quantity must be a finite number > 0, was $quantity" }
        require(TextNormalizer.normalize(name).isNotEmpty()) { "name must contain at least one letter or digit, was \"$name\"" }
    }
}

@Serializable
data class Meal(
    @SerialName("name") val name: String,
    @SerialName("ingredients") val ingredients: List<Ingredient>,
)

/** One menu day; disabled days are excluded from the grocery list. */
@Serializable
data class MenuDay(
    @SerialName("day_index") val dayIndex: Int,
    @SerialName("enabled") val enabled: Boolean,
    @SerialName("meals") val meals: List<Meal>,
)

/** One consolidated grocery line (rules-v1 §4 output item). */
@Serializable
data class GroceryItem(
    @SerialName("item") val item: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("quantity") val quantity: Double,
    @SerialName("unit") val unit: MeasureUnit,
    @SerialName("category") val category: GroceryCategory,
    @SerialName("checked") val checked: Boolean,
    @SerialName("sources") val sources: List<String>,
)
