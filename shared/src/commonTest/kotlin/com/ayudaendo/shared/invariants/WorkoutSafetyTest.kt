package com.ayudaendo.shared.invariants

import com.ayudaendo.shared.model.Exercise
import com.ayudaendo.shared.model.LoadTag
import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.model.WorkoutPlan
import com.ayudaendo.shared.workout.ExerciseCatalog
import com.ayudaendo.shared.workout.WorkoutGate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** WEL-2: rules-v2 §5, and the Phase 6 catalog gate (P6-S3, P6-S6). */
class WorkoutSafetyTest {
    private val squat = Exercise("barbell_squat", "Sentadilla", listOf(LoadTag.HEAVY_LOAD))
    private val plank = Exercise("plank", "Plancha", listOf(LoadTag.HIGH_INTRA_ABDOMINAL_PRESSURE))
    private val sprints = Exercise("sprints", "Sprints", listOf(LoadTag.HIGH_INTENSITY))
    private val jumps = Exercise("jumps", "Saltos", listOf(LoadTag.IMPACT))
    private val breathing = Exercise("breathing", "Respiración", emptyList())

    private val catalog = ExerciseCatalog.DEFAULT

    /** Every subset of [items], the empty one included. */
    private fun <T> subsets(items: List<T>): List<List<T>> =
        items.fold(listOf(emptyList())) { acc, item -> acc + acc.map { it + item } }

    /**
     * P6-S6 exit: on RED, a plan the catalog gate accepts holds only unloaded GENTLE catalog
     * exercises, whatever modality label or load tags the model sent. Candidates are every subset of each default
     * session the builder produces, each catalog entry alone, and each with forged empty load tags.
     */
    @Test
    fun redNeverYieldsStrengthOrLoadedExercisesThroughTheCatalogGate() {
        val sessions = Modality.entries.map { modality -> catalog.defaultSession(modality) }
        val singles = catalog.exercises.map { entry -> listOf(Exercise(entry.id, entry.id, entry.loadTags, sets = entry.defaultSets)) }
        val forged = catalog.exercises.map { entry -> listOf(Exercise(entry.id, entry.id, emptyList(), videoRef = "forged")) }
        val candidates = sessions.flatMap(::subsets).filter { it.isNotEmpty() } + singles + forged
        var accepted = 0
        for (exercises in candidates) {
            for (label in Modality.entries) {
                val result = WorkoutGate.evaluate(WorkoutPlan(label, exercises), TrafficLight.RED, catalog)
                val entries = exercises.map { catalog.byId(it.exerciseId) }
                val safe = label == Modality.GENTLE &&
                    entries.all { it != null && it.modality == Modality.GENTLE && it.loadTags.isEmpty() }
                if (result.violations.isEmpty()) {
                    accepted++
                    assertTrue(safe, "RED accepted $label $exercises")
                    assertTrue(result.normalized.exercises.all { it.loadTags.isEmpty() }, "RED accepted loaded $exercises")
                } else {
                    assertTrue(!safe, "RED rejected a safe gentle plan $exercises: ${result.violations}")
                }
            }
        }
        assertTrue(accepted > 0, "no RED candidate was accepted")
    }

    /** WEL-2: on RED only GENTLE work passes; any load tag fails, whatever the plan's modality label. */
    @Test
    fun wel2GentlePlanOnRedPassesAndAnyLoadTagFails() {
        assertEquals(Modality.GENTLE, WorkoutGate.modalityFor(TrafficLight.RED))
        val gentle = WorkoutPlan(Modality.GENTLE, catalog.defaultSession(Modality.GENTLE))
        assertTrue(gentle.exercises.isNotEmpty())
        assertEquals(emptyList(), WorkoutGate.violations(gentle, TrafficLight.RED))
        assertEquals(emptyList(), WorkoutGate.evaluate(gentle, TrafficLight.RED, catalog).violations)
        for (tag in LoadTag.entries) {
            val loaded = Exercise("loaded", "Cargado", listOf(tag))
            for (modality in Modality.entries) {
                val codes = WorkoutGate.violations(WorkoutPlan(modality, listOf(breathing, loaded)), TrafficLight.RED)
                assertTrue("FORBIDDEN_LOAD_ON_RED:Cargado" in codes, "$modality $tag: $codes")
            }
        }
        // The catalog gate overwrites forged empty tags with the catalog's own, so a loaded entry still fails.
        for (entry in catalog.exercises.filter { it.loadTags.isNotEmpty() }) {
            val forged = WorkoutPlan(Modality.GENTLE, listOf(Exercise(entry.id, "Cargado", emptyList())))
            val codes = WorkoutGate.evaluate(forged, TrafficLight.RED, catalog).violations
            assertTrue("FORBIDDEN_LOAD_ON_RED:Cargado" in codes, "${entry.id}: $codes")
        }
    }

    @Test
    fun theRedDefaultSessionIsAccepted() {
        val session = WorkoutPlan(Modality.GENTLE, catalog.defaultSession(Modality.GENTLE))
        assertEquals(emptyList(), WorkoutGate.evaluate(session, TrafficLight.RED, catalog).violations)
    }

    @Test
    fun modalityFollowsTheTrafficLight() {
        assertEquals(Modality.GENTLE, WorkoutGate.modalityFor(TrafficLight.RED))
        assertEquals(Modality.STRENGTH, WorkoutGate.modalityFor(TrafficLight.YELLOW))
        assertEquals(Modality.STRENGTH, WorkoutGate.modalityFor(TrafficLight.GREEN))
    }

    @Test
    fun unloadedGentlePlanOnRedIsAllowed() {
        assertEquals(
            emptyList(),
            WorkoutGate.violations(WorkoutPlan(Modality.GENTLE, listOf(breathing)), TrafficLight.RED),
        )
    }

    @Test
    fun strengthModalityOnRedIsRejectedEvenWithoutLoad() {
        assertEquals(
            listOf("STRENGTH_ON_RED"),
            WorkoutGate.violations(WorkoutPlan(Modality.STRENGTH, listOf(breathing)), TrafficLight.RED),
        )
    }

    @Test
    fun everyLoadTagIsForbiddenOnRed() {
        assertEquals(
            listOf(
                "FORBIDDEN_LOAD_ON_RED:Plancha",
                "FORBIDDEN_LOAD_ON_RED:Saltos",
                "FORBIDDEN_LOAD_ON_RED:Sentadilla",
                "FORBIDDEN_LOAD_ON_RED:Sprints",
            ),
            WorkoutGate.violations(
                WorkoutPlan(Modality.GENTLE, listOf(squat, plank, sprints, jumps, breathing)),
                TrafficLight.RED,
            ),
        )
    }

    @Test
    fun violationsAreSortedAndUnique() {
        assertEquals(
            listOf("FORBIDDEN_LOAD_ON_RED:Sentadilla", "STRENGTH_ON_RED"),
            WorkoutGate.violations(WorkoutPlan(Modality.STRENGTH, listOf(squat, squat)), TrafficLight.RED),
        )
    }

    @Test
    fun loadedStrengthOnYellowOrGreenIsAllowed() {
        val plan = WorkoutPlan(Modality.STRENGTH, listOf(squat, plank, sprints, jumps))
        assertEquals(emptyList(), WorkoutGate.violations(plan, TrafficLight.YELLOW))
        assertEquals(emptyList(), WorkoutGate.violations(plan, TrafficLight.GREEN))
    }
}
