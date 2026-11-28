package com.ayudaendo.shared.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Checks the Kotlin mirror against the JSON Schema exported from the Zod source of truth
 * (`shared/contracts/schemas/BiologicalState.schema.json`, path from the `schemasDir` system property).
 */
class BiologicalStateSchemaTest {
    private val schema: JsonObject by lazy {
        val dir = System.getProperty("schemasDir") ?: fail("System property 'schemasDir' is not set")
        val file = File(dir, "BiologicalState.schema.json")
        assertTrue(file.isFile, "Missing schema ${file.absolutePath}")
        Json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
    }

    private val properties get() = schema.getValue("properties").jsonObject
    private val windowSchema get() = properties.getValue("projected_risk_window").jsonObject

    private fun JsonObject.keySetOf(name: String): Set<String> = getValue(name).jsonObject.keys
    private fun JsonObject.required(): Set<String> = getValue("required").jsonArray.map { it.jsonPrimitive.content }.toSet()
    private fun JsonObject.enumOf(field: String): List<String> =
        keyOf(field).getValue("enum").jsonArray.map { it.jsonPrimitive.content }
    private fun JsonObject.keyOf(field: String): JsonObject = getValue("properties").jsonObject.getValue(field).jsonObject
    private fun KSerializer<*>.serialNames(): List<String> = List(descriptor.elementsCount) { descriptor.getElementName(it) }

    private val sample = BiologicalState(
        CyclePhase.LUTEAL, TrafficLight.YELLOW, 20, 0.5, RiskWindow(3, 5, RiskIntensity.MEDIUM),
    )

    @Test
    fun serializedFieldsAreExactlyTheSchemaFields() {
        val encoded = Json.encodeToJsonElement(BiologicalState.serializer(), sample).jsonObject
        assertEquals(schema.keySetOf("properties"), encoded.keys)
        assertEquals(schema.required(), encoded.keys)
        assertFalse(schema.getValue("additionalProperties").jsonPrimitive.boolean)

        val window = encoded.getValue("projected_risk_window").jsonObject
        assertEquals(windowSchema.keySetOf("properties"), window.keys)
        assertEquals(windowSchema.required(), window.keys)
        assertFalse(windowSchema.getValue("additionalProperties").jsonPrimitive.boolean)
    }

    @Test
    fun enumsAreExactlyTheSchemaEnums() {
        assertEquals(schema.enumOf("current_phase"), CyclePhase.serializer().serialNames())
        assertEquals(schema.enumOf("traffic_light_status"), TrafficLight.serializer().serialNames())
        assertEquals(windowSchema.enumOf("risk_intensity"), RiskIntensity.serializer().serialNames())
    }

    @Test
    fun numericBoundsMatchTheSchema() {
        val minCycleDay = schema.keyOf("cycle_day").getValue("minimum").jsonPrimitive.int
        sample.copy(cycleDay = minCycleDay)
        assertFailsWith<IllegalArgumentException> { sample.copy(cycleDay = minCycleDay - 1) }

        val confidence = schema.keyOf("confidence_score")
        val min = confidence.getValue("minimum").jsonPrimitive.double
        val max = confidence.getValue("maximum").jsonPrimitive.double
        sample.copy(confidenceScore = min)
        sample.copy(confidenceScore = max)
        assertFailsWith<IllegalArgumentException> { sample.copy(confidenceScore = min - 0.001) }
        assertFailsWith<IllegalArgumentException> { sample.copy(confidenceScore = max + 0.001) }

        val minDay = windowSchema.keyOf("start_day").getValue("minimum").jsonPrimitive.int
        assertEquals(minDay, windowSchema.keyOf("end_day").getValue("minimum").jsonPrimitive.int)
        RiskWindow(minDay, minDay, RiskIntensity.LOW)
        assertFailsWith<IllegalArgumentException> { RiskWindow(minDay - 1, minDay, RiskIntensity.LOW) }
    }
}
