package com.ayudaendo.app.ui.components

import androidx.annotation.StringRes
import com.ayudaendo.app.R
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.EvidenceLevel
import com.ayudaendo.shared.model.PainOnset
import com.ayudaendo.shared.model.Symptom
import com.ayudaendo.shared.model.TrafficLight

/** Single mapping from domain values to Spanish copy, so every screen words them the same way. */
object Labels {
    @StringRes
    fun status(light: TrafficLight): Int = when (light) {
        TrafficLight.GREEN -> R.string.status_green
        TrafficLight.YELLOW -> R.string.status_yellow
        TrafficLight.RED -> R.string.status_red
    }

    @StringRes
    fun reason(reason: EmergencyReason): Int = when (reason) {
        EmergencyReason.SUDDEN_SEVERE_PAIN -> R.string.reason_sudden_severe_pain
        EmergencyReason.ABNORMAL_HEAVY_BLEEDING -> R.string.reason_abnormal_heavy_bleeding
        EmergencyReason.PERITONEAL_SIGNS -> R.string.reason_peritoneal_signs
        EmergencyReason.SYNCOPE -> R.string.reason_syncope
        EmergencyReason.FEVER -> R.string.reason_fever
    }

    @StringRes
    fun bleeding(level: BleedingLevel): Int = when (level) {
        BleedingLevel.NONE -> R.string.bleeding_none
        BleedingLevel.SPOTTING -> R.string.bleeding_spotting
        BleedingLevel.LIGHT -> R.string.bleeding_light
        BleedingLevel.MODERATE -> R.string.bleeding_moderate
        BleedingLevel.HEAVY -> R.string.bleeding_heavy
        BleedingLevel.VERY_HEAVY -> R.string.bleeding_very_heavy
    }

    @StringRes
    fun bleedingDescription(level: BleedingLevel): Int = when (level) {
        BleedingLevel.NONE -> R.string.bleeding_none_desc
        BleedingLevel.SPOTTING -> R.string.bleeding_spotting_desc
        BleedingLevel.LIGHT -> R.string.bleeding_light_desc
        BleedingLevel.MODERATE -> R.string.bleeding_moderate_desc
        BleedingLevel.HEAVY -> R.string.bleeding_heavy_desc
        BleedingLevel.VERY_HEAVY -> R.string.bleeding_very_heavy_desc
    }

    @StringRes
    fun symptom(symptom: Symptom): Int = when (symptom) {
        Symptom.FEVER -> R.string.symptom_fever
        Symptom.SYNCOPE -> R.string.symptom_syncope
        Symptom.PERITONEAL_SIGNS -> R.string.symptom_peritoneal
    }

    @StringRes
    fun onset(onset: PainOnset): Int = when (onset) {
        PainOnset.SUDDEN -> R.string.checkin_onset_sudden
        PainOnset.GRADUAL -> R.string.checkin_onset_gradual
    }

    /** A supplement sheet's evidence level, always as a word (never color alone). */
    @StringRes
    fun evidence(level: EvidenceLevel): Int = when (level) {
        EvidenceLevel.HIGH -> R.string.guide_evidence_high
        EvidenceLevel.MODERATE -> R.string.guide_evidence_moderate
        EvidenceLevel.PRELIMINARY -> R.string.guide_evidence_preliminary
    }

    /** Energy 1..5. */
    @StringRes
    fun energy(level: Int): Int = ENERGY[level - 1]

    /** Bloating 0..3. */
    @StringRes
    fun bloating(level: Int): Int = BLOATING[level]

    private val ENERGY = listOf(R.string.energy_1, R.string.energy_2, R.string.energy_3, R.string.energy_4, R.string.energy_5)
    private val BLOATING = listOf(R.string.bloating_0, R.string.bloating_1, R.string.bloating_2, R.string.bloating_3)
}
