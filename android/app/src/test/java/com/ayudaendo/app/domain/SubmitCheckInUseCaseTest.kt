package com.ayudaendo.app.domain

import com.ayudaendo.app.domain.checkin.SubmitCheckInUseCase
import com.ayudaendo.app.domain.checkin.SubmitResult
import com.ayudaendo.app.domain.model.CheckInDraft
import com.ayudaendo.app.domain.model.UserProfile
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.app.fakes.EventLog
import com.ayudaendo.app.fakes.FakeCheckInRepository
import com.ayudaendo.app.fakes.FakeProfileRepository
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.fakes.fixedClock
import com.ayudaendo.app.fakes.sampleProfile
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.PainOnset
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.Symptom
import com.ayudaendo.shared.model.TrafficLight
import com.ayudaendo.shared.triage.TrafficLightClassifier
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubmitCheckInUseCaseTest {
    private val log = EventLog()
    private val checkIns = FakeCheckInRepository(log)
    private val profiles = FakeProfileRepository(sampleProfile())
    private val submit = SubmitCheckInUseCase(checkIns, profiles, fixedClock())

    private val calmDraft = CheckInDraft(
        painScore = 2,
        energy = 4,
        bloating = 1,
        bleedingLevel = BleedingLevel.NONE,
        note = "  un día normal  ",
    )

    private suspend fun submitRecordingEmergency(draft: CheckInDraft): Pair<SubmitResult, List<EmergencyReason>?> {
        var reasons: List<EmergencyReason>? = null
        val result = submit(draft) {
            log.events += "emergency"
            reasons = it
        }
        return result to reasons
    }

    @Test
    fun savingPersistsTodaysCheckInWithTrimmedNote() = runTest {
        val (result, emergency) = submitRecordingEmergency(calmDraft)

        assertTrue(result is SubmitResult.Saved)
        assertNull(emergency)
        val stored = checkIns.records.value.getValue(TODAY)
        assertEquals(calmDraft.toCheckIn(), stored.checkIn)
        assertEquals("un día normal", stored.note)
        assertEquals(SafetyStatus.SAFE, stored.safetyStatus)
        assertEquals(emptyList<EmergencyReason>(), stored.emergencyReasons)
    }

    @Test
    fun storedTrafficLightMatchesTheSharedClassifier() = runTest {
        val drafts = listOf(
            calmDraft,
            calmDraft.copy(painScore = 5),
            calmDraft.copy(energy = 1),
            calmDraft.copy(bleedingLevel = BleedingLevel.HEAVY),
        )
        val expected = listOf(TrafficLight.GREEN, TrafficLight.YELLOW, TrafficLight.RED, TrafficLight.RED)

        drafts.zip(expected).forEach { (draft, light) ->
            submit(draft) {}
            val stored = checkIns.records.value.getValue(TODAY)
            assertEquals(TrafficLightClassifier.classify(draft.toCheckIn()), stored.trafficLight)
            assertEquals(light, stored.trafficLight)
        }
    }

    @Test
    fun emergencyRouteRunsBeforePersistence() = runTest {
        val (result, emergency) = submitRecordingEmergency(calmDraft.copy(symptoms = setOf(Symptom.FEVER)))

        assertEquals(listOf("emergency", "save"), log.events)
        assertEquals(listOf(EmergencyReason.FEVER), emergency)
        assertEquals(SafetyStatus.EMERGENCY_REDIRECT, result.evaluation.status)
        val stored = checkIns.records.value.getValue(TODAY)
        assertEquals(SafetyStatus.EMERGENCY_REDIRECT, stored.safetyStatus)
        assertEquals(listOf(EmergencyReason.FEVER), stored.emergencyReasons)
        assertEquals(TrafficLight.RED, stored.trafficLight)
    }

    @Test
    fun emergencyIsStillRoutedWhenStorageFails() = runTest {
        checkIns.failOnSave = true

        val (result, emergency) = submitRecordingEmergency(calmDraft.copy(bleedingLevel = BleedingLevel.VERY_HEAVY))

        assertEquals(listOf(EmergencyReason.ABNORMAL_HEAVY_BLEEDING), emergency)
        assertTrue(result is SubmitResult.NotSaved)
    }

    @Test
    fun emergencyIsStillRoutedWhenTheProfileCannotBeRead() = runTest {
        val unreadable = object : ProfileRepository by profiles {
            override suspend fun get(): UserProfile? = throw IllegalStateException("storage failure")
        }
        val submit = SubmitCheckInUseCase(checkIns, unreadable, fixedClock())
        var emergency: List<EmergencyReason>? = null

        val result = submit(calmDraft.copy(bleedingLevel = BleedingLevel.VERY_HEAVY)) { emergency = it }

        assertEquals(listOf(EmergencyReason.ABNORMAL_HEAVY_BLEEDING), emergency)
        assertEquals(SafetyStatus.EMERGENCY_REDIRECT, result.evaluation.status)
    }

    @Test
    fun ordinaryStorageFailureIsReportedAsNotSaved() = runTest {
        checkIns.failOnSave = true

        val (result, emergency) = submitRecordingEmergency(calmDraft)

        assertNull(emergency)
        assertTrue(result is SubmitResult.NotSaved)
    }

    @Test
    fun redFlagInTheNoteRedirectsToEmergency() = runTest {
        val (_, emergency) = submitRecordingEmergency(calmDraft.copy(note = "Me he desmayado en el baño"))

        assertEquals(listOf(EmergencyReason.SYNCOPE), emergency)
    }

    @Test
    fun noteOnlyEmergencyIsStoredRed() = runTest {
        // The ratings alone are GREEN; only the note carries the red flag (rules-v1 §3 rule 1).
        val draft = calmDraft.copy(note = "Me he desmayado en el baño")
        assertEquals(TrafficLight.GREEN, TrafficLightClassifier.classify(draft.toCheckIn()))

        submit(draft) {}

        val stored = checkIns.records.value.getValue(TODAY)
        assertEquals(SafetyStatus.EMERGENCY_REDIRECT, stored.safetyStatus)
        assertEquals(TrafficLight.RED, stored.trafficLight)
    }

    @Test
    fun suddenMaximumPainRedirectsButOnsetIsIgnoredBelowSevenPain() = runTest {
        val (_, sudden) = submitRecordingEmergency(calmDraft.copy(painScore = 10, painOnset = PainOnset.SUDDEN))
        assertEquals(listOf(EmergencyReason.SUDDEN_SEVERE_PAIN), sudden)

        submit(calmDraft.copy(painScore = 3, painOnset = PainOnset.SUDDEN)) {}
        assertNull(checkIns.records.value.getValue(TODAY).checkIn.painOnset)
    }

    @Test
    fun profileRiskFlagsAddTheirDisclaimers() = runTest {
        profiles.profile.value = sampleProfile(risk = RiskProfile(pregnant = true, anticoagulants = true))

        val (result, _) = submitRecordingEmergency(calmDraft)

        assertEquals(
            listOf(Disclaimer.ANTICOAGULANTS, Disclaimer.GENERAL_NOT_MEDICAL_ADVICE, Disclaimer.PREGNANCY),
            result.evaluation.requiredDisclaimers,
        )
    }

    @Test
    fun savingTwiceOnTheSameDayReplacesTheRecord() = runTest {
        submit(calmDraft) {}
        submit(calmDraft.copy(painScore = 6)) {}

        assertEquals(1, checkIns.records.value.size)
        assertEquals(6, checkIns.records.value.getValue(TODAY).checkIn.painScore)
    }
}
