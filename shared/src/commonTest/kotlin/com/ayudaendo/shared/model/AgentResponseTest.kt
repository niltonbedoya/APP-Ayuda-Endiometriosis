package com.ayudaendo.shared.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Kotlin mirror of the `POST /v1/agent` envelope (`edge/src/core/contracts/agent-response.ts`). */
class AgentResponseTest {
    private val json = AgentJson.json

    private fun decode(wire: String): AgentResponse = json.decodeFromString(AgentResponse.serializer(), wire)

    private fun rejected(wire: String): String =
        assertFailsWith<IllegalArgumentException>("accepted: $wire") { decode(wire) }.message.orEmpty()

    @Test
    fun decodesTheEmergencyRedirect() {
        val response = assertIs<AgentResponse.EmergencyRedirect>(decode(AgentSamples.EMERGENCY_RESPONSE))
        assertEquals(AgentOutcome.EMERGENCY_REDIRECT, response.outcome)
        assertEquals(AgentRequestType.NUTRITION_PLAN, response.requestType)
        assertEquals(SafetyStatus.EMERGENCY_REDIRECT, response.safety.status)
        assertEquals(listOf(EmergencyReason.FEVER), response.safety.emergencyReasons)
        assertEquals(NoticeCode.EMERGENCY_REDIRECT, response.notice.code)
        assertEquals("Llama al 112 o acude a urgencias ahora.", response.notice.message)
    }

    @Test
    fun decodesEveryFallbackCode() {
        val unavailable = assertIs<AgentResponse.Fallback>(decode(AgentSamples.FALLBACK_PROVIDER_UNAVAILABLE))
        assertEquals(NoticeCode.PROVIDER_UNAVAILABLE, unavailable.notice.code)
        assertEquals(AgentRequestType.WORKOUT_PLAN, unavailable.requestType)
        assertNull(unavailable.audit)
        assertNull(unavailable.provider)

        val invalid = assertIs<AgentResponse.Fallback>(decode(AgentSamples.FALLBACK_INVALID_MODEL_OUTPUT))
        assertEquals(NoticeCode.INVALID_MODEL_OUTPUT, invalid.notice.code)

        val rejectedByAudit = assertIs<AgentResponse.Fallback>(decode(AgentSamples.FALLBACK_AUDIT_REJECTED))
        assertEquals(NoticeCode.AUDIT_REJECTED, rejectedByAudit.notice.code)
        assertEquals(AgentRequestType.NUTRITION_REPLACE, rejectedByAudit.requestType)
        assertEquals(AuditStatus.REJECTED_WITH_RETRY, rejectedByAudit.audit?.status)
        assertEquals(listOf("days[0].meals[0].name: must not be blank"), rejectedByAudit.audit?.contractViolations)
        assertEquals("gemini", rejectedByAudit.provider)
        assertEquals("gemini-3-flash", rejectedByAudit.model)
        assertNull(unavailable.result)
    }

    @Test
    fun aReplaceFallbackMayCarryTheUnchangedCurrentPlan() {
        val fallback = assertIs<AgentResponse.Fallback>(decode(AgentSamples.FALLBACK_AUDIT_REJECTED))
        assertEquals(
            json.decodeFromString(WeeklyNutritionPlan.serializer(), AgentSamples.PLAN),
            assertIs<AgentArtifact.NutritionPlan>(fallback.result).plan,
        )
        // The edge omits the echo when the current plan fails its own dose audit.
        val withoutPlan = AgentSamples.FALLBACK_AUDIT_REJECTED.replace(""""result":${AgentSamples.PLAN},""", "")
        assertNull(assertIs<AgentResponse.Fallback>(decode(withoutPlan)).result)
        val withWorkout = AgentSamples.FALLBACK_AUDIT_REJECTED.replace(AgentSamples.PLAN, AgentSamples.WORKOUT)
        rejected(withWorkout)
    }

