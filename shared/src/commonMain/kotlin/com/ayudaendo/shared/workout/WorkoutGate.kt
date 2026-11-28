package com.ayudaendo.shared.workout

import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.model.WorkoutPrescription
import com.ayudaendo.shared.text.sortedUniqueBy

/** Workout safety gate (rules-v1 §5, SAF-3). */
object WorkoutGate {
    const val STRENGTH_ON_RED: String = "STRENGTH_ON_RED"
    const val FORBIDDEN_LOAD_ON_RED_PREFIX: String = "FORBIDDEN_LOAD_ON_RED:"

    fun modalityFor(status: TrafficLight): Modality = when (status) {
        TrafficLight.RED -> Modality.RESTORATIVE
        TrafficLight.YELLOW, TrafficLight.GREEN -> Modality.STRENGTH
    }

    /** Sorted unique violation codes; an empty list means the prescription is allowed. */
    fun violations(prescription: WorkoutPrescription, status: TrafficLight): List<String> {
        if (status != TrafficLight.RED) return emptyList()
        val codes = buildList {
            if (prescription.modality == Modality.STRENGTH) add(STRENGTH_ON_RED)
            prescription.exercises
                .filter { it.loadTags.isNotEmpty() }
                .forEach { add(FORBIDDEN_LOAD_ON_RED_PREFIX + it.name) }
        }
        return codes.sortedUniqueBy { it }
    }
}
