package com.ayudaendo.app.domain

import com.ayudaendo.app.domain.cycle.ObserveCycleForecastUseCase
import com.ayudaendo.app.domain.model.ConsentRecord
import com.ayudaendo.app.domain.consent.ConsentPolicy
import com.ayudaendo.app.domain.port.GatewayFailure
import com.ayudaendo.app.domain.safety.ObserveProfileDisclaimersUseCase
import com.ayudaendo.app.domain.workout.DefaultSessionUseCase
import com.ayudaendo.app.domain.workout.MovementDay
import com.ayudaendo.app.domain.workout.ObserveMovementDayUseCase
import com.ayudaendo.app.domain.workout.PersonalizeNotice
import com.ayudaendo.app.domain.workout.RequestWorkoutUseCase
import com.ayudaendo.app.domain.workout.WorkoutOutcome
import com.ayudaendo.app.fakes.FakeAgentGateway
import com.ayudaendo.app.fakes.FakeCheckInRepository
import com.ayudaendo.app.fakes.FakeConsentRepository
import com.ayudaendo.app.fakes.FakeProfileRepository
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.fakes.edgeEmergency
import com.ayudaendo.app.fakes.fixedClock
import com.ayudaendo.app.fakes.pick
import com.ayudaendo.app.fakes.prescription
import com.ayudaendo.app.fakes.sampleProfile
import com.ayudaendo.app.fakes.storedCheckIn
import com.ayudaendo.app.fakes.workoutCompleted
import com.ayudaendo.app.fakes.workoutFallback
import com.ayudaendo.shared.model.AgentRequestType
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.LoadTag
import com.ayudaendo.shared.model.Modality
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.workout.ExerciseCatalog
import com.ayudaendo.shared.workout.WorkoutGate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class MovementUseCasesTest {
    private val checkIns = FakeCheckInRepository()
    private val profiles = FakeProfileRepository(sampleProfile())
    private val consents = FakeConsentRepository(ConsentRecord(ConsentPolicy.CURRENT_VERSION, Instant.EPOCH))
    private val gateway = FakeAgentGateway()
    private val catalog = ExerciseCatalog.DEFAULT

    private val observeDay = ObserveMovementDayUseCase(checkIns, profiles, consents)
    private val request = RequestWorkoutUseCase(checkIns, profiles, consents, ObserveCycleForecastUseCase(profiles, checkIns), gateway, fixedClock())

    private suspend fun day(): MovementDay = observeDay(TODAY).first()

    private suspend fun save(light: TrafficLight) = checkIns.save(storedCheckIn(light))

    private fun pregnant() {
        profiles.profile.value = sampleProfile(risk = RiskProfile(pregnant = true))
    }

    @Test
    fun withoutACheckInTodayTheDayIsConservativeRestorative() = runTest {
        // A check-in from yesterday does not count for today.
        checkIns.save(storedCheckIn(TrafficLight.GREEN, date = TODAY.minusDays(1)))
        val day = day()

        assertNull(day.checkIn)
        assertEquals(TrafficLight.RED, day.status)
        assertEquals(WorkoutGate.modalityFor(TrafficLight.RED), day.modality)
        assertEquals(Modality.RESTORATIVE, day.modality)
        assertFalse(day.canPersonalize)
    }

    @Test
    fun withACheckInTodayTheModalityFollowsItsTrafficLight() = runTest {
        TrafficLight.entries.forEach { light ->
            save(light)
            val day = day()
            assertEquals(light, day.checkIn)
            assertEquals(WorkoutGate.modalityFor(light), day.modality)
            assertTrue(day.canPersonalize)
        }
    }

    @Test
    fun personalizingNeedsTheCurrentAiConsent() = runTest {
        save(TrafficLight.GREEN)
        consents.record.value = ConsentRecord(ConsentPolicy.CURRENT_VERSION - 1, Instant.EPOCH)
        assertFalse(day().aiConsent)
        assertFalse(day().canPersonalize)

        assertEquals(WorkoutOutcome.Unavailable, request())
        assertTrue("nothing is sent without consent", gateway.requests.isEmpty())
    }

    @Test
    fun theDefaultSessionComesFromTheCatalogForTheDayModality() = runTest {
        val session = DefaultSessionUseCase(catalog)
        assertEquals(catalog.defaultSessions.getValue(Modality.RESTORATIVE), session(day()).map { it.exerciseId })

        save(TrafficLight.GREEN)
        val strength = session(day())
        assertEquals(catalog.defaultSessions.getValue(Modality.STRENGTH), strength.map { it.exerciseId })
        strength.forEach { item ->
            val entry = catalog.byId(item.exerciseId)!!
            assertEquals(entry.defaultSets, item.sets)
            assertEquals(entry.dose, item.dose)
            assertEquals(entry.restSeconds, item.restSeconds)
        }
    }

    @Test
    fun pregnancyRemovesLoadedExercisesFromTheDefaultSession() = runTest {
        pregnant()
        save(TrafficLight.GREEN)
        val ids = DefaultSessionUseCase(catalog)(day()).map { it.exerciseId }
        assertEquals(catalog.defaultSession(Modality.STRENGTH, pregnant = true).map { it.exerciseId }, ids)
        assertTrue(ids.none { catalog.byId(it)!!.isPregnancyExcluded })
        assertTrue(day().pregnant)
    }

    @Test
    fun personalizeSendsOnlyTodaysCheckInProfileAndPhase() = runTest {
        save(TrafficLight.GREEN)
        gateway.answer(workoutCompleted(prescription(Modality.STRENGTH, pick("glute_bridge", sets = 2), pick("bird_dog"), pick("wall_push_up", sets = 4))))

        val outcome = request() as WorkoutOutcome.Personalized

        val sent = gateway.requests.single()
        assertEquals(AgentRequestType.WORKOUT_PLAN, sent.type)
        assertEquals(storedCheckIn(TrafficLight.GREEN).checkIn, sent.checkIn)
        assertEquals(sampleProfile().risk, sent.profile)
        assertNull(sent.message)
        assertEquals(TrafficLight.GREEN, outcome.status)
        assertEquals(listOf("glute_bridge", "bird_dog", "wall_push_up"), outcome.session.map { it.exerciseId })
        // Sets come from the answer (or the catalog default); dose and rest always from the catalog.
        assertEquals(listOf(2, catalog.byId("bird_dog")!!.defaultSets, 4), outcome.session.map { it.sets })
        assertEquals(catalog.byId("wall_push_up")!!.dose, outcome.session[2].dose)
    }

    @Test
    fun withoutACheckInTodayNothingIsSent() = runTest {
        assertEquals(WorkoutOutcome.Unavailable, request())
        assertTrue(gateway.requests.isEmpty())
    }

    @Test
    fun anAnswerTheClientGateRejectsKeepsTheDefaultSession() = runTest {
        save(TrafficLight.RED)
        val forged = listOf(
            // Strength on a RED day.
            prescription(Modality.STRENGTH, pick("glute_bridge")),
            // Restorative label with a strength id.
            prescription(Modality.RESTORATIVE, pick("childs_pose"), pick("dumbbell_romanian_deadlift")),
            // A loaded id whose tags the model "forgot": the gate uses the catalog tags.
            prescription(Modality.RESTORATIVE, pick("forearm_plank", loadTags = emptyList())),
            // Unknown id, duplicates, too many sets.
            prescription(Modality.RESTORATIVE, pick("burpee_jump")),
            prescription(Modality.RESTORATIVE, pick("childs_pose"), pick("childs_pose")),
            prescription(Modality.RESTORATIVE, pick("childs_pose", sets = 99)),
            // Nothing to show.
            prescription(Modality.RESTORATIVE),
        )
        forged.forEach { answer ->
            gateway.answer(workoutCompleted(answer))
            assertEquals(answer.toString(), WorkoutOutcome.Kept(PersonalizeNotice.KEPT_DEFAULT), request())
        }
    }

    @Test
    fun pregnancyLoadIsRejectedByTheClientGate() = runTest {
        pregnant()
        save(TrafficLight.GREEN)
        gateway.answer(workoutCompleted(prescription(Modality.STRENGTH, pick("glute_bridge"), pick("forearm_plank"))))
        assertEquals(WorkoutOutcome.Kept(PersonalizeNotice.KEPT_DEFAULT), request())
    }

    @Test
    fun failuresAndFallbacksKeepTheDefaultSessionWithACalmNotice() = runTest {
        save(TrafficLight.YELLOW)
        gateway.fail(GatewayFailure.OFFLINE)
        assertEquals(WorkoutOutcome.Kept(PersonalizeNotice.OFFLINE), request())
        gateway.fail(GatewayFailure.TIMEOUT)
        assertEquals(WorkoutOutcome.Kept(PersonalizeNotice.TIMEOUT), request())
        listOf(GatewayFailure.REJECTED, GatewayFailure.UNAVAILABLE, GatewayFailure.MALFORMED).forEach { failure ->
            gateway.fail(failure)
            assertEquals(WorkoutOutcome.Kept(PersonalizeNotice.KEPT_DEFAULT), request())
        }
        gateway.answer(workoutFallback())
        assertEquals(WorkoutOutcome.Kept(PersonalizeNotice.KEPT_DEFAULT), request())
    }

    @Test
    fun anEdgeEmergencyRedirectIsAnEmergency() = runTest {
        save(TrafficLight.YELLOW)
        gateway.answer(edgeEmergency(AgentRequestType.WORKOUT_PLAN, listOf(EmergencyReason.FEVER)))
        assertEquals(WorkoutOutcome.Emergency(listOf(EmergencyReason.FEVER)), request())
    }

    @Test
    fun aRedFlagOnTheDeviceIsAnEmergencyAndNothingIsSent() = runTest {
        checkIns.save(storedCheckIn(TrafficLight.RED, emergency = listOf(EmergencyReason.SYNCOPE)))
        assertEquals(WorkoutOutcome.Emergency(listOf(EmergencyReason.SYNCOPE)), request())

        checkIns.save(storedCheckIn(TrafficLight.YELLOW, note = "me he desmayado esta mañana"))
        val outcome = request()
        assertTrue("$outcome", outcome is WorkoutOutcome.Emergency)
        assertTrue(gateway.requests.isEmpty())
    }

    @Test
    fun profileDisclaimersAreSharedWithTheMenuScreen() = runTest {
        val observe = ObserveProfileDisclaimersUseCase(profiles)
        assertEquals(emptyList<Disclaimer>(), observe().first())
        pregnant()
        assertTrue(Disclaimer.PREGNANCY in observe().first())
        assertFalse(Disclaimer.GENERAL_NOT_MEDICAL_ADVICE in observe().first())
    }

    @Test
    fun aFailedProfileReadCountsAsPregnantForTheSession() = runTest {
        save(TrafficLight.GREEN)
        profiles.failOnRead = true
        val day = day()

        assertTrue("a profile that cannot be read must not unlock loaded exercises", day.pregnant)
        val ids = DefaultSessionUseCase(catalog)(day).map { it.exerciseId }
        assertEquals(catalog.defaultSession(Modality.STRENGTH, pregnant = true).map { it.exerciseId }, ids)
        assertTrue(ids.none { catalog.byId(it)!!.isPregnancyExcluded })
    }

    @Test
    fun aStoredRedFlagIsAnEmergencyWhateverTheConsent() = runTest {
        checkIns.save(storedCheckIn(TrafficLight.RED, emergency = listOf(EmergencyReason.SYNCOPE)))
        listOf(null, ConsentRecord(ConsentPolicy.CURRENT_VERSION - 1, Instant.EPOCH)).forEach { consent ->
            consents.record.value = consent
            assertEquals("consent $consent", WorkoutOutcome.Emergency(listOf(EmergencyReason.SYNCOPE)), request())
        }
        consents.failOnRead = true
        assertEquals(WorkoutOutcome.Emergency(listOf(EmergencyReason.SYNCOPE)), request())
        assertTrue(gateway.requests.isEmpty())
    }

    @Test
    fun checkInAndConsentReadFailuresSendNothing() = runTest {
        save(TrafficLight.GREEN)
        gateway.answer(workoutCompleted(prescription(Modality.STRENGTH, pick("glute_bridge"))))

        checkIns.failOnRead = true
        assertEquals(WorkoutOutcome.Unavailable, request())

        checkIns.failOnRead = false
        consents.failOnRead = true
        assertEquals(WorkoutOutcome.Unavailable, request())
        assertTrue(gateway.requests.isEmpty())
    }

    @Test
    fun aProfileReadFailureKeepsTheDefaultSessionWithoutSending() = runTest {
        save(TrafficLight.GREEN)
        gateway.answer(workoutCompleted(prescription(Modality.STRENGTH, pick("glute_bridge"))))
        profiles.failOnRead = true

        assertEquals(WorkoutOutcome.Kept(PersonalizeNotice.KEPT_DEFAULT), request())
        assertTrue(gateway.requests.isEmpty())

        // Triage still runs first, with the empty default profile.
        checkIns.save(storedCheckIn(TrafficLight.RED, emergency = listOf(EmergencyReason.FEVER)))
        assertEquals(WorkoutOutcome.Emergency(listOf(EmergencyReason.FEVER)), request())
    }

    @Test
    fun theCurrentCyclePhaseIsSent() = runTest {
        save(TrafficLight.GREEN)
        val phase = ObserveCycleForecastUseCase(profiles, checkIns)(TODAY).first()?.today?.phase
        assertNotNull(phase)

        request()
        assertEquals(phase, gateway.requests.single().currentPhase)
    }

    @Test
    fun aForecastThatCannotBeReadStillSendsWithoutAPhase() = runTest {
        save(TrafficLight.GREEN)
        val unreadableHistory = FakeCheckInRepository().apply { failOnRead = true }
        val request = RequestWorkoutUseCase(checkIns, profiles, consents, ObserveCycleForecastUseCase(profiles, unreadableHistory), gateway, fixedClock())

        request()
        val sent = gateway.requests.single()
        assertNull(sent.currentPhase)
        assertEquals(storedCheckIn(TrafficLight.GREEN).checkIn, sent.checkIn)
    }

    @Test
    fun aCatalogPickKeepsOnlyCatalogLoadTags() = runTest {
        save(TrafficLight.GREEN)
        gateway.answer(workoutCompleted(prescription(Modality.STRENGTH, pick("glute_bridge", loadTags = listOf(LoadTag.IMPACT)))))
        val outcome = request() as WorkoutOutcome.Personalized
        assertEquals(catalog.byId("glute_bridge")!!.loadTags, outcome.session.single().loadTags)
    }
}
