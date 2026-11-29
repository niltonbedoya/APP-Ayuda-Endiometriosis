package com.ayudaendo.shared.nutrition

import com.ayudaendo.shared.model.GroceryItem
import com.ayudaendo.shared.model.MenuDay
import com.ayudaendo.shared.text.CodePointOrder

/**
 * Builds the grocery list from the menu on the device (rules-v2 §4, WEL-3). An LLM-provided list is never
 * used: callers always recompute from the menu with this function.
 */
object GroceryConsolidator {
    /** Output order: ordinal by category, then item, then unit. */
    internal val LIST_ORDER: Comparator<GroceryItem> =
        compareBy<GroceryItem, String>(CodePointOrder) { it.category.name }
            .thenBy(CodePointOrder) { it.item }
            .thenBy(CodePointOrder) { it.unit.wire }

    /**
     * Consolidates the enabled [days]. `checked` is carried over from the first [previous] item with the
     * same `item` + `unit`; previous items that no longer appear are dropped.
     */
    fun consolidate(days: List<MenuDay>, previous: List<GroceryItem> = emptyList()): List<GroceryItem> {
        val checkedByKey = previous
            .distinctBy { LineKey(it.item, it.unit) }
            .associate { LineKey(it.item, it.unit) to it.checked }
        return GroceryLines.aggregate(days)
            .map { (key, line) ->
                GroceryItem(
                    item = key.item,
                    displayName = line.displayName,
                    quantity = GroceryLines.roundToCents(line.quantity),
                    unit = key.unit,
                    category = line.category,
                    checked = checkedByKey[key] ?: false,
                    sources = line.sources.sortedWith(CodePointOrder),
                )
            }
            .sortedWith(LIST_ORDER)
    }
}
