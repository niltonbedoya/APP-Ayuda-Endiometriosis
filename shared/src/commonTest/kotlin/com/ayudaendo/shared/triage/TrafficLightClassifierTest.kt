package com.ayudaendo.shared.triage

import com.ayudaendo.shared.checkIn
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.PainOnset
import com.ayudaendo.shared.model.Symptom
import com.ayudaendo.shared.model.TrafficLight
import kotlin.test.Test
import kotlin.test.assertEquals

/** rules-v1 §3. */
class TrafficLightClassifierTest {
    private fun classify(
        pain: Int = 0,
        energy: Int = 5,
        bloating: Int = 0,
        bleeding: BleedingLevel = BleedingLevel.NONE,
        symptoms: Set<Symptom> = emptySet(),
        onset: PainOnset? = null,
    ) = TrafficLightClassifier.classify(checkIn(pain, onset, energy, bloating, bleeding, symptoms))

    @Test
    fun painBoundaries() {
        assertEquals(TrafficLight.GREEN, classify(pain = 3))
        assertEquals(TrafficLight.YELLOW, classify(pain = 4))
        assertEquals(TrafficLight.YELLOW, classify(pain = 6))
        assertEquals(TrafficLight.RED, classify(pain = 7))
    }

    @Test
    fun energyBoundaries() {
        assertEquals(TrafficLight.RED, classify(energy = 1))
        assertEquals(TrafficLight.YELLOW, classify(energy = 2))
        assertEquals(TrafficLight.YELLOW, classify(energy = 3))
        assertEquals(TrafficLight.GREEN, classify(energy = 4))
    }

    @Test
    fun bloatingBoundaries() {
        assertEquals(TrafficLight.GREEN, classify(bloating = 1))
        assertEquals(TrafficLight.YELLOW, classify(bloating = 2))
        assertEquals(TrafficLight.YELLOW, classify(bloating = 3))
    }

    @Test
    fun bleedingLevels() {
        assertEquals(TrafficLight.GREEN, classify(bleeding = BleedingLevel.NONE))
        assertEquals(TrafficLight.GREEN, classify(bleeding = BleedingLevel.SPOTTING))
        assertEquals(TrafficLight.GREEN, classify(bleeding = BleedingLevel.LIGHT))
        assertEquals(TrafficLight.YELLOW, classify(bleeding = BleedingLevel.MODERATE))
        assertEquals(TrafficLight.RED, classify(bleeding = BleedingLevel.HEAVY))
        assertEquals(TrafficLight.RED, classify(bleeding = BleedingLevel.VERY_HEAVY))
    }

    @Test
    fun triageEmergencyForcesRedOnAnOtherwiseGreenDay() {
        assertEquals(TrafficLight.RED, classify(symptoms = setOf(Symptom.FEVER)))
        assertEquals(TrafficLight.RED, classify(symptoms = setOf(Symptom.SYNCOPE)))
        assertEquals(TrafficLight.RED, classify(symptoms = setOf(Symptom.PERITONEAL_SIGNS)))
    }

    @Test
    fun redWinsOverYellow() {
        assertEquals(TrafficLight.RED, classify(pain = 5, energy = 1, bloating = 3))
    }
}
