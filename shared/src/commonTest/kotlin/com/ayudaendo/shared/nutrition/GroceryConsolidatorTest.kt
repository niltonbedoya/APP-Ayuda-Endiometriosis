package com.ayudaendo.shared.nutrition

import com.ayudaendo.shared.day
import com.ayudaendo.shared.ingredient
import com.ayudaendo.shared.meal
import com.ayudaendo.shared.model.GroceryCategory
import com.ayudaendo.shared.model.GroceryItem
import com.ayudaendo.shared.model.MeasureUnit
import kotlin.test.Test
import kotlin.test.assertEquals

/** rules-v1 §4. */
class GroceryConsolidatorTest {
    private fun single(vararg ingredients: com.ayudaendo.shared.model.Ingredient) =
        GroceryConsolidator.consolidate(listOf(day(1, meal("Comida", *ingredients))), emptyList())

    @Test
    fun emptyMenuGivesEmptyList() {
        assertEquals(emptyList(), GroceryConsolidator.consolidate(emptyList(), emptyList()))
    }

    @Test
    fun kilogramsConvertToGramsAndAdd() {
        val list = single(ingredient("Arroz", 0.5, MeasureUnit.KG), ingredient("Arroz", 200.0, MeasureUnit.G))
        assertEquals(1, list.size)
        assertEquals(700.0, list[0].quantity)
        assertEquals(MeasureUnit.G, list[0].unit)
    }

    @Test
    fun litresConvertToMillilitres() {
        val list = single(ingredient("Caldo", 1.5, MeasureUnit.L))
        assertEquals(1500.0, list[0].quantity)
        assertEquals(MeasureUnit.ML, list[0].unit)
    }

    @Test
    fun nonConvertibleUnitsKeepTheirUnit() {
        val units = listOf(
            MeasureUnit.UNIT, MeasureUnit.TBSP, MeasureUnit.TSP,
            MeasureUnit.CLOVE, MeasureUnit.BUNCH, MeasureUnit.PINCH,
        )
        units.forEach { unit ->
            val list = single(ingredient("Ajo", 2.0, unit))
            assertEquals(unit, list[0].unit, unit.wire)
            assertEquals(2.0, list[0].quantity, unit.wire)
        }
    }

    @Test
    fun keyIgnoresCaseAccentsAndSpacing() {
        val list = single(
            ingredient("Cúrcuma", 1.0, MeasureUnit.TSP, GroceryCategory.SPICES),
            ingredient("  CURCUMA ", 1.0, MeasureUnit.TSP, GroceryCategory.OTHER),
        )
        assertEquals(1, list.size)
        assertEquals("curcuma", list[0].item)
        assertEquals("Cúrcuma", list[0].displayName)
        assertEquals(GroceryCategory.SPICES, list[0].category)
        assertEquals(2.0, list[0].quantity)
    }

    @Test
    fun displayNameIsTheTrimmedFirstOccurrence() {
        val list = single(ingredient("  lima ", 1.0, MeasureUnit.UNIT), ingredient("Lima", 1.0, MeasureUnit.UNIT))
        assertEquals("lima", list[0].displayName)
    }

    @Test
    fun firstOccurrenceFollowsDayThenMealThenIngredientOrder() {
        val list = GroceryConsolidator.consolidate(
            listOf(
                day(1, meal("A", ingredient("Pera", 1.0, MeasureUnit.UNIT, GroceryCategory.FRUIT))),
                day(2, meal("B", ingredient("PERA", 1.0, MeasureUnit.UNIT, GroceryCategory.OTHER))),
            ),
            emptyList(),
        )
        assertEquals("Pera", list[0].displayName)
        assertEquals(GroceryCategory.FRUIT, list[0].category)
    }

    @Test
    fun incompatibleUnitsStayAsSeparateLines() {
        val list = single(ingredient("Jengibre", 10.0, MeasureUnit.G), ingredient("Jengibre", 1.0, MeasureUnit.UNIT))
        assertEquals(listOf(MeasureUnit.G, MeasureUnit.UNIT), list.map { it.unit })
        assertEquals(listOf(10.0, 1.0), list.map { it.quantity })
    }

    @Test
    fun massAndVolumeNeverMerge() {
        val list = single(ingredient("Miel", 0.1, MeasureUnit.KG), ingredient("Miel", 0.1, MeasureUnit.L))
        assertEquals(listOf(MeasureUnit.G, MeasureUnit.ML), list.map { it.unit })
    }

