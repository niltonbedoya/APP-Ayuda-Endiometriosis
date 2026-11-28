package com.ayudaendo.shared.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class SafetyStatus { SAFE, EMERGENCY_REDIRECT }

@Serializable
enum class AlertLevel { INFO, WARNING, CRITICAL }

/** Red flags (rules-v1 §2.1). The entry name is the wire code. */
@Serializable
enum class EmergencyReason { SUDDEN_SEVERE_PAIN, ABNORMAL_HEAVY_BLEEDING, PERITONEAL_SIGNS, SYNCOPE, FEVER }

/** Non-emergency warnings (rules-v1 §2.2). The entry name is the wire code. */
@Serializable
enum class WarningReason { SEVERE_PAIN, HEAVY_BLEEDING }

/** Disclaimers that must accompany any answer (rules-v1 §2.4). The entry name is the wire code. */
@Serializable
enum class Disclaimer { GENERAL_NOT_MEDICAL_ADVICE, PREGNANCY, BREASTFEEDING, ANTICOAGULANTS }

/** Triage result. Every list is sorted by wire code and has no duplicates. */
@Serializable
data class SafetyEvaluation(
    @SerialName("status") val status: SafetyStatus,
    @SerialName("alert_level") val alertLevel: AlertLevel,
    @SerialName("emergency_reasons") val emergencyReasons: List<EmergencyReason>,
    @SerialName("warning_reasons") val warningReasons: List<WarningReason>,
    @SerialName("required_disclaimers") val requiredDisclaimers: List<Disclaimer>,
)

/** Day status (rules-v1 §3). */
@Serializable
enum class TrafficLight { RED, YELLOW, GREEN }
