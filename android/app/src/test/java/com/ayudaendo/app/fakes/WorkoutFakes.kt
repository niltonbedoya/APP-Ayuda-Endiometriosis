package com.ayudaendo.app.fakes

import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.shared.model.AgentArtifact
import com.ayudaendo.shared.model.AgentRequestType
import com.ayudaendo.shared.model.AgentResponse
import com.ayudaendo.shared.model.AuditStatus
import com.ayudaendo.shared.model.AuditSummary
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.Exercise
import com.ayudaendo.shared.model.LoadTag
import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.Notice
import com.ayudaendo.shared.model.NoticeCode
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.model.WorkoutPrescription
import java.time.LocalDate

/** A stored check-in for [date] whose saved traffic light is [light] (synthetic values). */
fun storedCheckIn(
    light: TrafficLight,
    date: LocalDate = TODAY,
    checkIn: CheckIn = CheckIn(painScore = if (light == TrafficLight.RED) 6 else 2, painOnset = null, energy = 3, bloating = 1, bleedingLevel = BleedingLevel.NONE, symptoms = emptySet()),
    note: String? = null,
    emergency: List<EmergencyReason> = emptyList(),
) = DailyCheckIn(
    date = date,
    checkIn = checkIn,
    note = note,
    trafficLight = light,
    safetyStatus = if (emergency.isEmpty()) SafetyStatus.SAFE else SafetyStatus.EMERGENCY_REDIRECT,
    emergencyReasons = emergency,
)

/** A model pick as the edge composes it; the model `name` and `safety_notes` are never shown. */
fun pick(id: String, sets: Int? = null, loadTags: List<LoadTag> = emptyList()) =
    Exercise(exerciseId = id, name = "Texto del modelo que nunca se muestra", loadTags = loadTags, sets = sets, safetyNotes = "Nota libre que nunca se muestra")

fun prescription(modality: Modality, vararg exercises: Exercise) = WorkoutPrescription(modality, exercises.toList())

fun workoutCompleted(prescription: WorkoutPrescription) = AgentResponse.Completed(
    requestType = AgentRequestType.WORKOUT_PLAN,
    safety = SAFE_EVALUATION,
    result = AgentArtifact.Workout(prescription),
    audit = AuditSummary(AuditStatus.APPROVED, emptyList(), emptyList(), atomicParityVerified = true),
    provider = "gemini",
    model = "test-model",
)

fun workoutFallback() = AgentResponse.Fallback(
    requestType = AgentRequestType.WORKOUT_PLAN,
    safety = SAFE_EVALUATION,
    notice = Notice(NoticeCode.AUDIT_REJECTED, "Texto del servidor que nunca se muestra."),
)
