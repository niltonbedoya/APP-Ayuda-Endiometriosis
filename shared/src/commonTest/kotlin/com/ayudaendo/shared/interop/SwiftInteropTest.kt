package com.ayudaendo.shared.interop

import com.ayudaendo.shared.checkIn
import com.ayudaendo.shared.consent.AppGate
import com.ayudaendo.shared.gateway.GatewayFailure
import com.ayudaendo.shared.model.AgentJson
import com.ayudaendo.shared.model.AgentRequest
import com.ayudaendo.shared.model.AgentRequestType
import com.ayudaendo.shared.model.AgentSamples
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CyclePhase
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.PainOnset
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.Symptom
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.model.WeeklyNutritionPlan
import com.ayudaendo.shared.model.nutritionPlanRequest
import com.ayudaendo.shared.profile.ProfileError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SwiftInteropTest {
    @Test
    fun aRequestEncodesToTheSameJsonTheAndroidGatewaySends() {
        val request = nutritionPlanRequest(checkIn(pain = 3), listOf(CyclePhase.LUTEAL), batchCooking = true, profile = RiskProfile(pregnant = true))

        val text = SwiftInterop.encodeAgentRequest(request)

        assertEquals(AgentJson.json.encodeToString(AgentRequest.serializer(), request), text)
        assertEquals(request, AgentJson.json.decodeFromString(AgentRequest.serializer(), text))
    }

    @Test
    fun everyEdgeSampleDecodes() {
        AgentSamples.RESPONSES.forEach { (name, text) -> assertNotNull(SwiftInterop.decodeAgentResponse(text), name) }
    }

    @Test
    fun malformedJsonIsNullNeverAnException() {
        listOf("", "{", "null", "[]", "not json", """{"outcome":"COMPLETED"}""").forEach {
            assertNull(SwiftInterop.decodeAgentResponse(it), it)
        }
    }

    @Test
    fun anEnvelopeThatBreaksTheContractIsNull() {
        // COMPLETED must carry a SAFE evaluation; this one carries the emergency evaluation.
        val broken = AgentSamples.COMPLETED_NUTRITION_PLAN.replace(AgentSamples.SAFE, AgentSamples.EMERGENCY_SAFETY)
        assertNull(SwiftInterop.decodeAgentResponse(broken))
        // A WORKOUT_PLAN envelope whose result is a nutrition plan.
        assertNull(SwiftInterop.decodeAgentResponse(AgentSamples.COMPLETED_NUTRITION_PLAN.replace("\"NUTRITION_PLAN\"", "\"WORKOUT_PLAN\"")))
    }

    @Test
    fun anEnvelopeForAnotherRequestTypeIsNullWhenATypeIsExpected() {
        val text = AgentSamples.COMPLETED_NUTRITION_PLAN
        assertEquals(AgentRequestType.NUTRITION_PLAN, SwiftInterop.decodeAgentResponseFor(text, AgentRequestType.NUTRITION_PLAN)?.requestType)
        assertNull(SwiftInterop.decodeAgentResponseFor(text, AgentRequestType.WORKOUT_PLAN))
        assertNull(SwiftInterop.decodeAgentResponseFor("{", AgentRequestType.NUTRITION_PLAN))
    }

    @Test
    fun brokenKnowledgeContentIsNull() {
        assertNull(SwiftInterop.decodeKnowledge(""))
        assertNull(SwiftInterop.decodeKnowledge("{"))
        assertNull(SwiftInterop.decodeKnowledge("""{"locale":null}"""))
        assertNull(SwiftInterop.decodeKnowledge("""{"unexpected":1}"""))
    }

    @Test
    fun enumEntriesAreListedInDeclarationOrder() {
        assertEquals(Symptom.entries, SwiftInterop.symptoms)
        assertEquals(BleedingLevel.entries, SwiftInterop.bleedingLevels)
        assertEquals(PainOnset.entries, SwiftInterop.painOnsets)
        assertEquals(TrafficLight.entries, SwiftInterop.trafficLights)
        assertEquals(CyclePhase.entries, SwiftInterop.cyclePhases)
        assertEquals(EmergencyReason.entries, SwiftInterop.emergencyReasons)
        assertEquals(Disclaimer.entries, SwiftInterop.disclaimers)
        assertEquals(ProfileError.entries, SwiftInterop.profileErrors)
        assertEquals(AppGate.entries, SwiftInterop.appGates)
        assertEquals(GatewayFailure.entries, SwiftInterop.gatewayFailures)
    }

    @Test
    fun theStoredWeeklyPlanRoundTripsAndBrokenOrInvalidJsonIsNull() {
        val plan = AgentJson.json.decodeFromString(WeeklyNutritionPlan.serializer(), AgentSamples.PLAN)
        val text = SwiftInterop.encodeWeeklyNutritionPlan(plan)
        assertEquals(AgentJson.json.encodeToString(WeeklyNutritionPlan.serializer(), plan), text)
        assertEquals(plan, SwiftInterop.decodeWeeklyNutritionPlan(text))
        assertNull(SwiftInterop.decodeWeeklyNutritionPlan("{not json"))
        assertNull(SwiftInterop.decodeWeeklyNutritionPlan(AgentSamples.PLAN.replaceFirst("\"day_index\":1", "\"day_index\":9")))
    }
}
