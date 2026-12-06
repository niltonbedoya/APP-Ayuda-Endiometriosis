package com.ayudaendo.shared.workout

import com.ayudaendo.shared.model.Exercise
import com.ayudaendo.shared.model.ExerciseCategory
import com.ayudaendo.shared.model.ExerciseId
import com.ayudaendo.shared.model.LoadTag
import com.ayudaendo.shared.model.Modality
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How one set is measured: seconds of work ([TIME]) or a repetition count ([REPS]). */
@Serializable
enum class DoseKind { TIME, REPS }

@Serializable
data class ExerciseDose(
    @SerialName("kind") val kind: DoseKind,
    @SerialName("amount") val amount: Int,
) {
    init {
        require(amount >= 1) { "dose.amount must be >= 1, was $amount" }
    }
}

/**
 * One curated exercise of `shared/contracts/catalog/exercises.json` (P6-S1). [target] and [summary] are English and
 * only steer the planner model; display names and posture cues are app string resources keyed by [id].
 */
@Serializable
data class CatalogExercise(
    @SerialName("id") val id: String,
    @SerialName("modality") val modality: Modality,
    @SerialName("category") val category: ExerciseCategory,
    @SerialName("load_tags") val loadTags: List<LoadTag>,
    @SerialName("target") val target: String,
    @SerialName("summary") val summary: String,
    @SerialName("dose") val dose: ExerciseDose,
    @SerialName("default_sets") val defaultSets: Int,
    @SerialName("max_sets") val maxSets: Int,
    @SerialName("rest_seconds") val restSeconds: Int,
    @SerialName("video_ref") val videoRef: String,
) {
    init {
        require(ExerciseId.isValid(id)) { "catalog id must match ${ExerciseId.PATTERN}, was \"$id\"" }
        require(defaultSets in 1..maxSets) { "$id: default_sets must be in 1..max_sets, was $defaultSets of $maxSets" }
        require(category.modality == modality) { "$id: category $category does not match modality $modality" }
        require(restSeconds >= 0) { "$id: rest_seconds must be >= 0, was $restSeconds" }
    }
}

/**
 * The curated exercise library (Phase 6, WEL-2). [DEFAULT] mirrors `shared/contracts/catalog/exercises.json` exactly;
 * a jvmTest parity check compares them entry by entry. Every default session lists only ids of its own modality.
 */
