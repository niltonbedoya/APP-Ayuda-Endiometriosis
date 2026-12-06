package com.ayudaendo.shared.model

import com.ayudaendo.shared.ingredient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Kotlin mirror of `edge/src/core/contracts/weekly-nutrition-plan.ts` and `menu.ts`. */
class WeeklyNutritionPlanTest {
    private val json = AgentJson.json

    private fun rejected(block: () -> Unit): String =
        assertFailsWith<IllegalArgumentException> { block() }.message.orEmpty()

    @Test
    fun decodesTheSampleWithSnakeCaseWireNamesAndRoundTrips() {
        val plan = json.decodeFromString(WeeklyNutritionPlan.serializer(), AgentSamples.PLAN)

        val day = plan.days.first()
        assertEquals(1, day.dayIndex)
        assertEquals(true, day.batchCookingFlag)
        assertNull(plan.days[1].batchCookingFlag)
        val cream = day.meals.first()
        assertEquals(listOf("fibra soluble"), cream.microbiotaTags)
        assertEquals(
            DigestiveTags(gluten = false, dairyCasein = false, histamine = DigestiveLevel.LOW, legumesLectins = false, fodmap = DigestiveLevel.MEDIUM),
            cream.digestiveTags,
        )
        assertEquals(listOf("La calabaza está en temporada en otoño."), plan.seasonalityNotes)
        assertEquals("salmon", plan.groceryList[1].item)

        val encoded = json.encodeToString(WeeklyNutritionPlan.serializer(), plan)
        assertEquals(plan, json.decodeFromString(WeeklyNutritionPlan.serializer(), encoded))
        assertTrue("\"batch_cooking_flag\":true" in encoded)
        assertTrue("\"grocery_list\"" in encoded && "\"seasonality_notes\"" in encoded && "\"digestive_tags\"" in encoded)
    }

    @Test
    fun slotIsOptionalAndRoundTripsOnTheWire() {
        val plan = json.decodeFromString(WeeklyNutritionPlan.serializer(), AgentSamples.PLAN)
        assertEquals(MealSlot.LUNCH, plan.days.first().meals[0].slot)
        assertNull(plan.days.first().meals[1].slot)

        val encoded = json.encodeToString(WeeklyNutritionPlan.serializer(), plan)
        assertTrue("\"slot\":\"LUNCH\"" in encoded)
        assertEquals(1, Regex("\"slot\"").findAll(encoded).count(), "a meal without a slot omits the field")
        assertEquals(plan, json.decodeFromString(WeeklyNutritionPlan.serializer(), encoded))

        for (slot in MealSlot.entries) {
            val meal = taggedMeal().copy(slot = slot)
            val back = json.decodeFromString(Meal.serializer(), json.encodeToString(Meal.serializer(), meal))
            assertEquals(slot, back.slot)
        }
        assertEquals(setOf("BREAKFAST", "LUNCH", "DINNER"), MealSlot.entries.map { it.name }.toSet())
    }

    @Test
    fun anUnknownSlotIsRejected() {
        val bad = AgentSamples.PLAN.replace("\"slot\":\"LUNCH\"", "\"slot\":\"SNACK\"")
        assertFailsWith<Exception> { json.decodeFromString(WeeklyNutritionPlan.serializer(), bad) }
    }

    @Test
    fun aMealOutsideAPlanKeepsItsPreviousWireShape() {
        val day = MenuDay(1, true, listOf(Meal("Batido", listOf(Ingredient("Leche", 0.25, MeasureUnit.L, GroceryCategory.DAIRY_ALT)))))
        assertEquals(
            """{"day_index":1,"enabled":true,"meals":[{"name":"Batido","ingredients":""" +
                """[{"name":"Leche","quantity":0.25,"unit":"l","category":"DAIRY_ALT"}]}]}""",
            json.encodeToString(MenuDay.serializer(), day),
        )
    }

    @Test
    fun atMostSevenDays() {
        plan(days = (1..7).map { tagged(it) })
        val message = rejected { plan(days = (1..7).map { tagged(it) } + tagged(7)) }
        assertTrue("at most 7" in message, message)
    }

    @Test
    fun dayIndexMustBeOneToSeven() {
        assertTrue("day_index" in rejected { plan(days = listOf(tagged(0))) })
        assertTrue("day_index" in rejected { plan(days = listOf(tagged(8))) })
    }

    @Test
    fun everyMealNeedsDigestiveAndMicrobiotaTags() {
        val untagged = Meal("Arroz", listOf(ingredient("Arroz", 80.0, MeasureUnit.G, GroceryCategory.GRAINS)))
        val noDigestive = untagged.copy(microbiotaTags = emptyList())
        val noMicrobiota = untagged.copy(digestiveTags = LOW_TAGS)

        assertTrue("digestive_tags" in rejected { plan(days = listOf(MenuDay(1, true, listOf(noDigestive)))) })
        assertTrue("microbiota_tags" in rejected { plan(days = listOf(MenuDay(1, true, listOf(noMicrobiota)))) })
    }

    @Test
    fun mealNamesAndMicrobiotaTagsMustNotBeBlank() {
        val blankName = taggedMeal().copy(name = " \u00A0")
        val blankTag = taggedMeal().copy(microbiotaTags = listOf("fibra", "\uFEFF"))

        assertTrue("name" in rejected { plan(days = listOf(MenuDay(1, true, listOf(blankName)))) })
        assertTrue("microbiota_tags" in rejected { plan(days = listOf(MenuDay(1, true, listOf(blankTag)))) })
    }

