package com.ayudaendo.shared.model

import com.ayudaendo.shared.text.isNonBlankForEdge
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Weekly menu proposed by the `planificador` agent (`edge/src/core/contracts/weekly-nutrition-plan.ts`).
 * The rules of the edge contract are checked at construction, including on decode. Text limits count UTF-16 code
 * units (`String.length`), as Zod does. The grocery list must still be recomputed on-device from [days] (WEL-3);
 * a received list is never trusted.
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
            require(day.meals.size <= MAX_MEALS_PER_DAY) { "days[$d].meals must have at most $MAX_MEALS_PER_DAY entries, had ${day.meals.size}" }
            day.meals.forEachIndexed { m, meal -> checkMeal("days[$d].meals[$m]", meal) }
        }
        require(groceryList.size <= MAX_GROCERY_LINES) { "grocery_list must have at most $MAX_GROCERY_LINES entries, had ${groceryList.size}" }
        groceryList.forEachIndexed { i, line -> checkGroceryLine("grocery_list[$i]", line) }
        require(seasonalityNotes.size <= MAX_SEASONALITY_NOTES) {
            "seasonality_notes must have at most $MAX_SEASONALITY_NOTES entries, had ${seasonalityNotes.size}"
        }
        seasonalityNotes.forEachIndexed { n, note -> checkLength("seasonality_notes[$n]", note, MAX_TEXT_CHARS) }
    }

    /** The meal at [mealIndex] of the first day whose `day_index` is [dayIndex], or null when there is none. */
    fun mealAt(dayIndex: Int, mealIndex: Int): Meal? =
        days.firstOrNull { it.dayIndex == dayIndex }?.meals?.getOrNull(mealIndex)

    companion object {
        const val MAX_DAYS: Int = 7
        const val MAX_MEALS_PER_DAY: Int = 6
        const val MAX_INGREDIENTS_PER_MEAL: Int = 25
        const val MAX_MICROBIOTA_TAGS: Int = 10
        const val MAX_SEASONALITY_NOTES: Int = 10
        /** One line per ingredient of the largest plan the other bounds allow, as on the edge. */
        const val MAX_GROCERY_LINES: Int = MAX_DAYS * MAX_MEALS_PER_DAY * MAX_INGREDIENTS_PER_MEAL

        /** Longest meal or ingredient name, in UTF-16 code units. */
        const val MAX_NAME_CHARS: Int = 120

        /** Longest microbiota tag or seasonality note, in UTF-16 code units. */
        const val MAX_TEXT_CHARS: Int = 300

        val DAY_INDEX_RANGE: IntRange = 1..MAX_DAYS

        private fun checkMeal(path: String, meal: Meal) {
            require(meal.name.isNonBlankForEdge()) { "$path.name must not be blank" }
            checkLength("$path.name", meal.name, MAX_NAME_CHARS)
            require(meal.ingredients.size <= MAX_INGREDIENTS_PER_MEAL) {
                "$path.ingredients must have at most $MAX_INGREDIENTS_PER_MEAL entries, had ${meal.ingredients.size}"
            }
            meal.ingredients.forEachIndexed { i, ingredient -> checkLength("$path.ingredients[$i].name", ingredient.name, MAX_NAME_CHARS) }
            val microbiota = requireNotNull(meal.microbiotaTags) { "$path.microbiota_tags is required in a weekly plan" }
            require(microbiota.size <= MAX_MICROBIOTA_TAGS) {
                "$path.microbiota_tags must have at most $MAX_MICROBIOTA_TAGS entries, had ${microbiota.size}"
            }
            microbiota.forEachIndexed { t, tag ->
                require(tag.isNonBlankForEdge()) { "$path.microbiota_tags[$t] must not be blank" }
                checkLength("$path.microbiota_tags[$t]", tag, MAX_TEXT_CHARS)
            }
            requireNotNull(meal.digestiveTags) { "$path.digestive_tags is required in a weekly plan" }
        }

        private fun checkGroceryLine(path: String, line: GroceryItem) {
            require(line.item.isNonBlankForEdge()) { "$path.item must not be blank" }
            require(line.displayName.isNonBlankForEdge()) { "$path.display_name must not be blank" }
            require(line.quantity.isFinite() && line.quantity >= 0.0) { "$path.quantity must be a finite number >= 0, was ${line.quantity}" }
            require(line.unit == line.unit.baseUnit) { "$path.unit must be a base unit (not kg or l), was ${line.unit.wire}" }
            line.sources.forEachIndexed { s, source -> require(source.isNonBlankForEdge()) { "$path.sources[$s] must not be blank" } }
        }

        private fun checkLength(path: String, text: String, max: Int) {
            require(text.length <= max) { "$path must be at most $max characters, was ${text.length}" }
        }
    }
}
