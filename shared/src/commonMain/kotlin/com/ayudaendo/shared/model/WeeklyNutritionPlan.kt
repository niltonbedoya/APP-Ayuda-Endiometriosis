package com.ayudaendo.shared.model

import com.ayudaendo.shared.text.isNonBlankForEdge
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Weekly menu proposed by the `planificador` agent (`edge/src/core/contracts/weekly-nutrition-plan.ts`).
 * The rules of the edge contract are checked at construction, including on decode. The grocery list must still
 * be recomputed on-device from [days] (SAF-4); a received list is never trusted.
 */
@Serializable
data class WeeklyNutritionPlan(
    @SerialName("days") val days: List<MenuDay>,
    @SerialName("grocery_list") val groceryList: List<GroceryItem>,
    @SerialName("seasonality_notes") val seasonalityNotes: List<String>,
) {
    init {
        require(days.size <= MAX_DAYS) { "days must have at most $MAX_DAYS entries, had ${days.size}" }
        days.forEachIndexed { d, day ->
            require(day.dayIndex in DAY_INDEX_RANGE) { "days[$d].day_index must be in $DAY_INDEX_RANGE, was ${day.dayIndex}" }
            day.meals.forEachIndexed { m, meal -> checkMeal("days[$d].meals[$m]", meal) }
        }
        groceryList.forEachIndexed { i, line -> checkGroceryLine("grocery_list[$i]", line) }
    }

    /** The meal at [mealIndex] of the first day whose `day_index` is [dayIndex], or null when there is none. */
    fun mealAt(dayIndex: Int, mealIndex: Int): Meal? =
        days.firstOrNull { it.dayIndex == dayIndex }?.meals?.getOrNull(mealIndex)

    companion object {
        const val MAX_DAYS: Int = 7
        val DAY_INDEX_RANGE: IntRange = 1..7

        private fun checkMeal(path: String, meal: Meal) {
            require(meal.name.isNonBlankForEdge()) { "$path.name must not be blank" }
            val microbiota = requireNotNull(meal.microbiotaTags) { "$path.microbiota_tags is required in a weekly plan" }
            microbiota.forEachIndexed { t, tag -> require(tag.isNonBlankForEdge()) { "$path.microbiota_tags[$t] must not be blank" } }
            requireNotNull(meal.digestiveTags) { "$path.digestive_tags is required in a weekly plan" }
        }

        private fun checkGroceryLine(path: String, line: GroceryItem) {
            require(line.item.isNonBlankForEdge()) { "$path.item must not be blank" }
            require(line.displayName.isNonBlankForEdge()) { "$path.display_name must not be blank" }
            require(line.quantity.isFinite() && line.quantity >= 0.0) { "$path.quantity must be a finite number >= 0, was ${line.quantity}" }
            require(line.unit == line.unit.baseUnit) { "$path.unit must be a base unit (not kg or l), was ${line.unit.wire}" }
            line.sources.forEachIndexed { s, source -> require(source.isNonBlankForEdge()) { "$path.sources[$s] must not be blank" } }
        }
    }
}
