package com.ayudaendo.shared

import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.GroceryCategory
import com.ayudaendo.shared.model.Ingredient
import com.ayudaendo.shared.model.Meal
import com.ayudaendo.shared.model.MeasureUnit
import com.ayudaendo.shared.model.MenuDay
import com.ayudaendo.shared.model.PainOnset
import com.ayudaendo.shared.model.Symptom

/** A check-in that is GREEN and SAFE unless a test overrides a field. */
fun checkIn(
    pain: Int = 0,
    onset: PainOnset? = null,
    energy: Int = 5,
    bloating: Int = 0,
    bleeding: BleedingLevel = BleedingLevel.NONE,
    symptoms: Set<Symptom> = emptySet(),
): CheckIn = CheckIn(pain, onset, energy, bloating, bleeding, symptoms)

fun ingredient(
    name: String,
    quantity: Double,
    unit: MeasureUnit,
    category: GroceryCategory = GroceryCategory.PRODUCE,
): Ingredient = Ingredient(name, quantity, unit, category)

fun day(index: Int, vararg meals: Meal, enabled: Boolean = true): MenuDay =
    MenuDay(dayIndex = index, enabled = enabled, meals = meals.toList())

fun meal(name: String, vararg ingredients: Ingredient): Meal = Meal(name, ingredients.toList())
