package com.ayudaendo.app.domain.port

import com.ayudaendo.shared.model.AgentRequest
import com.ayudaendo.shared.model.AgentResponse
import com.ayudaendo.shared.model.WeeklyNutritionPlan
import kotlinx.coroutines.flow.Flow

/** Why the edge gateway gave no usable envelope. It never carries server or model text. */
enum class GatewayFailure {
    /** No connection (no network, host unreachable, connection refused). */
    OFFLINE,

    /** The gateway did not answer in time. */
    TIMEOUT,

    /** The gateway refused the request (4xx other than 429), even after a fresh install token. */
    REJECTED,

    /** The gateway is busy or failing (429, 5xx), or the app has no gateway configured. */
    UNAVAILABLE,

    /** The body was not a valid `AgentResponse` for the request. */
    MALFORMED,
}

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
