package com.ayudaendo.shared.invariants

import com.ayudaendo.shared.checkin.TrafficLightClassifier
import com.ayudaendo.shared.model.AgentJson
import com.ayudaendo.shared.model.AgentOutcome
import com.ayudaendo.shared.model.AgentResponse
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.NoticeCode
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.model.WellnessNotice
import com.ayudaendo.shared.wellness.WellnessContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** WEL-1 on the shared domain: no triage exists, the day is only classified, and every response carries the notice. */
class WellnessInvariantTest {

    @Test
    fun noTriageTypeExists() {
        listOf(
            "com.ayudaendo.shared.triage.Triage",
            "com.ayudaendo.shared.triage.RedFlagPhrases",
            "com.ayudaendo.shared.triage.TrafficLightClassifier",
            "com.ayudaendo.shared.model.SafetyEvaluation",
            "com.ayudaendo.shared.model.SafetyStatus",
            "com.ayudaendo.shared.model.EmergencyReason",
            "com.ayudaendo.shared.model.WarningReason",
            "com.ayudaendo.shared.model.PainOnset",
            "com.ayudaendo.shared.model.Symptom",
        ).forEach { name ->
            assertFailsWith<ClassNotFoundException>(name) { Class.forName(name) }
        }
    }

    @Test
    fun discomfortTenWithHeavyFlowIsRedAndNothingElseHappens() {
        val day = CheckIn(painScore = 10, energy = 4, bloating = 0, bleedingLevel = BleedingLevel.HEAVY)
        assertEquals(TrafficLight.RED, TrafficLightClassifier.classify(day))
        // The check-in carries only the four entries: nothing else is derived from it.
        assertEquals(
            """{"pain_score":10,"energy":4,"bloating":0,"bleeding_level":"HEAVY"}""",
            AgentJson.json.encodeToString(CheckIn.serializer(), day),
        )
    }

    @Test
    fun theRetiredEmergencyOutcomeIsGone() {
        assertEquals(listOf(AgentOutcome.COMPLETED, AgentOutcome.FALLBACK), AgentOutcome.entries)
        assertTrue(NoticeCode.entries.none { it.name == "EMERGENCY_REDIRECT" })
        assertFailsWith<IllegalArgumentException> { decode(fallback.replace("\"FALLBACK\"", "\"EMERGENCY_REDIRECT\"")) }
    }

    @Test
    fun responsesRequireTheWellnessNotice() {
        val response = decode(fallback)
        assertEquals(WellnessNotice.WELLNESS_V1, response.wellnessNotice)
        assertFailsWith<IllegalArgumentException> { decode(fallback.replace(""","wellness_notice":"WELLNESS_V1"""", "")) }
        assertFailsWith<IllegalArgumentException> { decode(fallback.replace("WELLNESS_V1", "WELLNESS_V2")) }
    }

    @Test
    fun theHelpPageDialsTheEmergencyNumberWithoutCalling() {
        assertEquals("112", WellnessContent.EMERGENCY_NUMBER)
        assertEquals("tel:112", WellnessContent.DIAL_URI)
    }

    private fun decode(json: String): AgentResponse = AgentJson.json.decodeFromString(AgentResponse.serializer(), json)

    private val fallback =
        """{"outcome":"FALLBACK","request_type":"NUTRITION_PLAN","wellness_notice":"WELLNESS_V1",""" +
            """"notice":{"code":"PROVIDER_UNAVAILABLE","message":"Inténtalo más tarde."}}"""
}
