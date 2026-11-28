package com.ayudaendo.shared.model

import com.ayudaendo.shared.text.isNonBlankForEdge
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder

@Serializable
enum class AgentOutcome { COMPLETED, FALLBACK, EMERGENCY_REDIRECT }

/** Why the envelope carries a deterministic message instead of (or before) an artifact. */
@Serializable
enum class NoticeCode { EMERGENCY_REDIRECT, AUDIT_REJECTED, INVALID_MODEL_OUTPUT, PROVIDER_UNAVAILABLE }

/** Safe default copy from the edge (es-ES); the app may render its own localized text from [code]. */
@Serializable
data class Notice(
    @SerialName("code") val code: NoticeCode,
    @SerialName("message") val message: String,
) {
    init {
        require(message.isNonBlankForEdge()) { "notice.message must not be blank" }
    }
}

@Serializable
enum class AuditStatus { APPROVED, REJECTED_WITH_RETRY }

/** The auditor verdict without its payload (SAF-7): the approved artifact travels once, in the result. */
@Serializable
data class AuditSummary(
    @SerialName("status") val status: AuditStatus,
    @SerialName("contract_violations") val contractViolations: List<String>,
    @SerialName("safety_violations") val safetyViolations: List<String>,
    @SerialName("atomic_parity_verified") val atomicParityVerified: Boolean,
)

/** The audited artifact of a completed response; its type follows the request type. */
sealed interface AgentArtifact {
    /** `NUTRITION_PLAN` and `NUTRITION_REPLACE`. */
    data class NutritionPlan(val plan: WeeklyNutritionPlan) : AgentArtifact

    /** `WORKOUT_PLAN`. */
    data class Workout(val prescription: WorkoutPrescription) : AgentArtifact

    /** `SUPPLEMENT_INFO`. */
    data class Supplement(val sheet: SupplementFactSheet) : AgentArtifact
}

/**
 * Response of `POST /v1/agent` (`edge/src/core/contracts/agent-response.ts`), one subtype per outcome. The
 * cross-field rules of the edge contract are checked at construction, including on decode, so a response that
 * breaks them never reaches the UI. Decode with [AgentJson.json] (JSON only).
 */
@Serializable(with = AgentResponseSerializer::class)
sealed class AgentResponse {
    abstract val outcome: AgentOutcome
    abstract val requestType: AgentRequestType
    abstract val safety: SafetyEvaluation

    /** Triage found a red flag (SAF-1): no model was called and only the emergency notice may be shown. */
    data class EmergencyRedirect(
        override val requestType: AgentRequestType,
        override val safety: SafetyEvaluation,
        val notice: Notice,
    ) : AgentResponse() {
        override val outcome: AgentOutcome get() = AgentOutcome.EMERGENCY_REDIRECT

        init {
            require(safety.status == SafetyStatus.EMERGENCY_REDIRECT) { "EMERGENCY_REDIRECT: safety.status must be EMERGENCY_REDIRECT" }
            require(notice.code == NoticeCode.EMERGENCY_REDIRECT) { "EMERGENCY_REDIRECT: notice.code must be EMERGENCY_REDIRECT" }
        }
    }

    /** An artifact approved by the auditor. */
    data class Completed(
        override val requestType: AgentRequestType,
        override val safety: SafetyEvaluation,
        val result: AgentArtifact,
        val audit: AuditSummary,
        val provider: String,
        val model: String,
    ) : AgentResponse() {
        override val outcome: AgentOutcome get() = AgentOutcome.COMPLETED

        init {
            require(safety.status == SafetyStatus.SAFE) { "COMPLETED: safety.status must be SAFE" }
            require(audit.status == AuditStatus.APPROVED) { "COMPLETED: audit.status must be APPROVED" }
            require(provider.isNonBlankForEdge()) { "COMPLETED: provider must not be blank" }
            require(model.isNonBlankForEdge()) { "COMPLETED: model must not be blank" }
            require(artifactMatches(requestType, result)) { "COMPLETED: result ${result::class.simpleName} does not match request_type $requestType" }
        }
    }

