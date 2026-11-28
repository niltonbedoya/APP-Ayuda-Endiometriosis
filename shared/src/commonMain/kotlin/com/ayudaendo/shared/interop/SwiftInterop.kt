package com.ayudaendo.shared.interop

import com.ayudaendo.shared.consent.AppGate
import com.ayudaendo.shared.gateway.GatewayFailure
import com.ayudaendo.shared.knowledge.KnowledgeContent
import com.ayudaendo.shared.knowledge.KnowledgeJson
import com.ayudaendo.shared.model.AgentJson
import com.ayudaendo.shared.model.AgentRequest
import com.ayudaendo.shared.model.AgentRequestType
import com.ayudaendo.shared.model.AgentResponse
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CyclePhase
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.PainOnset
import com.ayudaendo.shared.model.Symptom
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.model.WeeklyNutritionPlan
import com.ayudaendo.shared.profile.ProfileError

/**
 * The small Swift-facing surface of the shared module. An uncaught Kotlin exception crashes an iOS app, and
 * kotlinx.serialization is not callable from Swift, so this facade turns JSON in and out into plain values: every
 * decoder returns `null` for malformed or contract-violating input and never throws. Android keeps calling
 * [AgentJson] and [KnowledgeJson] directly; both paths use the same settings.
 */
object SwiftInterop {
    /** The `/v1/agent` request body, encoded exactly as the Android gateway sends it. */
    fun encodeAgentRequest(request: AgentRequest): String = AgentJson.json.encodeToString(AgentRequest.serializer(), request)

    /** The response envelope, or `null` when the body is not JSON, not an envelope, or breaks the contract rules. */
    fun decodeAgentResponse(text: String): AgentResponse? = try {
        AgentJson.json.decodeFromString(AgentResponse.serializer(), text)
    } catch (_: Exception) {
        null
    }

    /** [decodeAgentResponse], also `null` when the envelope answers another request type than [expected]. */
    fun decodeAgentResponseFor(text: String, expected: AgentRequestType): AgentResponse? =
        decodeAgentResponse(text)?.takeIf { it.requestType == expected }

    /** The accepted weekly menu as stored on the device (`nutrition_plan.plan_json`), encoded like Android. */
    fun encodeWeeklyNutritionPlan(plan: WeeklyNutritionPlan): String =
        AgentJson.json.encodeToString(WeeklyNutritionPlan.serializer(), plan)

    /** The stored menu, or `null` when the JSON is broken or breaks the plan contract rules. */
    fun decodeWeeklyNutritionPlan(text: String): WeeklyNutritionPlan? = try {
        AgentJson.json.decodeFromString(WeeklyNutritionPlan.serializer(), text)
    } catch (_: Exception) {
        null
    }

    /** The curated knowledge content (strict, as [KnowledgeJson.decode]), or `null` when the file is broken. */
    fun decodeKnowledge(text: String): KnowledgeContent? = try {
        KnowledgeJson.decode(text)
    } catch (_: Exception) {
        null
    }

    // Enum entries in declaration order, for Swift forms and lists that iterate them.
    val symptoms: List<Symptom> = Symptom.entries
    val bleedingLevels: List<BleedingLevel> = BleedingLevel.entries
    val painOnsets: List<PainOnset> = PainOnset.entries
    val trafficLights: List<TrafficLight> = TrafficLight.entries
    val cyclePhases: List<CyclePhase> = CyclePhase.entries
    val emergencyReasons: List<EmergencyReason> = EmergencyReason.entries
    val disclaimers: List<Disclaimer> = Disclaimer.entries
    val profileErrors: List<ProfileError> = ProfileError.entries
    val appGates: List<AppGate> = AppGate.entries
    val gatewayFailures: List<GatewayFailure> = GatewayFailure.entries
}
