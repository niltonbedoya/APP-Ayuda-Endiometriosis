package com.ayudaendo.shared.model

import com.ayudaendo.shared.checkIn
import com.ayudaendo.shared.model.WeeklyNutritionPlanTest.Companion.plan
import com.ayudaendo.shared.model.WeeklyNutritionPlanTest.Companion.tagged
import com.ayudaendo.shared.model.WeeklyNutritionPlanTest.Companion.taggedMeal
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Kotlin mirror of `POST /v1/agent` request body (`edge/src/core/contracts/agent-request.ts`). */
class AgentRequestTest {
    private val json = AgentJson.json

    private val currentPlan = plan(days = listOf(tagged(1, taggedMeal("Desayuno"), taggedMeal("Comida")), tagged(2)))

    private fun rejected(block: () -> Unit): String =
        assertFailsWith<IllegalArgumentException> { block() }.message.orEmpty()

    private fun encode(request: AgentRequest): String = json.encodeToString(AgentRequest.serializer(), request)

    private fun decode(wire: String): AgentRequest = json.decodeFromString(AgentRequest.serializer(), wire)

    @Test
    fun minimalNutritionPlanRequestOmitsAbsentOptionals() {
        assertEquals(
            """{"type":"NUTRITION_PLAN","checkin":{"pain_score":0,"energy":5,"bloating":0,""" +
                """"bleeding_level":"NONE"}}""",
            encode(nutritionPlanRequest(checkIn())),
        )
    }

    @Test
    fun fullNutritionPlanRequestUsesSnakeCaseWireNamesAndRoundTrips() {
        val request = nutritionPlanRequest(
            checkIn = checkIn(pain = 4),
            projectedPhases = listOf(CyclePhase.LUTEAL, CyclePhase.MENSTRUAL),
            batchCooking = true,
            currentPhase = CyclePhase.LUTEAL,
            message = "Sin lácteos",
        )
        val wire =
            """{"type":"NUTRITION_PLAN","checkin":{"pain_score":4,"energy":5,"bloating":0,""" +
                """"bleeding_level":"NONE"},"current_phase":"LUTEAL",""" +
                """"message":"Sin lácteos","projected_phases":["LUTEAL","MENSTRUAL"],"batch_cooking":true}"""
        assertEquals(wire, encode(request))
        assertEquals(request, decode(wire))
    }

