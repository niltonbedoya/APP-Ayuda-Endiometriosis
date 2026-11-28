package com.ayudaendo.shared.triage

import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.SafetyEvaluation
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.TrafficLight

/** Day status from a check-in (rules-v1 §3); the first matching rule wins. */
object TrafficLightClassifier {
    private const val RED_PAIN = 7
    private const val YELLOW_PAIN = 4
    private const val EXHAUSTED_ENERGY = 1
    private const val YELLOW_MAX_ENERGY = 3
    private const val YELLOW_BLOATING = 2

    fun classify(checkIn: CheckIn): TrafficLight = when {
        isRed(checkIn) -> TrafficLight.RED
        isYellow(checkIn) -> TrafficLight.YELLOW
        else -> TrafficLight.GREEN
    }

    /**
     * Same rules, but rule 1 uses a triage result the caller already has, which can
     * include the free-text message (a note-only emergency is RED).
     */
    fun classify(checkIn: CheckIn, safety: SafetyEvaluation): TrafficLight =
        if (safety.status == SafetyStatus.EMERGENCY_REDIRECT) TrafficLight.RED else classify(checkIn)

    private fun isRed(checkIn: CheckIn): Boolean =
        Triage.evaluate(checkIn).status == SafetyStatus.EMERGENCY_REDIRECT ||
            checkIn.painScore >= RED_PAIN ||
            checkIn.bleedingLevel == BleedingLevel.HEAVY ||
            checkIn.bleedingLevel == BleedingLevel.VERY_HEAVY ||
            checkIn.energy == EXHAUSTED_ENERGY

    private fun isYellow(checkIn: CheckIn): Boolean =
        checkIn.painScore >= YELLOW_PAIN ||
            checkIn.energy <= YELLOW_MAX_ENERGY ||
            checkIn.bloating >= YELLOW_BLOATING ||
            checkIn.bleedingLevel == BleedingLevel.MODERATE
}
