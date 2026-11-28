package com.ayudaendo.shared.model

import com.ayudaendo.shared.checkIn
import com.ayudaendo.shared.model.WeeklyNutritionPlanTest.Companion.plan
import com.ayudaendo.shared.model.WeeklyNutritionPlanTest.Companion.tagged
import com.ayudaendo.shared.model.WeeklyNutritionPlanTest.Companion.taggedMeal
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Checks the agent contract mirrors against the JSON Schemas exported from the Zod source of truth
 * (`shared/contracts/schemas/`, path from the `schemasDir` system property): every Kotlin-encoded value and
 * every edge sample must validate, and the Kotlin enums must be exactly the schema enums.
 */
class AgentContractSchemaTest {
    private val json = AgentJson.json

    private fun schema(name: String): JsonObject {
        val dir = System.getProperty("schemasDir") ?: fail("System property 'schemasDir' is not set")
        val file = File(dir, "$name.schema.json")
        assertTrue(file.isFile, "Missing schema ${file.absolutePath}")
        return Json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
    }

    private val requestSchema by lazy { schema("AgentRequest") }
    private val responseSchema by lazy { schema("AgentResponse") }
    private val planSchema by lazy { schema("WeeklyNutritionPlan") }

    private fun assertValid(schema: JsonObject, instance: JsonElement, label: String) {
        val errors = JsonSchemaSubset(schema).validate(instance)
        assertTrue(errors.isEmpty(), "$label does not match ${schema["title"]}: $errors\n$instance")
    }

    private fun JsonObject.property(vararg path: String): JsonObject =
        path.fold(this) { node, key -> node.getValue("properties").jsonObject.getValue(key).jsonObject }

    private fun JsonObject.enumValues(): Set<String> = getValue("enum").jsonArray.map { it.jsonPrimitive.content }.toSet()

    private fun KSerializer<*>.serialNames(): Set<String> = List(descriptor.elementsCount) { descriptor.getElementName(it) }.toSet()

    private val currentPlan = plan(days = listOf(tagged(1, taggedMeal("Desayuno"), taggedMeal("Comida"))))

    @Test
    fun validatorRejectsWhatTheStrictSchemasForbid() {
        val validator = JsonSchemaSubset(planSchema)
        val sample = json.parseToJsonElement(AgentSamples.PLAN).jsonObject
        assertTrue(validator.validate(JsonObject(sample + ("extra" to sample.getValue("days")))).any { "additional property" in it })
        assertTrue(validator.validate(JsonObject(sample - "grocery_list")).any { "missing required" in it })
        val unsupported = JsonSchemaSubset(JsonObject(mapOf("uniqueItems" to json.parseToJsonElement("true"))))
        assertTrue(unsupported.validate(sample).any { "unsupported schema keyword" in it })
    }

    /** Passes against the current schema: the plan contract itself did not change in Phase 5. */
    @Test
    fun planSampleAndKotlinEncodedPlansMatchTheWeeklyNutritionPlanSchema() {
        assertValid(planSchema, json.parseToJsonElement(AgentSamples.PLAN), "sample plan")
        val decoded = json.decodeFromString(WeeklyNutritionPlan.serializer(), AgentSamples.PLAN)
        assertValid(planSchema, json.encodeToJsonElement(WeeklyNutritionPlan.serializer(), decoded), "re-encoded sample plan")
        assertValid(planSchema, json.encodeToJsonElement(WeeklyNutritionPlan.serializer(), currentPlan), "Kotlin-built plan")
    }

    @Test
    fun planEnumsMatchTheSchema() {
        val tags = planSchema.getValue("properties").jsonObject.getValue("days").jsonObject.getValue("items").jsonObject
            .property("meals").getValue("items").jsonObject.property("digestive_tags")
        assertEquals(tags.property("histamine").enumValues(), DigestiveLevel.serializer().serialNames())
        assertEquals(tags.property("fodmap").enumValues(), DigestiveLevel.serializer().serialNames())
    }

    /** Pre-Phase-5 request shapes: valid against both the current and the regenerated schema. */
    @Test
    fun existingRequestShapesMatchTheAgentRequestSchema() {
        val requests = listOf(
            nutritionPlanRequest(checkIn()),
            nutritionPlanRequest(checkIn(pain = 6, onset = PainOnset.SUDDEN), profile = RiskProfile(anticoagulants = true), currentPhase = CyclePhase.MENSTRUAL, message = "Sin gluten"),
            AgentRequest(AgentRequestType.WORKOUT_PLAN, checkIn()),
            AgentRequest(AgentRequestType.SUPPLEMENT_INFO, checkIn(), message = "a".repeat(1000)),
        )
        requests.forEach { assertValid(requestSchema, json.encodeToJsonElement(AgentRequest.serializer(), it), it.type.name) }
    }

