package com.ayudaendo.shared.interop

import com.ayudaendo.shared.consent.AppGate
import com.ayudaendo.shared.gateway.GatewayFailure
import com.ayudaendo.shared.model.AgentJson
import com.ayudaendo.shared.model.AgentRequest
import com.ayudaendo.shared.model.AgentRequestType
import com.ayudaendo.shared.model.AgentResponse
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.FlowLevel
import com.ayudaendo.shared.model.CyclePhase
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.model.WeeklyNutritionPlan
import com.ayudaendo.shared.model.WellnessState
import com.ayudaendo.shared.model.WorkoutPlanWire
import com.ayudaendo.shared.profile.ProfileError
import kotlinx.serialization.json.Json

/**
 * The small Swift-facing surface of the shared module. An uncaught Kotlin exception crashes an iOS app, and
 * kotlinx.serialization is not callable from Swift, so this facade turns JSON in and out into plain values: every
 * decoder returns `null` for malformed or contract-violating input and never throws. Android keeps calling
 * [AgentJson] directly; both paths use the same settings.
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

    /**
     * Strict wire check of one contract, the one the golden vectors in `wellness_contracts.json` pin on every side:
     * [contract] is `CheckIn`, `WellnessState` or `WorkoutPlan`. Unknown keys are rejected, like the Zod strict
     * objects, and every field the edge schema requires must be present. Returns the document re-encoded, or `null`
     * when it is malformed, breaks the contract or names another contract.
     */
    fun canonicalContractJson(contract: String, json: String): String? = try {
        when (contract) {
            "CheckIn" -> strictJson.encodeToString(CheckIn.serializer(), strictJson.decodeFromString(CheckIn.serializer(), json))
            "WellnessState" ->
                strictJson.encodeToString(WellnessState.serializer(), strictJson.decodeFromString(WellnessState.serializer(), json))
            "WorkoutPlan" ->
                strictJson.encodeToString(WorkoutPlanWire.serializer(), strictJson.decodeFromString(WorkoutPlanWire.serializer(), json))
            else -> null
        }
    } catch (_: Exception) {
        null
    }

    private val strictJson: Json = Json {
        ignoreUnknownKeys = false
        encodeDefaults = false
        explicitNulls = true
    }

    // Enum entries in declaration order, for Swift forms and lists that iterate them.
    val flowLevels: List<FlowLevel> = FlowLevel.entries
    val trafficLights: List<TrafficLight> = TrafficLight.entries
    val cyclePhases: List<CyclePhase> = CyclePhase.entries
    val profileErrors: List<ProfileError> = ProfileError.entries
    val appGates: List<AppGate> = AppGate.entries
    val gatewayFailures: List<GatewayFailure> = GatewayFailure.entries
}
