package com.ayudaendo.shared.model

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** `BiologicalState` ranges mirror `edge/src/core/contracts/biological-state.ts`. */
class BiologicalStateContractTest {
    private val window = RiskWindow(startDay = 2, endDay = 4, riskIntensity = RiskIntensity.HIGH)

    private fun state(cycleDay: Int = 1, confidence: Double = 0.5) =
        BiologicalState(CyclePhase.MENSTRUAL, TrafficLight.RED, cycleDay, confidence, window)

    @Test
    fun riskWindowDaysArePositiveAndOrdered() {
        RiskWindow(1, 1, RiskIntensity.LOW)
        assertFailsWith<IllegalArgumentException> { RiskWindow(0, 1, RiskIntensity.LOW) }
        assertFailsWith<IllegalArgumentException> { RiskWindow(3, 2, RiskIntensity.LOW) }
    }

    @Test
    fun cycleDayIsOneBased() {
        state(cycleDay = 1)
        assertFailsWith<IllegalArgumentException> { state(cycleDay = 0) }
    }

    @Test
    fun confidenceIsWithinZeroAndOne() {
        state(confidence = 0.0)
        state(confidence = 1.0)
        listOf(-0.01, 1.01, Double.NaN).forEach { assertFailsWith<IllegalArgumentException>("$it") { state(confidence = it) } }
    }

    @Test
    fun wireNamesAreSnakeCase() {
        val wire = """{"current_phase":"MENSTRUAL","traffic_light_status":"RED","cycle_day":1,"confidence_score":0.5,""" +
            """"projected_risk_window":{"start_day":2,"end_day":4,"risk_intensity":"HIGH"}}"""
        assertEquals(wire, Json.encodeToString(state()))
        assertEquals(state(), Json.decodeFromString<BiologicalState>(wire))
    }

    @Test
    fun decodingRejectsAReversedWindow() {
        val wire = """{"start_day":4,"end_day":2,"risk_intensity":"HIGH"}"""
        assertFailsWith<IllegalArgumentException> { Json.decodeFromString<RiskWindow>(wire) }
    }
}
