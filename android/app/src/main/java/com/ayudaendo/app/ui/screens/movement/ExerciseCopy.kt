package com.ayudaendo.app.ui.screens.movement

import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import com.ayudaendo.app.R

/**
 * es-ES display copy per catalog id (P6-S1): the name and 2–3 posture cues. Explicit references, so resource
 * shrinking keeps them and lint sees them used; `ExerciseCopyTest` fails when a catalog id has no copy.
 * The model's own `name` and `movement_notes` are never shown.
 */
object ExerciseCopy {
    private data class Copy(@param:StringRes val name: Int, @param:ArrayRes val cues: Int)

    private val COPY: Map<String, Copy> = mapOf(
        "diaphragmatic_breathing" to Copy(R.string.exercise_diaphragmatic_breathing_name, R.array.exercise_diaphragmatic_breathing_cues),
        "pelvic_floor_relaxation" to Copy(R.string.exercise_pelvic_floor_relaxation_name, R.array.exercise_pelvic_floor_relaxation_cues),
        "childs_pose" to Copy(R.string.exercise_childs_pose_name, R.array.exercise_childs_pose_cues),
        "supine_knee_rock" to Copy(R.string.exercise_supine_knee_rock_name, R.array.exercise_supine_knee_rock_cues),
        "cat_cow" to Copy(R.string.exercise_cat_cow_name, R.array.exercise_cat_cow_cues),
        "supported_butterfly" to Copy(R.string.exercise_supported_butterfly_name, R.array.exercise_supported_butterfly_cues),
        "legs_up_the_wall" to Copy(R.string.exercise_legs_up_the_wall_name, R.array.exercise_legs_up_the_wall_cues),
        "glute_ball_release" to Copy(R.string.exercise_glute_ball_release_name, R.array.exercise_glute_ball_release_cues),
        "supine_piriformis_stretch" to Copy(R.string.exercise_supine_piriformis_stretch_name, R.array.exercise_supine_piriformis_stretch_cues),
        "glute_bridge" to Copy(R.string.exercise_glute_bridge_name, R.array.exercise_glute_bridge_cues),
        "bird_dog" to Copy(R.string.exercise_bird_dog_name, R.array.exercise_bird_dog_cues),
        "side_lying_clam" to Copy(R.string.exercise_side_lying_clam_name, R.array.exercise_side_lying_clam_cues),
        "dead_bug" to Copy(R.string.exercise_dead_bug_name, R.array.exercise_dead_bug_cues),
        "bodyweight_squat" to Copy(R.string.exercise_bodyweight_squat_name, R.array.exercise_bodyweight_squat_cues),
        "wall_push_up" to Copy(R.string.exercise_wall_push_up_name, R.array.exercise_wall_push_up_cues),
        "band_row" to Copy(R.string.exercise_band_row_name, R.array.exercise_band_row_cues),
        "forearm_plank" to Copy(R.string.exercise_forearm_plank_name, R.array.exercise_forearm_plank_cues),
        "dumbbell_romanian_deadlift" to Copy(R.string.exercise_dumbbell_romanian_deadlift_name, R.array.exercise_dumbbell_romanian_deadlift_cues),
    )

    @StringRes
    fun name(exerciseId: String): Int? = COPY[exerciseId]?.name

    @ArrayRes
    fun cues(exerciseId: String): Int? = COPY[exerciseId]?.cues
}
