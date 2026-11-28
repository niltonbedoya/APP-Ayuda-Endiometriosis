package com.ayudaendo.app.domain.port

import com.ayudaendo.shared.model.AgentRequest
import com.ayudaendo.shared.model.AgentResponse
import com.ayudaendo.shared.model.WeeklyNutritionPlan
import kotlinx.coroutines.flow.Flow

/** Why the edge gateway gave no usable envelope: the shared enum, so both apps map the same failures. */
typealias GatewayFailure = com.ayudaendo.shared.gateway.GatewayFailure

sealed interface GatewayResult {
    /** A response envelope that passed the shared contract checks. */
    data class Success(val response: AgentResponse) : GatewayResult

    data class Failure(val reason: GatewayFailure) : GatewayResult
}

/**
 * The edge gateway (`POST /v1/agent`, PRIV-2). It receives only the de-identified [AgentRequest]; keys
 * live on the edge. Implementations never throw for transport problems: every failure is a [GatewayResult.Failure].
 */
interface AgentGateway {
    suspend fun send(request: AgentRequest): GatewayResult
}

/**
 * The active weekly menu, stored encrypted on the device (PRIV-1). There is at most one. Proposals are never
 * stored: only a plan the user accepted becomes the active plan (HITL).
 */
interface NutritionPlanRepository {
    fun observeActive(): Flow<WeeklyNutritionPlan?>

    suspend fun getActive(): WeeklyNutritionPlan?

    suspend fun saveActive(plan: WeeklyNutritionPlan)
}
