package com.ayudaendo.shared.model

import com.ayudaendo.shared.text.TextNormalizer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Ingredient units (rules-v2 §4). [wire] is the JSON value. */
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

/** Digestive-tolerance level. The entry name is the wire code. */
@Serializable
enum class DigestiveLevel { LOW, MEDIUM, HIGH }

/** Informational digestive-tolerance tags; they never block a meal on their own. */
@Serializable
data class DigestiveTags(
    @SerialName("gluten") val gluten: Boolean,
    @SerialName("dairy_casein") val dairyCasein: Boolean,
    @SerialName("histamine") val histamine: DigestiveLevel,
    @SerialName("legumes_lectins") val legumesLectins: Boolean,
    @SerialName("fodmap") val fodmap: DigestiveLevel,
)

/** The part of the day a meal belongs to (S9); the entry name is the wire code. */
@Serializable
enum class MealSlot { BREAKFAST, LUNCH, DINNER }

/**
 * One meal. [microbiotaTags] and [digestiveTags] are required inside a [WeeklyNutritionPlan] (checked there);
 * they are optional here so grocery inputs, which carry only ingredients, keep decoding. Absent tags are omitted.
 */
@Serializable
data class Meal(
    @SerialName("name") val name: String,
    @SerialName("ingredients") val ingredients: List<Ingredient>,
    @SerialName("microbiota_tags") val microbiotaTags: List<String>? = null,
    @SerialName("digestive_tags") val digestiveTags: DigestiveTags? = null,
    /** Optional: plans stored before slots existed have none. Omitted from the wire when absent. */
    @SerialName("slot") val slot: MealSlot? = null,
)

/** One menu day; disabled days are excluded from the grocery list. [batchCookingFlag] is omitted when absent. */
@Serializable
data class MenuDay(
    @SerialName("day_index") val dayIndex: Int,
    @SerialName("enabled") val enabled: Boolean,
    @SerialName("meals") val meals: List<Meal>,
    @SerialName("batch_cooking_flag") val batchCookingFlag: Boolean? = null,
)

/** One consolidated grocery line (rules-v2 §4 output item). */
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
