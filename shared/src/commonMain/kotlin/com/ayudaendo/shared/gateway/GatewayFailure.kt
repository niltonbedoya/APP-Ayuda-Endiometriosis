package com.ayudaendo.shared.gateway

/**
 * Why the edge gateway gave no usable envelope, as each app's gateway client reports it. It never carries server or
 * model text; the apps map it to their own copy.
 */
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