    @Test
    fun replaceRequestCarriesPlanTargetAndMessageAndRoundTrips() {
        val request = nutritionReplaceRequest(currentPlan, dayIndex = 1, mealIndex = 1, message = "Sin arroz, por favor", checkIn = checkIn())

        assertEquals(AgentRequestType.NUTRITION_REPLACE, request.type)
        assertEquals(ReplaceTarget(dayIndex = 1, mealIndex = 1), request.replaceTarget)
        val encoded = encode(request)
        assertEquals(
            setOf("type", "checkin", "message", "current_plan", "replace_target"),
            json.parseToJsonElement(encoded).jsonObject.keys,
        )
        assertTrue(""""type":"NUTRITION_REPLACE"""" in encoded)
        assertTrue(""""replace_target":{"day_index":1,"meal_index":1}""" in encoded)
        assertEquals(request, decode(encoded))
    }

    @Test
    fun minimalWorkoutPlanRequestCarriesOnlyTheCheckIn() {
        assertEquals(
            """{"type":"WORKOUT_PLAN","checkin":{"pain_score":0,"energy":5,"bloating":0,""" +
                """"bleeding_level":"NONE"}}""",
            encode(workoutPlanRequest(checkIn())),
        )
    }

    @Test
    fun fullWorkoutPlanRequestSendsThePhaseAndMessageAndRoundTrips() {
        val request = workoutPlanRequest(
            checkIn = checkIn(pain = 3),
            currentPhase = CyclePhase.LUTEAL,
            message = "Poco tiempo hoy",
        )
        val wire =
            """{"type":"WORKOUT_PLAN","checkin":{"pain_score":3,"energy":5,"bloating":0,""" +
                """"bleeding_level":"NONE"},"current_phase":"LUTEAL","message":"Poco tiempo hoy"}"""
        assertEquals(wire, encode(request))
        assertEquals(request, decode(wire))
        assertEquals(
            setOf("type", "checkin", "current_phase", "message"),
            json.parseToJsonElement(encode(request)).jsonObject.keys,
        )
        assertTrue("at most 1000" in rejected { workoutPlanRequest(checkIn(), message = "a".repeat(1001)) })
    }

    @Test
    fun workoutRequestKeepsItsPreviousShape() {
        val request = AgentRequest(AgentRequestType.WORKOUT_PLAN, checkIn(), currentPhase = CyclePhase.FOLLICULAR)
        assertEquals(
            """{"type":"WORKOUT_PLAN","checkin":{"pain_score":0,"energy":5,"bloating":0,""" +
                """"bleeding_level":"NONE"},"current_phase":"FOLLICULAR"}""",
            encode(request),
        )
        assertEquals(request, decode(encode(request)))
        assertNull(request.currentPlan)
    }

    /** WEL-4 and SAF-5 removed: there is no supplement request type and no risk profile on the wire. */
    @Test
    fun hasNoSupplementRequestTypeAndNoRiskProfile() {
        assertEquals(
            listOf(AgentRequestType.NUTRITION_PLAN, AgentRequestType.NUTRITION_REPLACE, AgentRequestType.WORKOUT_PLAN),
            AgentRequestType.entries,
        )
        assertFailsWith<SerializationException> {
            decode("""{"type":"SUPPLEMENT_INFO","checkin":{"pain_score":0,"energy":5,"bloating":0,"bleeding_level":"NONE"}}""")
        }
        val requests = listOf(
            nutritionPlanRequest(checkIn(), currentPhase = CyclePhase.LUTEAL, message = "Sin gluten"),
            workoutPlanRequest(checkIn(), currentPhase = CyclePhase.LUTEAL, message = "Poco tiempo"),
            nutritionReplaceRequest(currentPlan, dayIndex = 1, mealIndex = 0, message = "Otra cosa", checkIn = checkIn()),
        )
        for (request in requests) {
            val keys = json.parseToJsonElement(encode(request)).jsonObject.keys
            assertTrue("profile" !in keys && "risk_profile" !in keys, request.type.name)
        }
    }

    @Test
    fun messageIsAtMostOneThousandUtf16CodeUnits() {
        nutritionPlanRequest(checkIn(), message = "a".repeat(1000))
        nutritionPlanRequest(checkIn(), message = "😀".repeat(500))
        assertTrue("at most 1000" in rejected { nutritionPlanRequest(checkIn(), message = "a".repeat(1001)) })
        assertTrue("at most 1000" in rejected { nutritionPlanRequest(checkIn(), message = "😀".repeat(501)) })
    }

    @Test
    fun projectedPhasesAreOnlyForNutritionPlan() {
        val phases = listOf(CyclePhase.LUTEAL)
        assertTrue("projected_phases" in rejected { AgentRequest(AgentRequestType.WORKOUT_PLAN, checkIn(), projectedPhases = phases) })
        assertTrue(
            "projected_phases" in rejected {
                AgentRequest(
                    AgentRequestType.NUTRITION_REPLACE, checkIn(), message = "x", projectedPhases = phases,
                    currentPlan = currentPlan, replaceTarget = ReplaceTarget(1, 0),
                )
            },
        )
    }

    @Test
    fun projectedPhasesHaveOneToSevenEntries() {
        assertEquals(1..WeeklyNutritionPlan.MAX_DAYS, AgentRequest.PROJECTED_PHASES_RANGE)
        nutritionPlanRequest(checkIn(), projectedPhases = List(7) { CyclePhase.FOLLICULAR })
        assertTrue("1..7" in rejected { nutritionPlanRequest(checkIn(), projectedPhases = emptyList()) })
        assertTrue("1..7" in rejected { nutritionPlanRequest(checkIn(), projectedPhases = List(8) { CyclePhase.FOLLICULAR }) })
    }

    @Test
    fun batchCookingIsOnlyForNutritionPlan() {
        nutritionPlanRequest(checkIn(), batchCooking = false)
        assertTrue("batch_cooking" in rejected { AgentRequest(AgentRequestType.WORKOUT_PLAN, checkIn(), batchCooking = true) })
    }

    @Test
    fun replaceWithoutAPlanIsRejected() {
        val message = rejected {
            AgentRequest(AgentRequestType.NUTRITION_REPLACE, checkIn(), message = "x", replaceTarget = ReplaceTarget(1, 0))
        }
        assertTrue("current_plan is required" in message, message)
    }

    @Test
    fun replaceWithoutATargetIsRejected() {
        val message = rejected { AgentRequest(AgentRequestType.NUTRITION_REPLACE, checkIn(), message = "x", currentPlan = currentPlan) }
        assertTrue("replace_target is required" in message, message)
    }

    @Test
    fun replaceNeedsANonBlankMessage() {
        assertTrue("message is required" in rejected { replace(message = null) })
        assertTrue("must not be blank" in rejected { replace(message = "   ") })
        // Blank means empty after the edge's sanitizeUserText: whitespace, controls, format characters
        // (zero-width, BOM, tags), separators and variation selectors are all removed there.
        assertTrue("must not be blank" in rejected { replace(message = "\u00A0\uFEFF\u3000") })
        assertTrue("must not be blank" in rejected { replace(message = "\u200B\u200C\u200D\u2060") })
        assertTrue("must not be blank" in rejected { replace(message = "\u200B\u0007\u2028\uFE0F\uDB40\uDC01") })
        replace(message = "\u200Bsin pescado")
        replace(message = "😀")
    }

    @Test
    fun planAndTargetAreForbiddenOutsideReplace() {
        assertTrue("current_plan is only allowed" in rejected { AgentRequest(AgentRequestType.NUTRITION_PLAN, checkIn(), currentPlan = currentPlan) })
        assertTrue("replace_target is only allowed" in rejected { AgentRequest(AgentRequestType.WORKOUT_PLAN, checkIn(), replaceTarget = ReplaceTarget(1, 0)) })
    }

    @Test
    fun replaceTargetBounds() {
        ReplaceTarget(1, 0)
        ReplaceTarget(7, 12)
        assertTrue("day_index" in rejected { ReplaceTarget(0, 0) })
        assertTrue("day_index" in rejected { ReplaceTarget(8, 0) })
        assertTrue("meal_index" in rejected { ReplaceTarget(1, -1) })
    }

    @Test
    fun replaceTargetMustPointAtAnExistingMeal() {
        nutritionReplaceRequest(currentPlan, 2, 0, "x", checkIn())
        assertTrue("meal_index must point at an existing meal" in rejected { nutritionReplaceRequest(currentPlan, 1, 2, "x", checkIn()) })
        assertTrue("exactly one day" in rejected { nutritionReplaceRequest(currentPlan, 3, 0, "x", checkIn()) })
        val emptyDay = plan(days = listOf(MenuDay(1, true, emptyList())))
        assertTrue("meal_index must point at an existing meal" in rejected { nutritionReplaceRequest(emptyDay, 1, 0, "x", checkIn()) })
    }

    @Test
    fun replaceTargetDayMustBeUnambiguous() {
        // day_index is the day's own index, not its position, so a duplicated day_index cannot be targeted.
        val reordered = plan(days = listOf(tagged(3), tagged(1)))
        assertEquals(ReplaceTarget(1, 0), nutritionReplaceRequest(reordered, 1, 0, "x", checkIn()).replaceTarget)
        val duplicated = plan(days = listOf(tagged(1), tagged(1)))
        assertTrue("exactly one day" in rejected { nutritionReplaceRequest(duplicated, 1, 0, "x", checkIn()) })
    }

    @Test
    fun decodingRejectsAnInvalidReplaceRequest() {
        val wire =
            """{"type":"NUTRITION_REPLACE","checkin":{"pain_score":0,"energy":5,"bloating":0,""" +
                """"bleeding_level":"NONE"},"message":"x","replace_target":{"day_index":1,"meal_index":0}}"""
        assertFailsWith<IllegalArgumentException> { decode(wire) }
    }

    private fun replace(message: String?): AgentRequest = AgentRequest(
        AgentRequestType.NUTRITION_REPLACE, checkIn(), message = message, currentPlan = currentPlan, replaceTarget = ReplaceTarget(1, 0),
    )
}
