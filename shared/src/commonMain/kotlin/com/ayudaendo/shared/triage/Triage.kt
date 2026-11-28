package com.ayudaendo.shared.triage

import com.ayudaendo.shared.model.AlertLevel
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.PainOnset
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.SafetyEvaluation
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.Symptom
import com.ayudaendo.shared.model.WarningReason
import com.ayudaendo.shared.text.sortedUniqueBy

/** Deterministic, on-device red-flag triage (rules-v1 §2; SAF-1, SAF-2, SAF-5). */
object Triage {
    private const val MAX_PAIN = 10
    private const val SEVERE_PAIN_THRESHOLD = 8

    fun evaluate(checkIn: CheckIn, profile: RiskProfile = RiskProfile(), message: String? = null): SafetyEvaluation {
        val emergencies = (checkInEmergencies(checkIn) + RedFlagPhrases.detect(message)).sortedUniqueBy { it.name }
        val warnings = if (emergencies.isEmpty()) warnings(checkIn).sortedUniqueBy { it.name } else emptyList()
        return SafetyEvaluation(
            status = if (emergencies.isEmpty()) SafetyStatus.SAFE else SafetyStatus.EMERGENCY_REDIRECT,
            alertLevel = when {
                emergencies.isNotEmpty() -> AlertLevel.CRITICAL
                warnings.isNotEmpty() -> AlertLevel.WARNING
                else -> AlertLevel.INFO
            },
            emergencyReasons = emergencies,
            warningReasons = warnings,
            requiredDisclaimers = disclaimers(profile).sortedUniqueBy { it.name },
        )
    }

    private fun checkInEmergencies(checkIn: CheckIn): List<EmergencyReason> = buildList {
        if (checkIn.painScore == MAX_PAIN && checkIn.painOnset == PainOnset.SUDDEN) add(EmergencyReason.SUDDEN_SEVERE_PAIN)
        if (checkIn.bleedingLevel == BleedingLevel.VERY_HEAVY) add(EmergencyReason.ABNORMAL_HEAVY_BLEEDING)
        checkIn.symptoms.forEach { add(it.toEmergencyReason()) }
    }

    private fun Symptom.toEmergencyReason(): EmergencyReason = when (this) {
        Symptom.FEVER -> EmergencyReason.FEVER
        Symptom.SYNCOPE -> EmergencyReason.SYNCOPE
        Symptom.PERITONEAL_SIGNS -> EmergencyReason.PERITONEAL_SIGNS
    }

    private fun warnings(checkIn: CheckIn): List<WarningReason> = buildList {
        if (checkIn.painScore >= SEVERE_PAIN_THRESHOLD) add(WarningReason.SEVERE_PAIN)
        if (checkIn.bleedingLevel == BleedingLevel.HEAVY) add(WarningReason.HEAVY_BLEEDING)
    }

    private fun disclaimers(profile: RiskProfile): List<Disclaimer> = buildList {
        add(Disclaimer.GENERAL_NOT_MEDICAL_ADVICE)
        if (profile.pregnant) add(Disclaimer.PREGNANCY)
        if (profile.breastfeeding) add(Disclaimer.BREASTFEEDING)
        if (profile.anticoagulants) add(Disclaimer.ANTICOAGULANTS)
    }
}
