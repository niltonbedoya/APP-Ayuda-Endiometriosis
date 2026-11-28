package com.ayudaendo.shared.triage

import com.ayudaendo.shared.checkIn
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.TrafficLight
import kotlin.test.Test
import kotlin.test.assertEquals

/** rules-v1 §3 rule 1: RED whenever triage (which includes the message) is EMERGENCY_REDIRECT. */
class TrafficLightClassifierSafetyTest {

    @Test
    fun noteOnlyEmergencyIsRed() {
        val calm = checkIn()
        val safety = Triage.evaluate(calm, RiskProfile(), "Me he desmayado esta mañana")
        assertEquals(SafetyStatus.EMERGENCY_REDIRECT, safety.status)

        assertEquals(TrafficLight.RED, TrafficLightClassifier.classify(calm, safety))
    }

    @Test
    fun safeEvaluationFallsBackToTheCheckInRule() {
        listOf(
            checkIn() to TrafficLight.GREEN,
            checkIn(pain = 5) to TrafficLight.YELLOW,
            checkIn(bleeding = BleedingLevel.HEAVY) to TrafficLight.RED,
        ).forEach { (input, expected) ->
            val safety = Triage.evaluate(input, RiskProfile(), "Hoy estoy algo cansada")
            assertEquals(SafetyStatus.SAFE, safety.status)

            assertEquals(expected, TrafficLightClassifier.classify(input, safety))
            assertEquals(TrafficLightClassifier.classify(input), TrafficLightClassifier.classify(input, safety))
        }
    }
}
