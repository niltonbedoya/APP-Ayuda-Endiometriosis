package com.ayudaendo.shared.model

import com.ayudaendo.shared.checkIn
import com.ayudaendo.shared.ingredient
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** rules-v1 §1 ranges and snake_case wire names. */
class ModelContractTest {
    private val json = Json

    @Test
    fun painScoreRange() {
        checkIn(pain = 0)
        checkIn(pain = 10)
        assertFailsWith<IllegalArgumentException> { checkIn(pain = -1) }
        assertFailsWith<IllegalArgumentException> { checkIn(pain = 11) }
    }

    @Test
    fun energyRange() {
        checkIn(energy = 1)
        checkIn(energy = 5)
        assertFailsWith<IllegalArgumentException> { checkIn(energy = 0) }
        assertFailsWith<IllegalArgumentException> { checkIn(energy = 6) }
    }

    @Test
    fun bloatingRange() {
        checkIn(bloating = 0)
        checkIn(bloating = 3)
        assertFailsWith<IllegalArgumentException> { checkIn(bloating = -1) }
        assertFailsWith<IllegalArgumentException> { checkIn(bloating = 4) }
    }

    @Test
    fun ingredientQuantityMustBePositiveAndFinite() {
        ingredient("Sal", 0.01, MeasureUnit.PINCH)
        assertFailsWith<IllegalArgumentException> { ingredient("Sal", 0.0, MeasureUnit.PINCH) }
        assertFailsWith<IllegalArgumentException> { ingredient("Sal", -1.0, MeasureUnit.PINCH) }
        assertFailsWith<IllegalArgumentException> { ingredient("Sal", Double.NaN, MeasureUnit.PINCH) }
        assertFailsWith<IllegalArgumentException> { ingredient("Sal", Double.POSITIVE_INFINITY, MeasureUnit.PINCH) }
    }

    @Test
    fun decodingRejectsOutOfRangeValues() {
        val outOfRange =
            """{"pain_score":11,"pain_onset":null,"energy":3,"bloating":0,"bleeding_level":"NONE","symptoms":[]}"""
        assertFailsWith<IllegalArgumentException> { json.decodeFromString<CheckIn>(outOfRange) }
    }

    @Test
    fun checkInUsesSnakeCaseWireNames() {
        val wire =
            """{"pain_score":10,"pain_onset":"SUDDEN","energy":2,"bloating":1,"bleeding_level":"VERY_HEAVY","symptoms":["FEVER"]}"""
        val decoded = json.decodeFromString<CheckIn>(wire)
        assertEquals(
            checkIn(10, PainOnset.SUDDEN, 2, 1, BleedingLevel.VERY_HEAVY, setOf(Symptom.FEVER)),
            decoded,
        )
        assertEquals(wire, json.encodeToString(CheckIn.serializer(), decoded))
    }

    @Test
    fun riskProfileFieldsDefaultToFalse() {
        assertEquals(RiskProfile(anticoagulants = true), json.decodeFromString<RiskProfile>("""{"anticoagulants":true}"""))
    }

    @Test
    fun safetyEvaluationUsesSnakeCaseWireNames() {
        val evaluation = SafetyEvaluation(
            status = SafetyStatus.EMERGENCY_REDIRECT,
            alertLevel = AlertLevel.CRITICAL,
            emergencyReasons = listOf(EmergencyReason.FEVER),
            warningReasons = emptyList(),
            requiredDisclaimers = listOf(Disclaimer.GENERAL_NOT_MEDICAL_ADVICE),
        )
        assertEquals(
            """{"status":"EMERGENCY_REDIRECT","alert_level":"CRITICAL","emergency_reasons":["FEVER"],""" +
                """"warning_reasons":[],"required_disclaimers":["GENERAL_NOT_MEDICAL_ADVICE"]}""",
            json.encodeToString(SafetyEvaluation.serializer(), evaluation),
        )
    }

    @Test
    fun measureUnitsUseLowercaseWireNames() {
        assertEquals(
            listOf("g", "kg", "ml", "l", "unit", "tbsp", "tsp", "clove", "bunch", "pinch"),
            MeasureUnit.entries.map { it.wire },
        )
        MeasureUnit.entries.forEach { unit ->
            assertEquals("\"${unit.wire}\"", json.encodeToString(MeasureUnit.serializer(), unit))
            assertEquals(unit, json.decodeFromString<MeasureUnit>("\"${unit.wire}\""))
        }
    }

    @Test
    fun groceryItemUsesSnakeCaseWireNames() {
        val item = GroceryItem("salmon", "Salmón", 300.0, MeasureUnit.G, GroceryCategory.FISH, true, listOf("Cena"))
        val wire =
            """{"item":"salmon","display_name":"Salmón","quantity":300.0,"unit":"g","category":"FISH",""" +
                """"checked":true,"sources":["Cena"]}"""
        assertEquals(wire, json.encodeToString(GroceryItem.serializer(), item))
        assertEquals(item, json.decodeFromString<GroceryItem>(wire))
    }

    @Test
    fun menuDayUsesSnakeCaseWireNames() {
        val wire =
            """{"day_index":1,"enabled":false,"meals":[{"name":"Batido","ingredients":""" +
                """[{"name":"Leche","quantity":0.25,"unit":"l","category":"DAIRY_ALT"}]}]}"""
        val day = json.decodeFromString<MenuDay>(wire)
        assertEquals(
            MenuDay(1, false, listOf(Meal("Batido", listOf(Ingredient("Leche", 0.25, MeasureUnit.L, GroceryCategory.DAIRY_ALT))))),
            day,
        )
    }

    @Test
    fun workoutPrescriptionUsesSnakeCaseWireNames() {
        val wire = """{"modality":"STRENGTH","exercises":[{"exercise_id":"burpees","name":"Burpees","load_tags":["IMPACT","HIGH_INTENSITY"]}]}"""
        val prescription = json.decodeFromString<WorkoutPrescription>(wire)
        assertEquals(
            WorkoutPrescription(Modality.STRENGTH, listOf(Exercise("burpees", "Burpees", listOf(LoadTag.IMPACT, LoadTag.HIGH_INTENSITY)))),
            prescription,
        )
        assertEquals(wire, json.encodeToString(WorkoutPrescription.serializer(), prescription))
    }

    /** Same rule as the edge Zod schema `z.string().regex(/^[a-z][a-z0-9_]{1,63}$/)`, applied on construction and decode. */
    @Test
    fun exerciseIdFollowsTheEdgePattern() {
        assertEquals("^[a-z][a-z0-9_]{1,63}$", ExerciseId.PATTERN)
        for (id in listOf("ab", "a1", "glute_bridge", "a" + "b".repeat(63))) {
            assertEquals(id, Exercise(id, "x", emptyList()).exerciseId)
        }
        for (id in listOf("", "a", "1ab", "_ab", "Ab", "a-b", "a b", "aé", "a" + "b".repeat(64), "ab\n", "\nab")) {
            assertFailsWith<IllegalArgumentException>("accepted \"$id\"") { Exercise(id, "x", emptyList()) }
        }
        val bad = """{"modality":"STRENGTH","exercises":[{"exercise_id":"Burpees","name":"Burpees","load_tags":[]}]}"""
        assertFailsWith<IllegalArgumentException> { json.decodeFromString<WorkoutPrescription>(bad) }
        val missing = """{"modality":"STRENGTH","exercises":[{"name":"Burpees","load_tags":[]}]}"""
        assertFailsWith<SerializationException> { json.decodeFromString<WorkoutPrescription>(missing) }
    }
}
