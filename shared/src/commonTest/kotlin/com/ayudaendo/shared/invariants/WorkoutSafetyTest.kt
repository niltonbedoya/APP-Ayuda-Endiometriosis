package com.ayudaendo.shared.invariants

import com.ayudaendo.shared.model.Exercise
import com.ayudaendo.shared.model.LoadTag
import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.model.WorkoutPrescription
import com.ayudaendo.shared.workout.WorkoutGate
import kotlin.test.Test
import kotlin.test.assertEquals

/** SAF-3: rules-v1 §5. */
class WorkoutSafetyTest {
    private val squat = Exercise("Sentadilla", listOf(LoadTag.HEAVY_LOAD))
    private val plank = Exercise("Plancha", listOf(LoadTag.HIGH_INTRA_ABDOMINAL_PRESSURE))
    private val sprints = Exercise("Sprints", listOf(LoadTag.HIGH_INTENSITY))
    private val jumps = Exercise("Saltos", listOf(LoadTag.IMPACT))
    private val breathing = Exercise("Respiración", emptyList())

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