    @Test
    fun aWorkoutFallbackMayCarryTheCatalogDefaultSession() {
        val fallback = AgentSamples.FALLBACK_PROVIDER_UNAVAILABLE
        assertNull(assertIs<AgentResponse.Fallback>(decode(fallback)).result)
        val withSession = assertIs<AgentResponse.Fallback>(decode(fallback.dropLast(1) + ""","result":${AgentSamples.WORKOUT}}"""))
        assertIs<AgentArtifact.Workout>(withSession.result)
        rejected(fallback.dropLast(1) + ""","result":${AgentSamples.PLAN}}""")
    }

    @Test
    fun decodesACompletedNutritionPlanAndReplacement() {
        val expected = json.decodeFromString(WeeklyNutritionPlan.serializer(), AgentSamples.PLAN)
        for (wire in listOf(AgentSamples.COMPLETED_NUTRITION_PLAN, AgentSamples.COMPLETED_NUTRITION_REPLACE)) {
            val response = assertIs<AgentResponse.Completed>(decode(wire))
            assertEquals(expected, assertIs<AgentArtifact.NutritionPlan>(response.result).plan)
            assertEquals(AuditSummary(AuditStatus.APPROVED, emptyList(), emptyList(), true), response.audit)
            assertEquals("gemini", response.provider)
            assertEquals("gemini-3-flash", response.model)
        }
    }

    @Test
    fun decodesACompletedWorkoutWithoutDroppingFields() {
        val response = assertIs<AgentResponse.Completed>(decode(AgentSamples.COMPLETED_WORKOUT))
        val workout = assertIs<AgentArtifact.Workout>(response.result).prescription
        assertEquals(Modality.RESTORATIVE, workout.modality)
        assertEquals(listOf("Abdominales tipo crunch"), workout.contraindicatedMovements)
        assertEquals(
            Exercise(
                exerciseId = "diaphragmatic_breathing",
                name = "Respiración diafragmática",
                loadTags = emptyList(),
                biomechanicalTarget = "Diafragma y suelo pélvico",
                sets = 2,
                repsOrDuration = "5 min",
                videoRef = "diaphragmatic-breathing",
                safetyNotes = "Para si notas dolor.",
            ),
            workout.exercises.single(),
        )
    }

    @Test
    fun decodesACompletedSupplementFactSheet() {
        val response = assertIs<AgentResponse.Completed>(decode(AgentSamples.COMPLETED_SUPPLEMENT))
        assertEquals(
            SupplementFactSheet(
                compound = "Cúrcuma",
                biologicalTarget = "Vías inflamatorias",
                evidenceLevel = EvidenceLevel.PRELIMINARY,
                suggestedBioavailabilityNotes = "Se absorbe mejor con grasa.",
                warnings = listOf("Consulta si tomas anticoagulantes."),
                mandatoryDisclaimer = "Información general, no es consejo médico.",
            ),
            assertIs<AgentArtifact.Supplement>(response.result).sheet,
        )
    }

    @Test
    fun unknownKeysDoNotBreakAValidResponse() {
        val withExtras = AgentSamples.COMPLETED_NUTRITION_PLAN
            .replaceFirst("{", """{"trace_id":"abc","future":{"nested":[1,2]},""")
            .replace(""""seasonality_notes":""", """"plan_version":2,"seasonality_notes":""")
            .replace(""""atomic_parity_verified":true""", """"atomic_parity_verified":true,"duration_ms":12""")
        assertEquals(decode(AgentSamples.COMPLETED_NUTRITION_PLAN), decode(withExtras))
    }

    @Test
    fun everySampleRoundTrips() {
        for ((name, wire) in AgentSamples.RESPONSES) {
            val decoded = decode(wire)
            assertEquals(decoded, decode(json.encodeToString(AgentResponse.serializer(), decoded)), name)
        }
    }