    /**
     * No new artifact: the app shows [notice] and keeps its current state. For `NUTRITION_REPLACE`, [result] may be
     * the request's current plan unchanged (grocery list recomputed by the edge); the edge omits it when that plan
     * fails its own dose audit. For `WORKOUT_PLAN`, [result] may be the catalog default session for the status
     * (P6-S4), which the app still checks with its own catalog gate. For every other type it is null.
     */
    data class Fallback(
        override val requestType: AgentRequestType,
        override val safety: SafetyEvaluation,
        val notice: Notice,
        val result: AgentArtifact? = null,
        val audit: AuditSummary? = null,
        val provider: String? = null,
        val model: String? = null,
    ) : AgentResponse() {
        override val outcome: AgentOutcome get() = AgentOutcome.FALLBACK

        init {
            require(safety.status == SafetyStatus.SAFE) { "FALLBACK: safety.status must be SAFE" }
            require(notice.code != NoticeCode.EMERGENCY_REDIRECT) { "FALLBACK: notice.code must be a fallback code" }
            when (requestType) {
                AgentRequestType.NUTRITION_REPLACE -> require(result == null || result is AgentArtifact.NutritionPlan) {
                    "FALLBACK: result must be the unchanged current plan for NUTRITION_REPLACE"
                }
                AgentRequestType.WORKOUT_PLAN -> require(result == null || result is AgentArtifact.Workout) {
                    "FALLBACK: result must be the catalog default session for WORKOUT_PLAN"
                }
                else -> require(result == null) { "FALLBACK: result must be absent" }
            }
            require(provider == null || provider.isNonBlankForEdge()) { "FALLBACK: provider must not be blank" }
            require(model == null || model.isNonBlankForEdge()) { "FALLBACK: model must not be blank" }
        }
    }
}

private fun artifactMatches(type: AgentRequestType, artifact: AgentArtifact): Boolean = when (type) {
    AgentRequestType.NUTRITION_PLAN, AgentRequestType.NUTRITION_REPLACE -> artifact is AgentArtifact.NutritionPlan
    AgentRequestType.WORKOUT_PLAN -> artifact is AgentArtifact.Workout
    AgentRequestType.SUPPLEMENT_INFO -> artifact is AgentArtifact.Supplement
}

/** Flat wire shape of the envelope; [AgentResponseSerializer] maps it to the [AgentResponse] subtypes. */
@Serializable
internal data class AgentResponseWire(
    @SerialName("outcome") val outcome: AgentOutcome,
    @SerialName("request_type") val requestType: AgentRequestType,
    @SerialName("safety") val safety: SafetyEvaluation,
    @SerialName("result") val result: JsonElement? = null,
    @SerialName("audit") val audit: AuditSummary? = null,
    @SerialName("notice") val notice: Notice? = null,
    @SerialName("provider") val provider: String? = null,
    @SerialName("model") val model: String? = null,
)

internal object AgentResponseSerializer : KSerializer<AgentResponse> {
    override val descriptor: SerialDescriptor = AgentResponseWire.serializer().descriptor

    override fun deserialize(decoder: Decoder): AgentResponse {
        val json = (decoder as? JsonDecoder)?.json ?: throw SerializationException("AgentResponse can only be decoded from JSON")
        val wire = decoder.decodeSerializableValue(AgentResponseWire.serializer())
        val outcome = wire.outcome
        return when (outcome) {
            AgentOutcome.EMERGENCY_REDIRECT -> {
                require(wire.result == null) { "$outcome: result must be absent" }
                require(wire.audit == null) { "$outcome: audit must be absent: no model was called" }
                require(wire.provider == null && wire.model == null) { "$outcome: provider and model must be absent: no model was called" }
                AgentResponse.EmergencyRedirect(wire.requestType, wire.safety, requireNotNull(wire.notice) { "$outcome: notice is required" })
            }
            AgentOutcome.COMPLETED -> {
                require(wire.notice == null) { "$outcome: notice must be absent" }
                val result = requireNotNull(wire.result) { "$outcome: result is required" }
                AgentResponse.Completed(
                    requestType = wire.requestType,
                    safety = wire.safety,
                    result = decodeArtifact(json, wire.requestType, result),
                    audit = requireNotNull(wire.audit) { "$outcome: audit is required" },
                    provider = requireNotNull(wire.provider) { "$outcome: provider and model are required" },
                    model = requireNotNull(wire.model) { "$outcome: provider and model are required" },
                )
            }
            AgentOutcome.FALLBACK -> {
                AgentResponse.Fallback(
                    requestType = wire.requestType,
                    safety = wire.safety,
                    notice = requireNotNull(wire.notice) { "$outcome: notice is required" },
                    result = wire.result?.let { decodeArtifact(json, wire.requestType, it) },
                    audit = wire.audit,
                    provider = wire.provider,
                    model = wire.model,
                )
            }
        }
    }

