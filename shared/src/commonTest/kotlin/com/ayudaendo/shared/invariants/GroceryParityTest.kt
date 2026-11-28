package com.ayudaendo.shared.invariants

import com.ayudaendo.shared.day
import com.ayudaendo.shared.ingredient
import com.ayudaendo.shared.meal
import com.ayudaendo.shared.model.GroceryCategory
import com.ayudaendo.shared.model.GroceryItem
import com.ayudaendo.shared.model.MeasureUnit
import com.ayudaendo.shared.nutrition.GroceryConsolidator
import com.ayudaendo.shared.nutrition.GroceryParity
import kotlin.test.Test
import kotlin.test.assertEquals

/** SAF-4: the grocery list mirrors the enabled menu exactly (rules-v1 §4, parity invariant). */
class GroceryParityTest {
    private val menu = listOf(
        day(
            1,
            meal(
                "Crema",
                ingredient("Calabaza", 0.5, MeasureUnit.KG),
                ingredient("Cebolla", 1.0, MeasureUnit.UNIT),
            ),
            meal("Salmón al horno", ingredient("Salmón", 300.0, MeasureUnit.G, GroceryCategory.FISH)),
        ),
        day(2, meal("Asado", ingredient("CALABAZA", 250.0, MeasureUnit.G))),
        day(3, meal("Lentejas", ingredient("Lentejas", 200.0, MeasureUnit.G, GroceryCategory.LEGUMES)), enabled = false),
    )

    private val consolidated = GroceryConsolidator.consolidate(menu, emptyList())

    private fun item(item: String, quantity: Double, unit: MeasureUnit) =
        GroceryItem(item, item, quantity, unit, GroceryCategory.OTHER, false, emptyList())

    @Test
    fun consolidatedListHasNoViolations() {
        assertEquals(emptyList(), GroceryParity.violations(menu, consolidated))
    }

    @Test
    fun emptyMenuAndEmptyListHaveNoViolations() {
        assertEquals(emptyList(), GroceryParity.violations(emptyList(), emptyList()))
    }

    @Test
    fun detectsMissingItem() {
        assertEquals(
            listOf("MISSING_ITEM:cebolla:unit"),
            GroceryParity.violations(menu, consolidated.filterNot { it.item == "cebolla" }),
        )
    }

    @Test
    fun detectsExtraItem() {
        assertEquals(
            listOf("EXTRA_ITEM:chocolate:g"),
            GroceryParity.violations(menu, consolidated + item("chocolate", 100.0, MeasureUnit.G)),
        )
    }

    @Test
    fun itemOfADisabledDayIsExtra() {
        assertEquals(
            listOf("EXTRA_ITEM:lentejas:g"),
            GroceryParity.violations(menu, consolidated + item("lentejas", 200.0, MeasureUnit.G)),
        )
    }

    @Test
    fun sameItemWithAnotherUnitIsExtraAndMissing() {
        val wrongUnit = consolidated.map { if (it.item == "cebolla") it.copy(unit = MeasureUnit.G) else it }
        assertEquals(
            listOf("EXTRA_ITEM:cebolla:g", "MISSING_ITEM:cebolla:unit"),
            GroceryParity.violations(menu, wrongUnit),
        )
    }

    @Test
    fun detectsWrongQuantity() {
        val wrong = consolidated.map { if (it.item == "calabaza") it.copy(quantity = 500.0) else it }
        assertEquals(listOf("WRONG_QUANTITY:calabaza:g"), GroceryParity.violations(menu, wrong))
    }

    @Test
    fun detectsDuplicateLine() {
        val duplicated = consolidated + consolidated.first { it.item == "salmon" }
        assertEquals(listOf("DUPLICATE_ITEM:salmon:g"), GroceryParity.violations(menu, duplicated))
    }

    @Test
    fun usesTheSameNormalizationAsTheConsolidator() {
        val list = listOf(item("salmon", 300.0, MeasureUnit.G))
        val salmonOnly = listOf(day(1, meal("X", ingredient("  SALMÓN ", 0.3, MeasureUnit.KG))))
        assertEquals(emptyList(), GroceryParity.violations(salmonOnly, list))
    }

    @Test
    fun violationsAreSorted() {
        val broken = consolidated
            .filterNot { it.item == "salmon" }
            .map { if (it.item == "calabaza") it.copy(quantity = 1.0) else it } +
            item("azucar", 10.0, MeasureUnit.G)
        assertEquals(
            listOf("EXTRA_ITEM:azucar:g", "MISSING_ITEM:salmon:g", "WRONG_QUANTITY:calabaza:g"),
            GroceryParity.violations(menu, broken),
        )
    }
}
