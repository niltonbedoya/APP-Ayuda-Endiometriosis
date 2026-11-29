package com.ayudaendo.shared.model

import kotlinx.serialization.Serializable

/** Day status (rules-v2 §3). */
@Serializable
enum class TrafficLight { RED, YELLOW, GREEN }
