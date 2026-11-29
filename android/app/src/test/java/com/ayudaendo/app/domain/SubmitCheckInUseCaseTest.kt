package com.ayudaendo.app.domain

import com.ayudaendo.app.domain.checkin.SubmitCheckInUseCase
import com.ayudaendo.app.domain.checkin.SubmitResult
import com.ayudaendo.app.fakes.EventLog
import com.ayudaendo.app.fakes.FakeCheckInRepository
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.fakes.fixedClock
import com.ayudaendo.shared.checkin.CheckInDraft
import com.ayudaendo.shared.checkin.TrafficLightClassifier
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.TrafficLight
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubmitCheckInUseCaseTest {
    private val log = EventLog()
    private val checkIns = FakeCheckInRepository(log)
    private val submit = SubmitCheckInUseCase(checkIns, fixedClock())

    private val calmDraft = CheckInDraft(
        painScore = 2,
        energy = 4,
        bloating = 1,
        bleedingLevel = BleedingLevel.NONE,
        note = "  un día normal  ",
    )

    @Test
    fun savingPersistsTodaysCheckInWithTrimmedNote() = runTest {
        val result = submit(calmDraft)

        assertTrue(result is SubmitResult.Saved)
        val stored = checkIns.records.value.getValue(TODAY)
        assertEquals(calmDraft.toCheckIn(), stored.checkIn)
        assertEquals("un día normal", stored.note)
        assertEquals(listOf("save"), log.events)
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
            submit(draft)
            val stored = checkIns.records.value.getValue(TODAY)
            assertEquals(TrafficLightClassifier.classify(draft.toCheckIn()), stored.trafficLight)
            assertEquals(light, stored.trafficLight)
        }
    }

    /** WEL-1: nothing is derived from the entries but the traffic light; a worrying note changes nothing. */
    @Test
    fun aHardDayOrAWorryingNoteIsJustSavedWithItsTrafficLight() = runTest {
        submit(calmDraft.copy(painScore = 10, bleedingLevel = BleedingLevel.VERY_HEAVY))
        assertEquals(TrafficLight.RED, checkIns.records.value.getValue(TODAY).trafficLight)

        val noted = calmDraft.copy(note = "Me he desmayado en el baño")
        val result = submit(noted)

        assertTrue(result is SubmitResult.Saved)
        assertEquals(TrafficLight.GREEN, checkIns.records.value.getValue(TODAY).trafficLight)
        assertEquals("Me he desmayado en el baño", checkIns.records.value.getValue(TODAY).note)
        assertEquals(listOf("save", "save"), log.events)
    }

    @Test
    fun ordinaryStorageFailureIsReportedAsNotSaved() = runTest {
        checkIns.failOnSave = true

        val result = submit(calmDraft)

        assertTrue(result is SubmitResult.NotSaved)
        assertEquals(calmDraft.toCheckIn(), result.record.checkIn)
    }

    @Test
    fun savingTwiceOnTheSameDayReplacesTheRecord() = runTest {
        submit(calmDraft)
        submit(calmDraft.copy(painScore = 6))

        assertEquals(1, checkIns.records.value.size)
        assertEquals(6, checkIns.records.value.getValue(TODAY).checkIn.painScore)
    }
}
