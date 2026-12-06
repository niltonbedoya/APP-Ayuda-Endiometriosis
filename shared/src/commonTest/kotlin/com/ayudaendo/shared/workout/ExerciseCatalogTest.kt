package com.ayudaendo.shared.workout

import com.ayudaendo.shared.model.Exercise
import com.ayudaendo.shared.model.ExerciseCategory
import com.ayudaendo.shared.model.LoadTag
import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.model.WorkoutPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** P6-S1 catalog and the default session builder; the JSON parity check lives in jvmTest. */
class ExerciseCatalogTest {
    private val catalog = ExerciseCatalog.DEFAULT

    private fun entry(
        id: String,
        modality: Modality,
        loadTags: List<LoadTag> = emptyList(),
        defaultSets: Int = 2,
        maxSets: Int = 3,
    ) = CatalogExercise(
        id = id, modality = modality,
        category = if (modality == Modality.STRENGTH) ExerciseCategory.STRENGTH else ExerciseCategory.STRETCHING, loadTags = loadTags, target = "t", summary = "s",
        dose = ExerciseDose(DoseKind.TIME, 30), defaultSets = defaultSets, maxSets = maxSets, restSeconds = 15,
        videoRef = "catalog/$id",
    )

    @Test
    fun holdsTheGentleAndTheStrengthExercises() {
        assertEquals(17, catalog.exercises.count { it.modality == Modality.GENTLE })
        assertEquals(9, catalog.exercises.count { it.modality == Modality.STRENGTH })
        assertEquals(catalog.exercises.size, catalog.exercises.map { it.id }.toSet().size)
    }

    @Test
    fun everyCategoryHoldsAtLeastThreeExercises() {
        for (category in ExerciseCategory.entries) {
            assertTrue(catalog.byCategory(category).size >= 3, "$category has ${catalog.byCategory(category).size}")
        }
        assertEquals(catalog.exercises.size, ExerciseCategory.entries.sumOf { catalog.byCategory(it).size })
    }

    @Test
    fun theGentleCategoriesAreGentleWorkWithNoLoadTags() {
        val gentle = ExerciseCategory.entries.filter { it != ExerciseCategory.STRENGTH }
        assertEquals(5, gentle.size)
        for (category in gentle) {
            catalog.byCategory(category).forEach {
                assertEquals(Modality.GENTLE, it.modality, it.id)
                assertEquals(emptyList(), it.loadTags, it.id)
            }
        }
        catalog.byCategory(ExerciseCategory.STRENGTH).forEach { assertEquals(Modality.STRENGTH, it.modality, it.id) }
    }

    @Test
    fun aCategoryThatDoesNotMatchTheModalityIsRejected() {
        assertFailsWith<IllegalArgumentException> {
            CatalogExercise(
                id = "x_y", modality = Modality.GENTLE, category = ExerciseCategory.STRENGTH, loadTags = emptyList(), target = "t",
                summary = "s", dose = ExerciseDose(DoseKind.TIME, 30), defaultSets = 1, maxSets = 1, restSeconds = 0, videoRef = "catalog/x_y",
            )
        }
    }

    @Test
    fun looksUpEntriesById() {
        assertEquals(Modality.STRENGTH, catalog.byId("forearm_plank")?.modality)
        assertNull(catalog.byId("burpees"))
    }

    @Test
    fun theDefaultSessionFollowsTheCatalogOrderWithDefaultSetsAndCatalogValues() {
        val session = catalog.defaultSession(Modality.GENTLE)
        assertEquals(
            listOf("diaphragmatic_breathing", "pelvic_floor_relaxation", "supine_knee_rock", "childs_pose", "supported_butterfly"),
            session.map { it.exerciseId },
        )
        assertEquals(
            Exercise(
                exerciseId = "childs_pose",
                name = "childs_pose",
                loadTags = emptyList(),
                biomechanicalTarget = "gentle back and hip mobility",
                sets = 2,
                videoRef = "catalog/childs_pose",
            ),
            session[3],
        )
        assertEquals(
            listOf("glute_bridge", "bird_dog", "side_lying_clam", "dead_bug", "bodyweight_squat", "band_row"),
            catalog.defaultSession(Modality.STRENGTH).map { it.exerciseId },
        )
    }

    @Test
    fun theDefaultSessionKeepsEveryCatalogDefaultIdWhateverItsLoadTags() {
        val custom = ExerciseCatalog(
            version = "test",
            exercises = listOf(
                entry("bridge", Modality.STRENGTH),
                entry("plank", Modality.STRENGTH, listOf(LoadTag.HIGH_INTRA_ABDOMINAL_PRESSURE)),
                entry("deadlift", Modality.STRENGTH, listOf(LoadTag.HEAVY_LOAD)),
                entry("jumps", Modality.STRENGTH, listOf(LoadTag.IMPACT)),
            ),
            defaultSessions = mapOf(Modality.STRENGTH to listOf("plank", "bridge", "deadlift", "jumps"), Modality.GENTLE to emptyList()),
        )
        assertEquals(listOf("plank", "bridge", "deadlift", "jumps"), custom.defaultSession(Modality.STRENGTH).map { it.exerciseId })
        assertEquals(emptyList(), custom.defaultSession(Modality.GENTLE))
    }

    @Test
    fun everyDefaultSessionPassesTheCatalogGateForItsStatus() {
        val gentle = WorkoutPlan(Modality.GENTLE, catalog.defaultSession(Modality.GENTLE))
        assertEquals(emptyList(), WorkoutGate.evaluate(gentle, TrafficLight.RED, catalog).violations)
        val strength = WorkoutPlan(Modality.STRENGTH, catalog.defaultSession(Modality.STRENGTH))
        for (status in listOf(TrafficLight.GREEN, TrafficLight.YELLOW)) {
            assertEquals(emptyList(), WorkoutGate.evaluate(strength, status, catalog).violations, "$status")
        }
    }

    @Test
    fun theGateNormalizesTheDefaultSessionToItself() {
        val session = WorkoutPlan(Modality.STRENGTH, catalog.defaultSession(Modality.STRENGTH))
        assertEquals(session, WorkoutGate.evaluate(session, TrafficLight.GREEN, catalog = catalog).normalized)
    }

    @Test
    fun rejectsAnInconsistentCatalog() {
        val bridge = entry("bridge", Modality.STRENGTH)
        val rest = mapOf(Modality.STRENGTH to listOf("bridge"), Modality.GENTLE to emptyList<String>())
        assertFailsWith<IllegalArgumentException> { ExerciseCatalog("t", listOf(bridge, bridge), rest) }
        assertFailsWith<IllegalArgumentException> {
            ExerciseCatalog("t", listOf(bridge), mapOf(Modality.STRENGTH to listOf("missing"), Modality.GENTLE to emptyList()))
        }
        assertFailsWith<IllegalArgumentException> {
            ExerciseCatalog("t", listOf(bridge), mapOf(Modality.STRENGTH to emptyList(), Modality.GENTLE to listOf("bridge")))
        }
        assertFailsWith<IllegalArgumentException> { ExerciseCatalog("t", listOf(bridge), mapOf(Modality.STRENGTH to listOf("bridge"))) }
        assertFailsWith<IllegalArgumentException> { entry("bridge", Modality.STRENGTH, defaultSets = 4, maxSets = 3) }
        assertFailsWith<IllegalArgumentException> { entry("Bridge", Modality.STRENGTH) }
        assertFailsWith<IllegalArgumentException> { ExerciseDose(DoseKind.REPS, 0) }
    }
}
