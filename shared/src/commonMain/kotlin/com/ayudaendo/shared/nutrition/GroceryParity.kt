package com.ayudaendo.shared.nutrition

import com.ayudaendo.shared.model.GroceryItem
import com.ayudaendo.shared.model.MenuDay
import com.ayudaendo.shared.text.sortedUniqueBy

/**
 * Checks the parity invariant of rules-v2 §4 (WEL-3): the list holds exactly one line per
 * `(normalize(name), base unit)` of the enabled days, each with the rounded sum of its quantities.
 */
object GroceryParity {
    const val MISSING_ITEM: String = "MISSING_ITEM"
    const val EXTRA_ITEM: String = "EXTRA_ITEM"
    const val WRONG_QUANTITY: String = "WRONG_QUANTITY"
    const val DUPLICATE_ITEM: String = "DUPLICATE_ITEM"

    /**
     * Sorted unique codes `<CODE>:<item>:<unit>`; an empty list means the list is in parity with the menu.
     * Quantities are compared exactly against the value [GroceryConsolidator] would produce.
     */
    fun violations(days: List<MenuDay>, list: List<GroceryItem>): List<String> {
        val expected = GroceryLines.aggregate(days)
        val seen = mutableSetOf<LineKey>()
        val codes = mutableListOf<String>()
        for (item in list) {
            val key = LineKey(item.item, item.unit)
            if (!seen.add(key)) codes += "$DUPLICATE_ITEM:$key"
            val line = expected[key]
            when {
                line == null -> codes += "$EXTRA_ITEM:$key"
                item.quantity != GroceryLines.roundToCents(line.quantity) -> codes += "$WRONG_QUANTITY:$key"
            }
        }
        expected.keys.filterNot { it in seen }.forEach { codes += "$MISSING_ITEM:$it" }
        return codes.sortedUniqueBy { it }
    }
}