    override fun serialize(encoder: Encoder, value: AgentResponse) {
        val json = (encoder as? JsonEncoder)?.json ?: throw SerializationException("AgentResponse can only be encoded to JSON")
        val wire = when (value) {
            is AgentResponse.EmergencyRedirect ->
                AgentResponseWire(value.outcome, value.requestType, value.safety, notice = value.notice)
            is AgentResponse.Completed -> AgentResponseWire(
                value.outcome, value.requestType, value.safety,
                result = encodeArtifact(json, value.result), audit = value.audit, provider = value.provider, model = value.model,
            )
            is AgentResponse.Fallback -> AgentResponseWire(
                value.outcome, value.requestType, value.safety,
                result = value.result?.let { encodeArtifact(json, it) },
                audit = value.audit, notice = value.notice, provider = value.provider, model = value.model,
            )
        }
        encoder.encodeSerializableValue(AgentResponseWire.serializer(), wire)
    }

    private fun decodeArtifact(json: Json, type: AgentRequestType, result: JsonElement): AgentArtifact = when (type) {
        AgentRequestType.NUTRITION_PLAN, AgentRequestType.NUTRITION_REPLACE ->
            AgentArtifact.NutritionPlan(json.decodeFromJsonElement(WeeklyNutritionPlan.serializer(), result))
        AgentRequestType.WORKOUT_PLAN -> AgentArtifact.Workout(json.decodeFromJsonElement(WorkoutPrescriptionWire.serializer(), result).toDomain())
        AgentRequestType.SUPPLEMENT_INFO -> AgentArtifact.Supplement(json.decodeFromJsonElement(SupplementFactSheet.serializer(), result))
    }

    private fun encodeArtifact(json: Json, artifact: AgentArtifact): JsonElement = when (artifact) {
        is AgentArtifact.NutritionPlan -> json.encodeToJsonElement(WeeklyNutritionPlan.serializer(), artifact.plan)
        is AgentArtifact.Workout -> json.encodeToJsonElement(WorkoutPrescriptionWire.serializer(), WorkoutPrescriptionWire.of(artifact.prescription))
        is AgentArtifact.Supplement -> json.encodeToJsonElement(SupplementFactSheet.serializer(), artifact.sheet)
    }
}

/**
 * Strict wire shape of the edge's `WorkoutPrescription` artifact: every field the edge schema requires must be
 * present (only `sets` is optional), unlike the lenient domain [WorkoutPrescription] that the workout gate vectors
 * build from name and load tags alone. Encoding through it always writes the required fields, even when empty.
 */
@Serializable
internal data class WorkoutPrescriptionWire(
    @SerialName("modality") val modality: Modality,
    @SerialName("exercises") val exercises: List<ExerciseWire>,
    @SerialName("contraindicated_movements") val contraindicatedMovements: List<String>,
) {
    fun toDomain(): WorkoutPrescription = WorkoutPrescription(modality, exercises.map { it.toDomain() }, contraindicatedMovements)

    companion object {
        fun of(prescription: WorkoutPrescription): WorkoutPrescriptionWire = WorkoutPrescriptionWire(
            prescription.modality,
            prescription.exercises.map { ExerciseWire.of(it) },
            prescription.contraindicatedMovements,
        )
    }
}

@Serializable
internal data class ExerciseWire(
    @SerialName("exercise_id") val exerciseId: String,
    @SerialName("name") val name: String,
    @SerialName("biomechanical_target") val biomechanicalTarget: String,
    @SerialName("sets") val sets: Int? = null,
    @SerialName("reps_or_duration") val repsOrDuration: String,
    @SerialName("video_ref") val videoRef: String,
    @SerialName("safety_notes") val safetyNotes: String,
    @SerialName("load_tags") val loadTags: List<LoadTag>,
) {
    init {
        require(ExerciseId.isValid(exerciseId)) { "exercise_id must match ${ExerciseId.PATTERN}, was \"$exerciseId\"" }
        require(name.isNonBlankForEdge()) { "exercise name must not be blank" }
    }

    fun toDomain(): Exercise = Exercise(exerciseId, name, loadTags, biomechanicalTarget, sets, repsOrDuration, videoRef, safetyNotes)

    companion object {
        fun of(exercise: Exercise): ExerciseWire = ExerciseWire(
            exercise.exerciseId, exercise.name, exercise.biomechanicalTarget, exercise.sets, exercise.repsOrDuration,
            exercise.videoRef, exercise.safetyNotes, exercise.loadTags,
        )
    }
}
