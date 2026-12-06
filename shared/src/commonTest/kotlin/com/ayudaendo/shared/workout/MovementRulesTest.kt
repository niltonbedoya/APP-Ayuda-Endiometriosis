package com.ayudaendo.shared.workout

import com.ayudaendo.shared.gateway.GatewayFailure
import com.ayudaendo.shared.model.AgentArtifact
import com.ayudaendo.shared.model.AgentJson
import com.ayudaendo.shared.model.AgentResponse
import com.ayudaendo.shared.model.AgentSamples
import com.ayudaendo.shared.model.Exercise
import com.ayudaendo.shared.model.ExerciseCategory
import com.ayudaendo.shared.model.LoadTag
import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.model.WorkoutPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MovementRulesTest {
    private val catalog = ExerciseCatalog.DEFAULT

    private fun response(text: String): AgentResponse = AgentJson.json.decodeFromString(AgentResponse.serializer(), text)

    private val completed = response(AgentSamples.COMPLETED_WORKOUT) as AgentResponse.Completed

    private fun pick(id: String, sets: Int? = null, loadTags: List<LoadTag> = catalog.byId(id)?.loadTags.orEmpty()) =
        Exercise(exerciseId = id, name = "Modelo $id", loadTags = loadTags, sets = sets, movementNotes = "texto libre")

    private fun answer(modality: Modality, vararg exercises: Exercise) =
        completed.copy(result = AgentArtifact.Workout(WorkoutPlan(modality, exercises.toList())))

    @Test
    fun withoutACheckInTheDayIsRedGentleAndCannotBePersonalized() {
        assertEquals(TrafficLight.RED, MovementRules.status(null))
        assertEquals(Modality.GENTLE, MovementRules.modality(null))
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
        assertEquals(catalog.defaultSession(Modality.GENTLE).toSession(catalog), MovementRules.defaultSession(null, catalog))
        val strength = MovementRules.defaultSession(TrafficLight.GREEN, catalog)
        assertEquals(catalog.defaultSession(Modality.STRENGTH).toSession(catalog), strength)
        assertTrue(strength.all { it.modality == Modality.STRENGTH })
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
    fun aFallbackKeepsTheDefault() {
        assertEquals(
            WorkoutOutcome.Kept(PersonalizeNotice.KEPT_DEFAULT),
            WorkoutRules.outcome(response(AgentSamples.FALLBACK_PROVIDER_UNAVAILABLE), TrafficLight.RED, catalog),
        )
    }

    @Test
    fun anAnswerTheGateAcceptsIsPersonalizedWithCatalogValues() {
        val outcome = WorkoutRules.outcome(answer(Modality.GENTLE, pick("childs_pose", sets = 2)), TrafficLight.RED, catalog)

        assertEquals(WorkoutOutcome.Personalized(TrafficLight.RED, listOf(pick("childs_pose", sets = 2)).toSession(catalog)), outcome)
    }

    @Test
    fun anAnswerTheGateRejectsKeepsTheDefaultSession() {
        val forged = listOf(
            answer(Modality.STRENGTH, pick("glute_bridge")) to TrafficLight.RED,
            answer(Modality.GENTLE, pick("forearm_plank", loadTags = emptyList())) to TrafficLight.RED,
            answer(Modality.GENTLE, pick("burpee_jump")) to TrafficLight.RED,
            answer(Modality.GENTLE, pick("childs_pose"), pick("childs_pose")) to TrafficLight.RED,
            answer(Modality.GENTLE, pick("childs_pose", sets = 99)) to TrafficLight.RED,
            answer(Modality.GENTLE) to TrafficLight.RED,
            answer(Modality.GENTLE, pick("childs_pose")) to TrafficLight.GREEN,
        )
        forged.forEach { (response, status) ->
            assertEquals(WorkoutOutcome.Kept(PersonalizeNotice.KEPT_DEFAULT), WorkoutRules.outcome(response, status, catalog), response.toString())
        }
    }

    /** SAF-5 removed: no pregnancy data is collected, so a loaded strength answer on GREEN is personalized. */
    @Test
    fun aLoadedStrengthAnswerOnGreenIsPersonalized() {
        val loaded = answer(Modality.STRENGTH, pick("glute_bridge"), pick("forearm_plank"))
        assertTrue(WorkoutRules.outcome(loaded, TrafficLight.GREEN, catalog) is WorkoutOutcome.Personalized)
    }

    @Test
    fun onARedDayOrWithoutACheckInNoStrengthExerciseCanBeStartedFromACategory() {
        for (light in listOf<TrafficLight?>(TrafficLight.RED, null)) {
            catalog.exercises.forEach { assertEquals(it.modality == Modality.GENTLE, MovementRules.canStart(it, light), "$light ${it.id}") }
            assertFalse(MovementRules.canStart(ExerciseCategory.STRENGTH, light))
            assertEquals(CategoryFit.NOT_TODAY, MovementRules.categoryFit(ExerciseCategory.STRENGTH, light))
        }
    }

    @Test
    fun onYellowAndGreenEveryCategoryCanBeStarted() {
        for (light in listOf(TrafficLight.GREEN, TrafficLight.YELLOW)) {
            catalog.exercises.forEach { assertTrue(MovementRules.canStart(it, light), "$light ${it.id}") }
            ExerciseCategory.entries.forEach { assertTrue(MovementRules.canStart(it, light), "$light $it") }
        }
    }

    @Test
    fun theCategoryNotesFollowTheTrafficLight() {
        val relaxing = listOf(ExerciseCategory.RELAXATION, ExerciseCategory.BREATHING, ExerciseCategory.MEDITATION)
        relaxing.forEach { assertEquals(CategoryFit.SUGGESTED, MovementRules.categoryFit(it, TrafficLight.RED), "$it") }
        assertEquals(CategoryFit.FINE, MovementRules.categoryFit(ExerciseCategory.STRETCHING, TrafficLight.RED))
        assertEquals(CategoryFit.SUGGESTED, MovementRules.categoryFit(ExerciseCategory.STRETCHING, TrafficLight.YELLOW))
        assertEquals(CategoryFit.SUGGESTED, MovementRules.categoryFit(ExerciseCategory.PELVIC_FLOOR, TrafficLight.YELLOW))
        assertEquals(CategoryFit.SUGGESTED, MovementRules.categoryFit(ExerciseCategory.STRENGTH, TrafficLight.GREEN))
        assertEquals(CategoryFit.FINE, MovementRules.categoryFit(ExerciseCategory.MEDITATION, TrafficLight.GREEN))
    }
}
