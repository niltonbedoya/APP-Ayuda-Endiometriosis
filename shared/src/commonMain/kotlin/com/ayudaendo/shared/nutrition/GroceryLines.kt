package com.ayudaendo.shared.nutrition

import com.ayudaendo.shared.model.GroceryCategory
import com.ayudaendo.shared.model.MeasureUnit
import com.ayudaendo.shared.model.MenuDay
import com.ayudaendo.shared.text.TextNormalizer
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sign

/** Identity of a grocery line: normalized name + base unit (rules-v1 §4). */
internal data class LineKey(val item: String, val unit: MeasureUnit) {
    /** `item:unit` as used in parity violation codes. */
    override fun toString(): String = "$item:${unit.wire}"
}

/** One aggregated line before it becomes a `GroceryItem`; [quantity] is the unrounded sum in base units. */
internal data class AggregatedLine(
    val displayName: String,
    val category: GroceryCategory,
    val quantity: Double,
    val sources: Set<String>,
)

/**
 * The single aggregation behind both [GroceryConsolidator] and [GroceryParity], so they can never
 * disagree on keys, unit conversion or summation order.
 */
internal object GroceryLines {
    /**
     * Lines of the enabled days keyed by [LineKey], in first-occurrence order (days, meals, ingredients).
     * Quantities are converted to the base unit and summed in that same order.
     */
    fun aggregate(days: List<MenuDay>): Map<LineKey, AggregatedLine> {
        val lines = LinkedHashMap<LineKey, AggregatedLine>()
        for (day in days) {
            if (!day.enabled) continue
            for (meal in day.meals) {
                for (ingredient in meal.ingredients) {
                    val key = LineKey(TextNormalizer.normalize(ingredient.name), ingredient.unit.baseUnit)
                    val amount = ingredient.quantity * ingredient.unit.toBaseFactor
                    val existing = lines[key]
                    lines[key] = existing?.copy(quantity = existing.quantity + amount, sources = existing.sources + meal.name)
                        ?: AggregatedLine(ingredient.name.trim(), ingredient.category, amount, setOf(meal.name))
                }
            }
        }
        return lines
    }

    /**
     * Rounds half away from zero to 2 decimals. `kotlin.math.round` rounds half to even, so the tie is
     * resolved explicitly on the IEEE-754 value of `|x| * 100`.
     */
    fun roundToCents(value: Double): Double {
        val scaled = abs(value) * 100
        val whole = floor(scaled)
        val rounded = if (scaled - whole >= 0.5) whole + 1 else whole
        return sign(value) * rounded / 100
    }
}