    /** DEPENDS ON THE REGENERATED AgentRequest schema (projected_phases, batch_cooking, NUTRITION_REPLACE). */
    @Test
    fun phaseFiveRequestShapesMatchTheAgentRequestSchema() {
        val requests = mapOf(
            "plan with projected phases" to nutritionPlanRequest(checkIn(), projectedPhases = List(7) { CyclePhase.LUTEAL }, batchCooking = true),
            "replace" to nutritionReplaceRequest(currentPlan, 1, 1, "Sin arroz", checkIn(), currentPhase = CyclePhase.LUTEAL),
        )
        requests.forEach { (label, request) -> assertValid(requestSchema, json.encodeToJsonElement(AgentRequest.serializer(), request), label) }
    }

    /** DEPENDS ON THE REGENERATED AgentRequest schema. */
    @Test
    fun requestEnumsAndBoundsMatchTheSchema() {
        assertEquals(requestSchema.property("type").enumValues(), AgentRequestType.serializer().serialNames())
        assertEquals(AgentRequest.MAX_MESSAGE_CHARS, requestSchema.property("message").getValue("maxLength").jsonPrimitive.int)
        val phases = requestSchema.property("projected_phases")
        assertEquals(AgentRequest.PROJECTED_PHASES_RANGE.first, phases.getValue("minItems").jsonPrimitive.int)
        assertEquals(AgentRequest.PROJECTED_PHASES_RANGE.last, phases.getValue("maxItems").jsonPrimitive.int)
        assertEquals(phases.getValue("items").jsonObject.enumValues(), CyclePhase.serializer().serialNames())
        val target = requestSchema.property("replace_target")
        assertEquals(ReplaceTarget.DAY_INDEX_RANGE.first, target.property("day_index").getValue("minimum").jsonPrimitive.int)
        assertEquals(ReplaceTarget.DAY_INDEX_RANGE.last, target.property("day_index").getValue("maximum").jsonPrimitive.int)
        assertEquals(0, target.property("meal_index").getValue("minimum").jsonPrimitive.int)
        assertEquals(planSchema.getValue("properties"), requestSchema.property("current_plan").getValue("properties"))
    }

    /** Samples without NUTRITION_REPLACE pass against the current schema; the replace samples need the regenerated one. */
    @Test
    fun edgeResponseSamplesMatchTheAgentResponseSchema() {
        AgentSamples.RESPONSES.forEach { (name, wire) -> assertValid(responseSchema, json.parseToJsonElement(wire), name) }
    }

/** Samples without NUTRITION_REPLACE pass against the current schema; the replace samples need the regenerated one. */
    @Test
    fun kotlinEncodedResponsesMatchTheAgentResponseSchema() {
        AgentSamples.RESPONSES.forEach { (name, wire) ->
            val encoded = json.encodeToJsonElement(AgentResponse.serializer(), json.decodeFromString(AgentResponse.serializer(), wire))
            assertValid(responseSchema, encoded, "re-encoded $name")
        }
    }

    @Test
    fun completedResultSamplesMatchTheirArtifactSchemas() {
        listOf(AgentSamples.COMPLETED_NUTRITION_PLAN, AgentSamples.COMPLETED_NUTRITION_REPLACE).forEach { wire ->
            val result = json.parseToJsonElement(wire).jsonObject.getValue("result")
            assertValid(planSchema, result, "nutrition result")
        }
        assertValid(schema("WorkoutPrescription"), json.parseToJsonElement(AgentSamples.WORKOUT), "workout result")
        assertValid(schema("SupplementFactSheet"), json.parseToJsonElement(AgentSamples.SUPPLEMENT), "supplement result")
    }

    @Test
    fun responseEnumsMatchTheSchema() {
        assertEquals(responseSchema.property("outcome").enumValues(), AgentOutcome.serializer().serialNames())
        assertEquals(responseSchema.property("notice", "code").enumValues(), NoticeCode.serializer().serialNames())
        assertEquals(responseSchema.property("audit", "status").enumValues(), AuditStatus.serializer().serialNames())
        assertEquals(responseSchema.property("safety", "status").enumValues(), SafetyStatus.serializer().serialNames())
        assertEquals(
            schema("SupplementFactSheet").property("evidence_level").enumValues(),
            EvidenceLevel.serializer().serialNames(),
        )
    }

    /** DEPENDS ON THE REGENERATED AgentResponse schema (request_type gains NUTRITION_REPLACE). */
    @Test
    fun responseRequestTypesMatchTheSchema() {
        assertEquals(responseSchema.property("request_type").enumValues(), AgentRequestType.serializer().serialNames())
    }
}
