package com.ayudaendo.shared.model

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** `WellnessState` ranges mirror `edge/src/core/contracts/wellness-state.ts`. */
class WellnessStateContractTest {
    private val window = LowEnergyWindow(startDay = 2, endDay = 4, intensity = Intensity.HIGH)

    private fun state(cycleDay: Int = 1, confidence: Double = 0.5) =
        WellnessState(CyclePhase.MENSTRUAL, TrafficLight.RED, cycleDay, confidence, window)

    @Test
    fun lowEnergyWindowDaysArePositiveAndOrdered() {
        LowEnergyWindow(1, 1, Intensity.LOW)
        assertFailsWith<IllegalArgumentException> { LowEnergyWindow(0, 1, Intensity.LOW) }
        assertFailsWith<IllegalArgumentException> { LowEnergyWindow(3, 2, Intensity.LOW) }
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
        val wire = """{"current_phase":"MENSTRUAL","traffic_light_status":"RED","cycle_day":1,"estimate_confidence":0.5,""" +
            """"projected_low_energy_window":{"start_day":2,"end_day":4,"intensity":"HIGH"}}"""
        assertEquals(wire, Json.encodeToString(state()))
        assertEquals(state(), Json.decodeFromString<WellnessState>(wire))
    }

    @Test
    fun decodingRejectsAReversedWindow() {
        val wire = """{"start_day":4,"end_day":2,"intensity":"HIGH"}"""
        assertFailsWith<IllegalArgumentException> { Json.decodeFromString<LowEnergyWindow>(wire) }
    }
}