class ExerciseCatalog(
    val version: String,
    val exercises: List<CatalogExercise>,
    val defaultSessions: Map<Modality, List<String>>,
) {
    private val index: Map<String, CatalogExercise> = exercises.associateBy { it.id }

    init {
        require(index.size == exercises.size) { "catalog ids must be unique" }
        require(defaultSessions.keys == Modality.entries.toSet()) { "default_sessions must list every modality, had ${defaultSessions.keys}" }
        defaultSessions.forEach { (modality, ids) ->
            ids.forEach { id ->
                val entry = requireNotNull(index[id]) { "default_sessions.$modality: unknown id $id" }
                require(entry.modality == modality) { "default_sessions.$modality: $id is ${entry.modality}" }
            }
        }
    }

    fun byId(id: String): CatalogExercise? = index[id]

    /** The exercises of one category, in catalog order. */
    fun byCategory(category: ExerciseCategory): List<CatalogExercise> = exercises.filter { it.category == category }

    /**
     * The offline default session for [modality]: the catalog default ids in order, each with its default sets. Name is the id; target, video_ref and load tags come from the
     * catalog. The apps render names, cues and dose from their own string resources keyed by id.
     */
    fun defaultSession(modality: Modality): List<Exercise> =
        defaultSessions.getValue(modality)
            .map { index.getValue(it) }
            .map { Exercise(exerciseId = it.id, name = it.id, loadTags = it.loadTags, biomechanicalTarget = it.target, sets = it.defaultSets, videoRef = it.videoRef) }

    companion object {
        private fun gentle(category: ExerciseCategory, id: String, target: String, summary: String, dose: ExerciseDose, defaultSets: Int, maxSets: Int, restSeconds: Int) =
            CatalogExercise(id, Modality.GENTLE, category, emptyList(), target, summary, dose, defaultSets, maxSets, restSeconds, "catalog/$id")

        private fun strength(
            id: String, loadTags: List<LoadTag>, target: String, summary: String, dose: ExerciseDose, defaultSets: Int, maxSets: Int, restSeconds: Int,
        ) = CatalogExercise(id, Modality.STRENGTH, ExerciseCategory.STRENGTH, loadTags, target, summary, dose, defaultSets, maxSets, restSeconds, "catalog/$id")

        private fun time(seconds: Int) = ExerciseDose(DoseKind.TIME, seconds)
        private fun reps(count: Int) = ExerciseDose(DoseKind.REPS, count)

        /** Catalog version 1, as committed in `shared/contracts/catalog/exercises.json`. */
        val DEFAULT: ExerciseCatalog = ExerciseCatalog(
            version = "1",
            exercises = listOf(
                gentle(
                    ExerciseCategory.BREATHING, "diaphragmatic_breathing", "diaphragm and pelvic floor coordination",
                    "Lying on the back, knees bent, slow belly breathing that lets the pelvic floor drop on the inhale.",
                    time(60), 3, 5, 20,
                ),
                gentle(
                    ExerciseCategory.PELVIC_FLOOR, "pelvic_floor_relaxation", "relaxation with the breath",
                    "Lying with the knees supported, gentle release of the pelvic floor timed with the exhale, no squeezing.",
                    time(45), 3, 5, 20,
                ),
                gentle(
                    ExerciseCategory.STRETCHING, "childs_pose", "gentle back and hip mobility",
                    "Kneeling, hips back towards the heels, arms forward, a cushion under the chest if needed.",
                    time(60), 2, 4, 20,
                ),
                gentle(
                    ExerciseCategory.STRETCHING, "supine_knee_rock", "gentle back and hip mobility",
                    "Lying on the back, knees bent and together, slow small rocks from side to side within comfort.",
                    time(45), 3, 5, 15,
                ),
                gentle(
                    ExerciseCategory.STRETCHING, "cat_cow", "spinal mobility",
                    "On hands and knees, slow rounding and gentle arching of the back with the breath, small range.",
                    reps(8), 2, 4, 20,
                ),
                gentle(
                    ExerciseCategory.RELAXATION, "supported_butterfly", "hip and pelvic floor release",
                    "Lying on the back, soles of the feet together, knees resting on cushions, slow breathing.",
                    time(90), 2, 3, 20,
                ),
                gentle(
                    ExerciseCategory.RELAXATION, "legs_up_the_wall", "relaxation and lower back release",
                    "Lying on the back with the legs resting up a wall, a folded towel under the hips if comfortable.",
                    time(120), 1, 2, 20,
                ),
                gentle(
                    ExerciseCategory.STRETCHING, "glute_ball_release", "gentle self-massage of the glutes",
                    "Lying or standing against a wall with a soft ball under one buttock, slow pressure that stays comfortable.",
                    time(60), 2, 4, 15,
                ),
                gentle(
                    ExerciseCategory.STRETCHING, "supine_piriformis_stretch", "deep hip rotator stretch",
                    "Lying on the back, ankle crossed over the opposite knee, gentle pull of the lower leg towards the chest.",
                    time(45), 2, 4, 15,
                ),
                gentle(
                    ExerciseCategory.BREATHING, "extended_exhale_breathing", "calming breath rhythm",
                    "Seated or lying, breathe in through the nose and let the out-breath run a little longer, easy and unforced.",
                    time(60), 2, 4, 20,
                ),
                gentle(
                    ExerciseCategory.BREATHING, "rib_expansion_breathing", "rib cage and side breathing",
                    "Seated, hands on the lower ribs, breathe so the ribs widen sideways under the hands, slow and relaxed.",
                    time(60), 2, 4, 20,
                ),
                gentle(
                    ExerciseCategory.RELAXATION, "supported_rest_pose", "full body rest",
                    "Lying on the back with a cushion under the knees and a small one under the head, arms loose, letting the body be held.",
                    time(120), 1, 2, 20,
                ),
                gentle(
                    ExerciseCategory.MEDITATION, "body_scan_meditation", "body awareness",
                    "Lying down, move the attention slowly from the feet to the head, noticing each area without trying to change it.",
                    time(180), 1, 2, 20,
                ),
                gentle(
                    ExerciseCategory.MEDITATION, "mindful_sitting", "attention on the breath",
                    "Seated comfortably, follow the breath and gently return to it each time the mind wanders.",
                    time(120), 1, 3, 20,
                ),
                gentle(
                    ExerciseCategory.MEDITATION, "loving_kindness_pause", "kind attention",
                    "Seated or lying, repeat a few kind words to yourself in rhythm with the breath.",
                    time(120), 1, 2, 20,
                ),
                gentle(
                    ExerciseCategory.PELVIC_FLOOR, "gentle_pelvic_floor_activation", "pelvic floor awareness with the breath",
                    "Lying with the knees bent, a soft lift of the pelvic floor on the exhale and a full release on the inhale, no straining.",
                    reps(6), 2, 3, 20,
                ),
                gentle(
                    ExerciseCategory.PELVIC_FLOOR, "pelvic_tilts", "gentle pelvic mobility",
                    "Lying with the knees bent, slowly rock the pelvis to flatten and release the lower back with the breath, small range.",
                    reps(8), 2, 4, 20,
                ),
                strength(
                    "glute_bridge", emptyList(), "glutes and posterior chain",
                    "Lying on the back, knees bent, lift the hips with the exhale and lower slowly.",
                    reps(12), 3, 4, 45,
                ),
                strength(
                    "bird_dog", emptyList(), "trunk stability",
                    "On hands and knees, reach the opposite arm and leg long without arching, alternate sides.",
                    reps(10), 3, 4, 45,
                ),
                strength(
                    "side_lying_clam", emptyList(), "hip abductors",
                    "Lying on the side, knees bent, open the top knee without rolling the pelvis back.",
                    reps(12), 3, 4, 30,
                ),
                strength(
                    "dead_bug", emptyList(), "deep core with low abdominal pressure",
                    "Lying on the back, arms up and knees over the hips, lower the opposite arm and leg slowly while breathing out.",
                    reps(8), 3, 4, 45,
                ),
                strength(
                    "bodyweight_squat", emptyList(), "legs",
                    "Feet hip-width apart, sit back towards a chair and stand up with the exhale.",
                    reps(10), 3, 4, 60,
                ),
                strength(
                    "wall_push_up", emptyList(), "chest and arms",
                    "Hands on a wall at shoulder height, bend and straighten the elbows with the body in one line.",
                    reps(10), 3, 4, 45,
                ),
                strength(
                    "band_row", emptyList(), "upper back",
                    "Seated or standing, pull an elastic band towards the ribs, shoulders down, and return slowly.",
                    reps(12), 3, 4, 45,
                ),
                strength(
                    "forearm_plank", listOf(LoadTag.HIGH_INTRA_ABDOMINAL_PRESSURE), "trunk endurance",
                    "On the forearms and knees or toes, body in one line, breathing steadily without holding the breath.",
                    time(20), 3, 4, 45,
                ),
                strength(
                    "dumbbell_romanian_deadlift", listOf(LoadTag.HEAVY_LOAD, LoadTag.HIGH_INTRA_ABDOMINAL_PRESSURE), "hamstrings and glutes",
                    "Standing with dumbbells, hinge at the hips with a long back, lower to mid-shin and stand up.",
                    reps(8), 3, 4, 75,
                ),
            ),
            defaultSessions = mapOf(
                Modality.GENTLE to listOf(
                    "diaphragmatic_breathing", "pelvic_floor_relaxation", "supine_knee_rock", "childs_pose", "supported_butterfly",
                ),
                Modality.STRENGTH to listOf("glute_bridge", "bird_dog", "side_lying_clam", "dead_bug", "bodyweight_squat", "band_row"),
            ),
        )
    }
}