    @Test
    fun emergencyMustCarryNoModelOutput() {
        val withResult = AgentSamples.EMERGENCY_RESPONSE.dropLast(1) + ""","result":${AgentSamples.SUPPLEMENT}}"""
        assertTrue("result" in rejected(withResult))
        val withAudit = AgentSamples.EMERGENCY_RESPONSE.dropLast(1) + ""","audit":${AgentSamples.APPROVED_AUDIT}}"""
        assertTrue("audit" in rejected(withAudit))
        val withProvider = AgentSamples.EMERGENCY_RESPONSE.dropLast(1) + ""","provider":"gemini"}"""
        assertTrue("provider" in rejected(withProvider))
        val safeStatus = AgentSamples.EMERGENCY_RESPONSE.replace(AgentSamples.EMERGENCY_SAFETY, AgentSamples.SAFE)
        assertTrue("safety.status" in rejected(safeStatus))
        val wrongNotice = AgentSamples.EMERGENCY_RESPONSE.replace("\"code\":\"EMERGENCY_REDIRECT\"", "\"code\":\"AUDIT_REJECTED\"")
        assertTrue("notice.code" in rejected(wrongNotice))
    }

    @Test
    fun completedMustBeSafeApprovedAndServed() {
        val completed = AgentSamples.COMPLETED_SUPPLEMENT
        assertTrue("result" in rejected(completed.replace(""""result":${AgentSamples.SUPPLEMENT},""", "")))
        assertTrue("audit" in rejected(completed.replace(""""audit":${AgentSamples.APPROVED_AUDIT},""", "")))
        assertTrue("audit.status" in rejected(completed.replace(AgentSamples.APPROVED_AUDIT, AgentSamples.REJECTED_AUDIT)))
        assertTrue("provider" in rejected(completed.replace(""","provider":"gemini"""", "")))
        assertTrue("model" in rejected(completed.replace(""","model":"gemini-3-flash"""", "")))
        assertTrue("safety.status" in rejected(completed.replace(AgentSamples.SAFE, AgentSamples.EMERGENCY_SAFETY)))
        val withNotice = completed.dropLast(1) + ""","notice":{"code":"AUDIT_REJECTED","message":"x"}}"""
        assertTrue("notice" in rejected(withNotice))
    }

    @Test
    fun completedResultMustMatchTheRequestType() {
        rejected(AgentSamples.COMPLETED_WORKOUT.replace(AgentSamples.WORKOUT, AgentSamples.SUPPLEMENT))
        rejected(AgentSamples.COMPLETED_NUTRITION_PLAN.replace(AgentSamples.PLAN, AgentSamples.WORKOUT))
        val supplement = assertIs<AgentResponse.Completed>(decode(AgentSamples.COMPLETED_SUPPLEMENT))
        val message = assertFailsWith<IllegalArgumentException> { supplement.copy(requestType = AgentRequestType.WORKOUT_PLAN) }.message
        assertTrue("result" in message.orEmpty(), message)
    }

    @Test
    fun fallbackMustBeSafeWithAFallbackNoticeAndNoResult() {
        val fallback = AgentSamples.FALLBACK_PROVIDER_UNAVAILABLE
        val supplement = AgentSamples.FALLBACK_INVALID_MODEL_OUTPUT
        assertTrue("result" in rejected(supplement.dropLast(1) + ""","result":${AgentSamples.SUPPLEMENT}}"""))
        assertTrue("notice" in rejected(fallback.replace(Regex(""","notice":\{[^}]*\}"""), "")))
        assertTrue("notice.code" in rejected(fallback.replace("PROVIDER_UNAVAILABLE", "EMERGENCY_REDIRECT")))
        assertTrue("safety.status" in rejected(fallback.replace(AgentSamples.SAFE, AgentSamples.EMERGENCY_SAFETY)))
    }

    @Test
    fun noticeAndServedNamesMustNotBeBlank() {
        assertTrue("message" in rejected(AgentSamples.FALLBACK_INVALID_MODEL_OUTPUT.replace("No hemos podido preparar tu recomendación.", " ")))
        assertTrue("provider" in rejected(AgentSamples.COMPLETED_WORKOUT.replace("\"gemini\"", "\" \"")))
    }

    @Test
    fun aCompletedWorkoutMustCarryEveryFieldTheEdgeRequires() {
        val envelope = json.parseToJsonElement(AgentSamples.COMPLETED_WORKOUT).jsonObject
        val result = envelope.getValue("result").jsonObject
        val exercise = result.getValue("exercises").jsonArray.single().jsonObject
        for (field in listOf("exercise_id", "biomechanical_target", "reps_or_duration", "video_ref", "safety_notes", "load_tags", "name")) {
            val trimmed = JsonObject(result + ("exercises" to JsonArray(listOf(JsonObject(exercise - field)))))
            val missing = JsonObject(envelope + ("result" to trimmed)).toString()
            assertTrue(field in rejected(missing), "missing $field")
        }
        val noContraindications = AgentSamples.COMPLETED_WORKOUT.replace(""","contraindicated_movements":["Abdominales tipo crunch"]""", "")
        assertTrue("contraindicated_movements" in rejected(noContraindications))
        assertTrue("name" in rejected(AgentSamples.COMPLETED_WORKOUT.replace("\"Respiración diafragmática\"", "\" \"")))

        val noSets = assertIs<AgentResponse.Completed>(decode(AgentSamples.COMPLETED_WORKOUT.replace("\"sets\":2,", "")))
        assertNull(assertIs<AgentArtifact.Workout>(noSets.result).prescription.exercises.single().sets)
    }

    @Test
    fun anEncodedWorkoutArtifactKeepsTheRequiredFieldsEvenWhenEmpty() {
        val sparse = AgentSamples.COMPLETED_WORKOUT
            .replace("\"Diafragma y suelo pélvico\"", "\"\"")
            .replace("""["Abdominales tipo crunch"]""", "[]")
        val encoded = json.encodeToString(AgentResponse.serializer(), decode(sparse))
        listOf("exercise_id", "biomechanical_target", "reps_or_duration", "video_ref", "safety_notes", "load_tags", "contraindicated_movements")
            .forEach { assertTrue(""""$it":""" in encoded, "$it missing from $encoded") }
        assertEquals(decode(sparse), decode(encoded))
    }

    @Test
    fun theGateShapedWorkoutStillDecodesOutsideTheEnvelope() {
        // Gate inputs carry only id, name and load tags; the lenient domain type keeps reading them.
        val gate = """{"modality":"STRENGTH","exercises":[{"exercise_id":"burpees","name":"Burpees","load_tags":["IMPACT"]}]}"""
        val workout = json.decodeFromString(WorkoutPrescription.serializer(), gate)
        assertEquals(Exercise("burpees", "Burpees", listOf(LoadTag.IMPACT)), workout.exercises.single())
        assertEquals(emptyList(), workout.contraindicatedMovements)
    }

    @Test
    fun artifactContractsAreEnforcedOnDecode() {
        rejected(AgentSamples.COMPLETED_WORKOUT.replace("\"sets\":2", "\"sets\":0"))
        assertTrue("exercise_id" in rejected(AgentSamples.COMPLETED_WORKOUT.replace("\"diaphragmatic_breathing\"", "\"Diaphragmatic-Breathing\"")))
        rejected(AgentSamples.COMPLETED_SUPPLEMENT.replace("\"compound\":\"Cúrcuma\"", "\"compound\":\"\""))
        rejected(AgentSamples.COMPLETED_SUPPLEMENT.replace("\"mandatory_disclaimer\":\"Información general, no es consejo médico.\"", "\"mandatory_disclaimer\":\" \""))
        rejected(AgentSamples.COMPLETED_NUTRITION_PLAN.replace(""""digestive_tags":""", """"ignored_tags":"""))
    }
}
