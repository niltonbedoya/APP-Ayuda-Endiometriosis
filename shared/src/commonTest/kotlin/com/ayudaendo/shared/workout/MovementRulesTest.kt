package com.ayudaendo.shared.workout

import com.ayudaendo.shared.gateway.GatewayFailure
import com.ayudaendo.shared.model.AgentArtifact
import com.ayudaendo.shared.model.AgentJson
import com.ayudaendo.shared.model.AgentResponse
import com.ayudaendo.shared.model.AgentSamples
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.Exercise
import com.ayudaendo.shared.model.LoadTag
import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.model.WorkoutPrescription
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MovementRulesTest {
    private val catalog = ExerciseCatalog.DEFAULT

    private fun response(text: String): AgentResponse = AgentJson.json.decodeFromString(AgentResponse.serializer(), text)

    private val completed = response(AgentSamples.COMPLETED_WORKOUT) as AgentResponse.Completed

    private fun pick(id: String, sets: Int? = null, loadTags: List<LoadTag> = catalog.byId(id)?.loadTags.orEmpty()) =
        Exercise(exerciseId = id, name = "Modelo $id", loadTags = loadTags, sets = sets, safetyNotes = "texto libre")

    private fun answer(modality: Modality, vararg exercises: Exercise) =
        completed.copy(result = AgentArtifact.Workout(WorkoutPrescription(modality, exercises.toList())))

    @Test
    fun withoutACheckInTheDayIsRedRestorativeAndCannotBePersonalized() {
        assertEquals(TrafficLight.RED, MovementRules.status(null))
        assertEquals(Modality.RESTORATIVE, MovementRules.modality(null))
        assertFalse(MovementRules.canPersonalize(checkIn = null, aiConsent = true))
    }

    @Test
    fun withACheckInTheModalityFollowsTheSharedGate() {
        TrafficLight.entries.forEach { light ->
            assertEquals(light, MovementRules.status(light))
            assertEquals(WorkoutGate.modalityFor(light), MovementRules.modality(light))
        }
    }

    @Test
    fun personalizingNeedsACheckInAndTheCurrentConsent() {
        assertFalse(MovementRules.canPersonalize(TrafficLight.GREEN, aiConsent = false))
        assertTrue(MovementRules.canPersonalize(TrafficLight.GREEN, aiConsent = true))
    }

    @Test
    fun aSessionKeepsOnlyCatalogDataAndDropsUnknownIds() {
        val session = listOf(pick("childs_pose", sets = 3), pick("burpee_jump"), pick("bird_dog")).toSession(catalog)

        val childsPose = catalog.byId("childs_pose")!!
        val birdDog = catalog.byId("bird_dog")!!
        assertEquals(
            listOf(
                SessionExercise("childs_pose", 3, childsPose.dose, childsPose.restSeconds, childsPose.modality, childsPose.loadTags),
                SessionExercise("bird_dog", birdDog.defaultSets, birdDog.dose, birdDog.restSeconds, birdDog.modality, birdDog.loadTags),
            ),
            session,
        )
        assertEquals(TimerPlan("childs_pose", 3, childsPose.dose.kind, childsPose.dose.amount, childsPose.restSeconds), session[0].timerPlan)
    }

    @Test
    fun theDefaultSessionComesFromTheCatalog() {
        assertEquals(catalog.defaultSession(Modality.RESTORATIVE, false).toSession(catalog), MovementRules.defaultSession(null, pregnant = false, catalog))
        val pregnantStrength = MovementRules.defaultSession(TrafficLight.GREEN, pregnant = true, catalog)
        assertTrue(pregnantStrength.none { catalog.byId(it.exerciseId)!!.isPregnancyExcluded })
        assertTrue(pregnantStrength.all { it.modality == Modality.STRENGTH })
    }

    @Test
    fun transportFailuresMapToACalmNotice() {
        assertEquals(PersonalizeNotice.OFFLINE, WorkoutRules.notice(GatewayFailure.OFFLINE))
        assertEquals(PersonalizeNotice.TIMEOUT, WorkoutRules.notice(GatewayFailure.TIMEOUT))
        listOf(GatewayFailure.REJECTED, GatewayFailure.UNAVAILABLE, GatewayFailure.MALFORMED).forEach {
            assertEquals(PersonalizeNotice.KEPT_DEFAULT, WorkoutRules.notice(it))
        }
    }

    @Test
    fun anEdgeEmergencyIsAnEmergencyAndAFallbackKeepsTheDefault() {
        assertEquals(WorkoutOutcome.Emergency(listOf(EmergencyReason.FEVER)), WorkoutRules.outcome(response(AgentSamples.EMERGENCY_RESPONSE), TrafficLight.RED, false, catalog))
        assertEquals(
            WorkoutOutcome.Kept(PersonalizeNotice.KEPT_DEFAULT),
            WorkoutRules.outcome(response(AgentSamples.FALLBACK_PROVIDER_UNAVAILABLE), TrafficLight.RED, false, catalog),
        )
    }

    @Test
    fun anAnswerTheGateAcceptsIsPersonalizedWithCatalogValues() {
        val outcome = WorkoutRules.outcome(answer(Modality.RESTORATIVE, pick("childs_pose", sets = 2)), TrafficLight.RED, pregnant = false, catalog)

        assertEquals(WorkoutOutcome.Personalized(TrafficLight.RED, listOf(pick("childs_pose", sets = 2)).toSession(catalog)), outcome)
    }

    @Test
    fun anAnswerTheGateRejectsKeepsTheDefaultSession() {
        val forged = listOf(
            answer(Modality.STRENGTH, pick("glute_bridge")) to TrafficLight.RED,
            answer(Modality.RESTORATIVE, pick("forearm_plank", loadTags = emptyList())) to TrafficLight.RED,
            answer(Modality.RESTORATIVE, pick("burpee_jump")) to TrafficLight.RED,
            answer(Modality.RESTORATIVE, pick("childs_pose"), pick("childs_pose")) to TrafficLight.RED,
            answer(Modality.RESTORATIVE, pick("childs_pose", sets = 99)) to TrafficLight.RED,
            answer(Modality.RESTORATIVE) to TrafficLight.RED,
            answer(Modality.RESTORATIVE, pick("childs_pose")) to TrafficLight.GREEN,
        )
        forged.forEach { (response, status) ->
            assertEquals(WorkoutOutcome.Kept(PersonalizeNotice.KEPT_DEFAULT), WorkoutRules.outcome(response, status, pregnant = false, catalog), response.toString())
        }
    }

    @Test
    fun pregnancyLoadIsRejected() {
        val loaded = answer(Modality.STRENGTH, pick("glute_bridge"), pick("forearm_plank"))
        assertEquals(WorkoutOutcome.Kept(PersonalizeNotice.KEPT_DEFAULT), WorkoutRules.outcome(loaded, TrafficLight.GREEN, pregnant = true, catalog))
        assertTrue(WorkoutRules.outcome(loaded, TrafficLight.GREEN, pregnant = false, catalog) is WorkoutOutcome.Personalized)
    }
}
