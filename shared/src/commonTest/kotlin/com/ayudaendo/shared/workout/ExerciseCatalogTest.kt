package com.ayudaendo.shared.workout

import com.ayudaendo.shared.model.Exercise
import com.ayudaendo.shared.model.LoadTag
import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.model.WorkoutPrescription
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
        id = id, modality = modality, loadTags = loadTags, target = "t", summary = "s",
        dose = ExerciseDose(DoseKind.TIME, 30), defaultSets = defaultSets, maxSets = maxSets, restSeconds = 15,
        videoRef = "catalog/$id",
    )

    @Test
    fun holdsNineExercisesPerModality() {
        assertEquals(9, catalog.exercises.count { it.modality == Modality.RESTORATIVE })
        assertEquals(9, catalog.exercises.count { it.modality == Modality.STRENGTH })
        assertEquals(catalog.exercises.size, catalog.exercises.map { it.id }.toSet().size)
    }

    @Test
    fun looksUpEntriesById() {
        assertEquals(Modality.STRENGTH, catalog.byId("forearm_plank")?.modality)
        assertNull(catalog.byId("burpees"))
    }

    @Test
    fun pregnancyExcludesHeavyLoadAndAbdominalHyperpressureOnly() {
        assertEquals(setOf(LoadTag.HEAVY_LOAD, LoadTag.HIGH_INTRA_ABDOMINAL_PRESSURE), ExerciseCatalog.PREGNANCY_EXCLUDED_LOAD_TAGS)
        assertEquals(
            listOf("forearm_plank", "dumbbell_romanian_deadlift"),
            catalog.exercises.filter { it.isPregnancyExcluded }.map { it.id },
        )
        assertTrue(!entry("x_impact", Modality.STRENGTH, listOf(LoadTag.IMPACT)).isPregnancyExcluded)
    }

    @Test
    fun theDefaultSessionFollowsTheCatalogOrderWithDefaultSetsAndCatalogValues() {
        val session = catalog.defaultSession(Modality.RESTORATIVE, pregnant = false)
        assertEquals(
            listOf("diaphragmatic_breathing", "pelvic_floor_relaxation", "supine_knee_rock", "childs_pose", "supported_butterfly"),
            session.map { it.exerciseId },
        )
        assertEquals(
            Exercise(
                exerciseId = "childs_pose",
                name = "childs_pose",
                loadTags = emptyList(),
                biomechanicalTarget = "lumbopelvic decompression",
                sets = 2,
                videoRef = "catalog/childs_pose",
            ),
            session[3],
        )
        assertEquals(
            listOf("glute_bridge", "bird_dog", "side_lying_clam", "dead_bug", "bodyweight_squat", "band_row"),
            catalog.defaultSession(Modality.STRENGTH, pregnant = true).map { it.exerciseId },
        )
    }

    @Test
    fun theDefaultSessionDropsPregnancyExcludedIds() {
        val custom = ExerciseCatalog(
            version = "test",
            exercises = listOf(
                entry("bridge", Modality.STRENGTH),
                entry("plank", Modality.STRENGTH, listOf(LoadTag.HIGH_INTRA_ABDOMINAL_PRESSURE)),
                entry("deadlift", Modality.STRENGTH, listOf(LoadTag.HEAVY_LOAD)),
                entry("jumps", Modality.STRENGTH, listOf(LoadTag.IMPACT)),
            ),
            defaultSessions = mapOf(Modality.STRENGTH to listOf("plank", "bridge", "deadlift", "jumps"), Modality.RESTORATIVE to emptyList()),
        )
        assertEquals(listOf("plank", "bridge", "deadlift", "jumps"), custom.defaultSession(Modality.STRENGTH, pregnant = false).map { it.exerciseId })
        assertEquals(listOf("bridge", "jumps"), custom.defaultSession(Modality.STRENGTH, pregnant = true).map { it.exerciseId })
        assertEquals(emptyList(), custom.defaultSession(Modality.RESTORATIVE, pregnant = false))
    }

    @Test
    fun everyDefaultSessionPassesTheCatalogGateForItsStatus() {
        for (pregnant in listOf(false, true)) {
            val restorative = WorkoutPrescription(Modality.RESTORATIVE, catalog.defaultSession(Modality.RESTORATIVE, pregnant))
            assertEquals(emptyList(), WorkoutGate.evaluate(restorative, TrafficLight.RED, pregnant, catalog).violations)
            val strength = WorkoutPrescription(Modality.STRENGTH, catalog.defaultSession(Modality.STRENGTH, pregnant))
            for (status in listOf(TrafficLight.GREEN, TrafficLight.YELLOW)) {
                assertEquals(emptyList(), WorkoutGate.evaluate(strength, status, pregnant, catalog).violations, "$status pregnant=$pregnant")
            }
        }
    }

    @Test
    fun theGateNormalizesTheDefaultSessionToItself() {
        val session = WorkoutPrescription(Modality.STRENGTH, catalog.defaultSession(Modality.STRENGTH, pregnant = false))
        assertEquals(session, WorkoutGate.evaluate(session, TrafficLight.GREEN, pregnant = false, catalog = catalog).normalized)
    }

    @Test
    fun rejectsAnInconsistentCatalog() {
        val bridge = entry("bridge", Modality.STRENGTH)
        val rest = mapOf(Modality.STRENGTH to listOf("bridge"), Modality.RESTORATIVE to emptyList<String>())
        assertFailsWith<IllegalArgumentException> { ExerciseCatalog("t", listOf(bridge, bridge), rest) }
        assertFailsWith<IllegalArgumentException> {
            ExerciseCatalog("t", listOf(bridge), mapOf(Modality.STRENGTH to listOf("missing"), Modality.RESTORATIVE to emptyList()))
        }
        assertFailsWith<IllegalArgumentException> {
            ExerciseCatalog("t", listOf(bridge), mapOf(Modality.STRENGTH to emptyList(), Modality.RESTORATIVE to listOf("bridge")))
        }
        assertFailsWith<IllegalArgumentException> { ExerciseCatalog("t", listOf(bridge), mapOf(Modality.STRENGTH to listOf("bridge"))) }
        assertFailsWith<IllegalArgumentException> { entry("bridge", Modality.STRENGTH, defaultSets = 4, maxSets = 3) }
        assertFailsWith<IllegalArgumentException> { entry("Bridge", Modality.STRENGTH) }
        assertFailsWith<IllegalArgumentException> { ExerciseDose(DoseKind.REPS, 0) }
    }
}
