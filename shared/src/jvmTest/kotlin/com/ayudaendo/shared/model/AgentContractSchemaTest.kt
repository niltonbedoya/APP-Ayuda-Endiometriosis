package com.ayudaendo.shared.model

import com.ayudaendo.shared.checkIn
import com.ayudaendo.shared.model.WeeklyNutritionPlanTest.Companion.plan
import com.ayudaendo.shared.model.WeeklyNutritionPlanTest.Companion.tagged
import com.ayudaendo.shared.model.WeeklyNutritionPlanTest.Companion.taggedMeal
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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

        // Patterns follow ECMAScript: a value made only of Unicode spaces does not match `\S`.
        val nonBlank = JsonSchemaSubset(json.parseToJsonElement("""{"type":"string","pattern":"\\S"}""").jsonObject)
        assertTrue(nonBlank.validate(JsonPrimitive("\u0020\u00A0\u2007\u3000\uFEFF")).any { "does not match" in it })
        assertTrue(nonBlank.validate(JsonPrimitive("\u0085")).isEmpty(), "U+0085 is not ECMAScript whitespace")
        assertTrue(nonBlank.validate(JsonPrimitive("a")).isEmpty())
        val inClass = JsonSchemaSubset(json.parseToJsonElement("""{"type":"string","pattern":"[\\S]"}""").jsonObject)
        assertTrue(inClass.validate(JsonPrimitive("a")).any { "unsupported pattern" in it })
    }

    /** The plan as the edge sends it and as Kotlin re-encodes it. */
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

    @Test
    fun mealSlotsMatchTheSchemaAndStayOptional() {
        val meal = planSchema.property("days").getValue("items").jsonObject.property("meals").getValue("items").jsonObject
        assertEquals(meal.property("slot").enumValues(), MealSlot.serializer().descriptor.let { d -> List(d.elementsCount) { d.getElementName(it) }.toSet() })
        assertTrue("slot" !in meal.getValue("required").jsonArray.map { it.jsonPrimitive.content })
    }

    /** Size bounds of the committed WeeklyNutritionPlan schema equal the Kotlin constants. */
    @Test
    fun planBoundsMatchTheSchema() {
        fun JsonObject.items(): JsonObject = getValue("items").jsonObject
        fun JsonObject.intOf(keyword: String): Int = getValue(keyword).jsonPrimitive.int
        val days = planSchema.property("days")
        val meals = days.items().property("meals")
        val meal = meals.items()
        val ingredients = meal.property("ingredients")
        val microbiota = meal.property("microbiota_tags")
        val notes = planSchema.property("seasonality_notes")

        assertEquals(WeeklyNutritionPlan.MAX_DAYS, days.intOf("maxItems"))
        assertEquals(WeeklyNutritionPlan.MAX_MEALS_PER_DAY, meals.intOf("maxItems"))
        assertEquals(WeeklyNutritionPlan.MAX_INGREDIENTS_PER_MEAL, ingredients.intOf("maxItems"))
        assertEquals(WeeklyNutritionPlan.MAX_MICROBIOTA_TAGS, microbiota.intOf("maxItems"))
        assertEquals(WeeklyNutritionPlan.MAX_SEASONALITY_NOTES, notes.intOf("maxItems"))
        assertEquals(WeeklyNutritionPlan.MAX_GROCERY_LINES, planSchema.property("grocery_list").intOf("maxItems"))
        assertEquals(WeeklyNutritionPlan.MAX_NAME_CHARS, meal.property("name").intOf("maxLength"))
        assertEquals(WeeklyNutritionPlan.MAX_NAME_CHARS, ingredients.items().property("name").intOf("maxLength"))
        assertEquals(WeeklyNutritionPlan.MAX_TEXT_CHARS, microbiota.items().intOf("maxLength"))
        assertEquals(WeeklyNutritionPlan.MAX_TEXT_CHARS, notes.items().intOf("maxLength"))
    }

    /** Request shapes that predate Phase 5 keep matching the committed schema. */
    @Test
    fun existingRequestShapesMatchTheAgentRequestSchema() {
        val requests = listOf(
            nutritionPlanRequest(checkIn()),
            nutritionPlanRequest(checkIn(pain = 6), currentPhase = CyclePhase.MENSTRUAL, message = "Sin gluten"),
            AgentRequest(AgentRequestType.WORKOUT_PLAN, checkIn()),
            AgentRequest(AgentRequestType.WORKOUT_PLAN, checkIn(), message = "a".repeat(1000)),
        )
        requests.forEach { assertValid(requestSchema, json.encodeToJsonElement(AgentRequest.serializer(), it), it.type.name) }
    }

    /** Phase 5 options (projected_phases, batch_cooking, NUTRITION_REPLACE) as exported in the committed AgentRequest schema. */
    @Test
    fun phaseFiveRequestShapesMatchTheAgentRequestSchema() {
        val requests = mapOf(
            "plan with projected phases" to nutritionPlanRequest(checkIn(), projectedPhases = List(7) { CyclePhase.LUTEAL }, batchCooking = true),
            "replace" to nutritionReplaceRequest(currentPlan, 1, 1, "Sin arroz", checkIn(), currentPhase = CyclePhase.LUTEAL),
        )
        requests.forEach { (label, request) -> assertValid(requestSchema, json.encodeToJsonElement(AgentRequest.serializer(), request), label) }
    }

    /** Enums and bounds of the committed AgentRequest schema; regenerate it (`npm run export:schemas` in edge/) after a Zod change. */
    @Test
    fun requestEnumsAndBoundsMatchTheSchema() {
        assertEquals(requestSchema.property("type").enumValues(), AgentRequestType.serializer().serialNames())
        // WEL-4 and SAF-5 removed: no supplement request type and no risk profile in the committed schema.
        assertEquals(setOf("NUTRITION_PLAN", "NUTRITION_REPLACE", "WORKOUT_PLAN"), requestSchema.property("type").enumValues())
        assertTrue("profile" !in requestSchema.getValue("properties").jsonObject, "profile is still in the AgentRequest schema")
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

    /** Every edge sample, NUTRITION_REPLACE included, against the committed AgentResponse schema. */
    @Test
    fun edgeResponseSamplesMatchTheAgentResponseSchema() {
        AgentSamples.RESPONSES.forEach { (name, wire) -> assertValid(responseSchema, json.parseToJsonElement(wire), name) }
    }

    /** What Kotlin re-encodes must stay valid against the committed AgentResponse schema. */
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
        assertValid(schema("WorkoutPlan"), json.parseToJsonElement(AgentSamples.WORKOUT), "workout result")
    }

    /** P6-S2: `exercise_id` is required in the exported schema and uses the same pattern as [ExerciseId]. */
    @Test
    fun exerciseIdIsRequiredWithTheKotlinPattern() {
        val exercise = schema("WorkoutPlan").property("exercises").getValue("items").jsonObject
        assertTrue("exercise_id" in exercise.getValue("required").jsonArray.map { it.jsonPrimitive.content }, "exercise_id not required")
        assertEquals(ExerciseId.PATTERN, exercise.property("exercise_id").getValue("pattern").jsonPrimitive.content)
    }

    @Test
    fun responseEnumsMatchTheSchema() {
        assertEquals(responseSchema.property("outcome").enumValues(), AgentOutcome.serializer().serialNames())
        assertEquals(responseSchema.property("notice", "code").enumValues(), NoticeCode.serializer().serialNames())
        assertEquals(responseSchema.property("audit", "status").enumValues(), AuditStatus.serializer().serialNames())
        assertEquals(
            setOf(responseSchema.property("wellness_notice").getValue("const").jsonPrimitive.content),
            WellnessNotice.serializer().serialNames(),
        )
    }

    /** request_type in the committed AgentResponse schema, NUTRITION_REPLACE included. */
    @Test
    fun responseRequestTypesMatchTheSchema() {
        assertEquals(responseSchema.property("request_type").enumValues(), AgentRequestType.serializer().serialNames())
    }
}