    @Test
    fun disabledDaysAreExcluded() {
        val list = GroceryConsolidator.consolidate(
            listOf(
                day(1, meal("A", ingredient("Pera", 1.0, MeasureUnit.UNIT))),
                day(2, meal("B", ingredient("Pera", 5.0, MeasureUnit.UNIT), ingredient("Kiwi", 1.0, MeasureUnit.UNIT)), enabled = false),
            ),
            emptyList(),
        )
        assertEquals(listOf("pera"), list.map { it.item })
        assertEquals(1.0, list[0].quantity)
    }

    @Test
    fun roundsHalfAwayFromZeroToTwoDecimals() {
        // 0.125 and 1.125 are exact in binary: half-even would give 0.12 / 1.12.
        assertEquals(0.13, single(ingredient("Sal", 0.125, MeasureUnit.PINCH)).single().quantity)
        assertEquals(1.13, single(ingredient("Sal", 1.125, MeasureUnit.PINCH)).single().quantity)
        assertEquals(0.63, single(ingredient("Sal", 0.625, MeasureUnit.PINCH)).single().quantity)
        assertEquals(0.12, single(ingredient("Sal", 0.124, MeasureUnit.PINCH)).single().quantity)
    }

    @Test
    fun roundsAfterSummingNotPerIngredient() {
        val list = single(ingredient("Sal", 0.004, MeasureUnit.TSP), ingredient("Sal", 0.004, MeasureUnit.TSP))
        assertEquals(0.01, list.single().quantity)
    }

    @Test
    fun sourcesAreUniqueMealNamesInOrdinalOrder() {
        val list = GroceryConsolidator.consolidate(
            listOf(
                day(
                    1,
                    meal("arroz con verduras", ingredient("Zanahoria", 1.0, MeasureUnit.UNIT)),
                    meal("Zumo", ingredient("Zanahoria", 1.0, MeasureUnit.UNIT)),
                ),
                day(2, meal("Zumo", ingredient("Zanahoria", 1.0, MeasureUnit.UNIT))),
            ),
            emptyList(),
        )
        assertEquals(listOf("Zumo", "arroz con verduras"), list.single().sources)
        assertEquals(3.0, list.single().quantity)
    }

    @Test
    fun outputIsSortedByCategoryThenItemThenUnit() {
        val list = single(
            ingredient("Uva", 1.0, MeasureUnit.UNIT, GroceryCategory.FRUIT),
            ingredient("Ajo", 1.0, MeasureUnit.UNIT, GroceryCategory.PRODUCE),
            ingredient("Ajo", 5.0, MeasureUnit.G, GroceryCategory.PRODUCE),
            ingredient("Apio", 1.0, MeasureUnit.BUNCH, GroceryCategory.PRODUCE),
            ingredient("Atún", 1.0, MeasureUnit.UNIT, GroceryCategory.FISH),
            ingredient("Avena", 50.0, MeasureUnit.G, GroceryCategory.GRAINS),
        )
        assertEquals(
            listOf("atun/unit", "uva/unit", "avena/g", "ajo/g", "ajo/unit", "apio/bunch"),
            list.map { "${it.item}/${it.unit.wire}" },
        )
    }

    @Test
    fun checkedStateCarriesOverByItemAndUnit() {
        val previous = listOf(
            GroceryItem("pera", "pera", 1.0, MeasureUnit.UNIT, GroceryCategory.FRUIT, true, listOf("A")),
            GroceryItem("arroz", "arroz", 1.0, MeasureUnit.UNIT, GroceryCategory.GRAINS, true, listOf("A")),
        )
        val list = GroceryConsolidator.consolidate(
            listOf(
                day(
                    1,
                    meal(
                        "A",
                        ingredient("Pera", 3.0, MeasureUnit.UNIT, GroceryCategory.FRUIT),
                        ingredient("Arroz", 100.0, MeasureUnit.G, GroceryCategory.GRAINS),
                    ),
                ),
            ),
            previous,
        )
        // "arroz" was checked as a unit line; the new line is in grams, so it starts unchecked.
        assertEquals(listOf("pera" to true, "arroz" to false), list.map { it.item to it.checked })
        assertEquals(3.0, list.first { it.item == "pera" }.quantity)
    }

    @Test
    fun stalePreviousItemsAreDropped() {
        val previous = listOf(
            GroceryItem("lentejas", "Lentejas", 200.0, MeasureUnit.G, GroceryCategory.LEGUMES, true, listOf("Lentejas")),
        )
        val list = GroceryConsolidator.consolidate(listOf(day(1, meal("A", ingredient("Pera", 1.0, MeasureUnit.UNIT)))), previous)
        assertEquals(listOf("pera"), list.map { it.item })
        assertEquals(false, list.single().checked)
    }
}