    @Test
    fun groceryLinesFollowTheGroceryItemContract() {
        val line = GroceryItem("arroz", "Arroz", 0.0, MeasureUnit.G, GroceryCategory.GRAINS, false, listOf("Arroz"))
        plan(grocery = listOf(line))

        assertTrue("item" in rejected { plan(grocery = listOf(line.copy(item = " "))) })
        assertTrue("display_name" in rejected { plan(grocery = listOf(line.copy(displayName = ""))) })
        assertTrue("quantity" in rejected { plan(grocery = listOf(line.copy(quantity = -0.5))) })
        assertTrue("sources" in rejected { plan(grocery = listOf(line.copy(sources = listOf("\t")))) })
        assertTrue("base unit" in rejected { plan(grocery = listOf(line.copy(unit = MeasureUnit.KG))) })
    }

    @Test
    fun sizeBoundsMatchTheEdgePlanContract() {
        val rice = ingredient("Arroz", 80.0, MeasureUnit.G, GroceryCategory.GRAINS)
        val line = GroceryItem("arroz", "Arroz", 80.0, MeasureUnit.G, GroceryCategory.GRAINS, false, listOf("Arroz"))
        fun oneMeal(meal: Meal) = plan(days = listOf(MenuDay(1, true, listOf(meal))))

        plan(days = listOf(tagged(1, *Array(6) { taggedMeal() })))
        assertTrue("meals" in rejected { plan(days = listOf(tagged(1, *Array(7) { taggedMeal() }))) })

        oneMeal(taggedMeal().copy(ingredients = List(25) { rice }))
        assertTrue("ingredients" in rejected { oneMeal(taggedMeal().copy(ingredients = List(26) { rice })) })

        oneMeal(taggedMeal().copy(microbiotaTags = List(10) { "fibra" }))
        assertTrue("microbiota_tags" in rejected { oneMeal(taggedMeal().copy(microbiotaTags = List(11) { "fibra" })) })

        plan(notes = List(10) { "Otoño" })
        assertTrue("seasonality_notes" in rejected { plan(notes = List(11) { "Otoño" }) })

        oneMeal(taggedMeal("a".repeat(120)))
        assertTrue("name" in rejected { oneMeal(taggedMeal("a".repeat(121))) })
        oneMeal(taggedMeal().copy(ingredients = listOf(rice.copy(name = "a".repeat(120)))))
        assertTrue("ingredients[0].name" in rejected { oneMeal(taggedMeal().copy(ingredients = listOf(rice.copy(name = "a".repeat(121))))) })

        oneMeal(taggedMeal().copy(microbiotaTags = listOf("a".repeat(300))))
        assertTrue("microbiota_tags[0]" in rejected { oneMeal(taggedMeal().copy(microbiotaTags = listOf("a".repeat(301)))) })
        plan(notes = listOf("a".repeat(300)))
        assertTrue("seasonality_notes[0]" in rejected { plan(notes = listOf("a".repeat(301))) })

        assertEquals(7 * 6 * 25, WeeklyNutritionPlan.MAX_GROCERY_LINES)
        plan(grocery = List(WeeklyNutritionPlan.MAX_GROCERY_LINES) { line })
        assertTrue("grocery_list" in rejected { plan(grocery = List(WeeklyNutritionPlan.MAX_GROCERY_LINES + 1) { line }) })
    }

    @Test
    fun decodingRejectsAPlanThatBreaksTheContract() {
        val eightDays = AgentSamples.PLAN.replace("\"day_index\":2", "\"day_index\":8")
        assertFailsWith<IllegalArgumentException> { json.decodeFromString(WeeklyNutritionPlan.serializer(), eightDays) }
    }

    @Test
    fun mealAtFindsTheMealByDayIndexAndPosition() {
        val plan = json.decodeFromString(WeeklyNutritionPlan.serializer(), AgentSamples.PLAN)
        assertEquals("Salmón al horno", plan.mealAt(dayIndex = 1, mealIndex = 1)?.name)
        assertNull(plan.mealAt(dayIndex = 1, mealIndex = 2))
        assertNull(plan.mealAt(dayIndex = 2, mealIndex = 0))
        assertNull(plan.mealAt(dayIndex = 3, mealIndex = 0))
    }

    companion object {
        val LOW_TAGS = DigestiveTags(false, false, DigestiveLevel.LOW, false, DigestiveLevel.LOW)

        fun taggedMeal(name: String = "Arroz con verduras"): Meal =
            Meal(name, listOf(ingredient("Arroz", 80.0, MeasureUnit.G, GroceryCategory.GRAINS)), emptyList(), LOW_TAGS)

        fun tagged(dayIndex: Int, vararg meals: Meal = arrayOf(taggedMeal())): MenuDay = MenuDay(dayIndex, true, meals.toList())

        fun plan(
            days: List<MenuDay> = listOf(tagged(1)),
            grocery: List<GroceryItem> = emptyList(),
            notes: List<String> = emptyList(),
        ): WeeklyNutritionPlan = WeeklyNutritionPlan(days, grocery, notes)
    }
}
