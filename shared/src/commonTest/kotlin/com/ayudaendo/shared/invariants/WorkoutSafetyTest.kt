package com.ayudaendo.shared.invariants

import com.ayudaendo.shared.model.Exercise
import com.ayudaendo.shared.model.LoadTag
import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.model.WorkoutPrescription
import com.ayudaendo.shared.workout.ExerciseCatalog
import com.ayudaendo.shared.workout.WorkoutGate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** SAF-3: rules-v1 §5, and the Phase 6 catalog gate (P6-S3, P6-S6). */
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
     * P6-S6 exit: on RED, a prescription the catalog gate accepts holds only unloaded RESTORATIVE catalog
     * exercises, whatever modality label or load tags the model sent. Candidates are every subset of each default
     * session the builder produces, each catalog entry alone, and each with forged empty load tags.
     */
    @Test
    fun redNeverYieldsStrengthOrLoadedExercisesThroughTheCatalogGate() {
        val sessions = Modality.entries.flatMap { modality -> listOf(false, true).map { catalog.defaultSession(modality, it) } }
        val singles = catalog.exercises.map { entry -> listOf(Exercise(entry.id, entry.id, entry.loadTags, sets = entry.defaultSets)) }
        val forged = catalog.exercises.map { entry -> listOf(Exercise(entry.id, entry.id, emptyList(), videoRef = "forged")) }
        val candidates = sessions.flatMap(::subsets).filter { it.isNotEmpty() } + singles + forged
        var accepted = 0
        for (exercises in candidates) {
            for (label in Modality.entries) {
                for (pregnant in listOf(false, true)) {
                    val result = WorkoutGate.evaluate(WorkoutPrescription(label, exercises), TrafficLight.RED, pregnant, catalog)
                    val entries = exercises.map { catalog.byId(it.exerciseId) }
                    val safe = label == Modality.RESTORATIVE &&
                        entries.all { it != null && it.modality == Modality.RESTORATIVE && it.loadTags.isEmpty() }
                    if (result.violations.isEmpty()) {
                        accepted++
                        assertTrue(safe, "RED accepted $label $exercises")
                        assertTrue(result.normalized.exercises.all { it.loadTags.isEmpty() }, "RED accepted loaded $exercises")
                    } else {
                        assertTrue(!safe, "RED rejected a safe restorative plan $exercises: ${result.violations}")
                    }
                }
            }
        }
        assertTrue(accepted > 0, "no RED candidate was accepted")
    }

    @Test
    fun theRedDefaultSessionIsAcceptedWhenPregnantOrNot() {
        for (pregnant in listOf(false, true)) {
            val session = WorkoutPrescription(Modality.RESTORATIVE, catalog.defaultSession(Modality.RESTORATIVE, pregnant))
            assertEquals(emptyList(), WorkoutGate.evaluate(session, TrafficLight.RED, pregnant, catalog).violations)
        }
    }

    @Test
    fun modalityFollowsTheTrafficLight() {
        assertEquals(Modality.RESTORATIVE, WorkoutGate.modalityFor(TrafficLight.RED))
        assertEquals(Modality.STRENGTH, WorkoutGate.modalityFor(TrafficLight.YELLOW))
        assertEquals(Modality.STRENGTH, WorkoutGate.modalityFor(TrafficLight.GREEN))
    }

    @Test
    fun unloadedRestorativePlanOnRedIsAllowed() {
        assertEquals(
            emptyList(),
            WorkoutGate.violations(WorkoutPrescription(Modality.RESTORATIVE, listOf(breathing)), TrafficLight.RED),
        )
    }

    @Test
    fun strengthModalityOnRedIsRejectedEvenWithoutLoad() {
        assertEquals(
            listOf("STRENGTH_ON_RED"),
            WorkoutGate.violations(WorkoutPrescription(Modality.STRENGTH, listOf(breathing)), TrafficLight.RED),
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
                WorkoutPrescription(Modality.RESTORATIVE, listOf(squat, plank, sprints, jumps, breathing)),
                TrafficLight.RED,
            ),
        )
    }

    @Test
    fun violationsAreSortedAndUnique() {
        assertEquals(
            listOf("FORBIDDEN_LOAD_ON_RED:Sentadilla", "STRENGTH_ON_RED"),
            WorkoutGate.violations(WorkoutPrescription(Modality.STRENGTH, listOf(squat, squat)), TrafficLight.RED),
        )
    }

    @Test
    fun loadedStrengthOnYellowOrGreenIsAllowed() {
        val plan = WorkoutPrescription(Modality.STRENGTH, listOf(squat, plank, sprints, jumps))
        assertEquals(emptyList(), WorkoutGate.violations(plan, TrafficLight.YELLOW))
        assertEquals(emptyList(), WorkoutGate.violations(plan, TrafficLight.GREEN))
    }
}
