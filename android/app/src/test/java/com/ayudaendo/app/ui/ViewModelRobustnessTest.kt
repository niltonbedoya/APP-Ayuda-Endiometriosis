package com.ayudaendo.app.ui

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.ayudaendo.app.domain.checkin.SubmitCheckInUseCase
import com.ayudaendo.app.domain.consent.AcceptConsentUseCase
import com.ayudaendo.app.domain.consent.ConsentPolicy
import com.ayudaendo.app.domain.consent.ObserveAppGateUseCase
import com.ayudaendo.app.domain.cycle.ObserveCycleForecastUseCase
import com.ayudaendo.app.domain.model.ConsentRecord
import com.ayudaendo.app.domain.model.UserProfile
import com.ayudaendo.app.domain.port.ConsentRepository
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.app.domain.port.StorageTemporarilyUnavailableException
import com.ayudaendo.app.domain.profile.SaveProfileUseCase
import com.ayudaendo.app.fakes.FakeCheckInRepository
import com.ayudaendo.app.fakes.FakeConsentRepository
import com.ayudaendo.app.fakes.FakeEraser
import com.ayudaendo.app.fakes.FakeProfileRepository
import com.ayudaendo.app.fakes.FakeReminderScheduler
import com.ayudaendo.app.fakes.FakeReminderSettings
import com.ayudaendo.app.fakes.MutableClock
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.fakes.fixedClock
import com.ayudaendo.app.fakes.sampleProfile
import com.ayudaendo.app.ui.navigation.AppGateViewModel
import com.ayudaendo.app.ui.screens.checkin.CheckInEvent
import com.ayudaendo.app.ui.screens.checkin.CheckInViewModel
import com.ayudaendo.app.ui.screens.home.HomeViewModel
import com.ayudaendo.app.ui.screens.onboarding.ConsentViewModel
import com.ayudaendo.app.ui.screens.onboarding.ProfileViewModel
import com.ayudaendo.app.ui.screens.settings.SettingsViewModel
import com.ayudaendo.shared.consent.AppGate
import com.ayudaendo.shared.consent.ConsentDocument
import com.ayudaendo.shared.model.FlowLevel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/** A clock that fails when read: makes the check-in use case throw. */
private object BrokenClock : Clock() {
    override fun getZone(): ZoneId = ZoneId.of("UTC")

    override fun withZone(zone: ZoneId?): Clock = this

    override fun instant(): Instant = throw IllegalStateException("clock unavailable")
}

class CheckInSaveFailureTest : MainDispatcherTest() {
    private val checkIns = FakeCheckInRepository()

    // The screen's own clock works; only the submission fails.
    private fun viewModel() = CheckInViewModel(SubmitCheckInUseCase(checkIns, BrokenClock), checkIns, fixedClock())

    private fun CheckInViewModel.answerCalm() {
        setPain(2)
        setEnergy(4)
        setBloating(0)
        setBleeding(FlowLevel.NONE)
    }

    @Test
    fun anUnexpectedFailureResetsSavingAndShowsTheSaveError() = runTest {
        val vm = viewModel()
        vm.answerCalm()

        vm.events.test {
            vm.save()
            expectNoEvents()
        }
        assertFalse(vm.state.value.saving)
        assertTrue(vm.state.value.saveFailed)
    }
}

private class GatedConsentRepository : ConsentRepository {
    val record = MutableStateFlow<ConsentRecord?>(null)
    var release = CompletableDeferred<Unit>()
    var failNext = false
    var saves = 0

    override fun observe(): Flow<ConsentRecord?> = record

    override suspend fun save(record: ConsentRecord) {
        saves++
        release.await()
        if (failNext) {
            failNext = false
            throw IllegalStateException("disk full")
        }
        this.record.value = record
    }
}

class ConsentViewModelTest : MainDispatcherTest() {
    private val consents = GatedConsentRepository()
    private fun viewModel() = ConsentViewModel(consents, AcceptConsentUseCase(consents, fixedClock()))

    private fun ConsentViewModel.checkAll() = ConsentDocument.entries.forEach { setChecked(it, true) }

    /** v5: the wellness disclaimer, the terms and the privacy policy are each checked explicitly before accepting. */
    @Test
    fun acceptingIsIgnoredUntilAllThreeDocumentsAreChecked() = runTest {
        val vm = viewModel()
        consents.release.complete(Unit)
        assertEquals(emptySet<ConsentDocument>(), vm.checked.value)
        assertFalse(vm.canAccept.value)

        for (document in ConsentDocument.entries) {
            vm.accept()
            assertEquals("nothing is stored before every box is checked", 0, consents.saves)
            vm.setChecked(document, true)
        }
        assertTrue(vm.canAccept.value)
        vm.setChecked(ConsentDocument.TERMS_OF_USE, false)
        assertFalse(vm.canAccept.value)
        vm.accept()
        assertEquals(0, consents.saves)

        vm.setChecked(ConsentDocument.TERMS_OF_USE, true)
        vm.accept()
        assertEquals(1, consents.saves)
        assertEquals(5, consents.record.value?.version)
    }

    /** The ticks live in the saved state, so a user who comes back after the process was killed finds them. */
    @Test
    fun theTicksSurviveProcessDeathThroughTheSavedState() = runTest {
        val saved = SavedStateHandle()
        val first = ConsentViewModel(consents, AcceptConsentUseCase(consents, fixedClock()), saved)
        first.setChecked(ConsentDocument.TERMS_OF_USE, true)
        first.setChecked(ConsentDocument.PRIVACY_POLICY, true)

        val restored = ConsentViewModel(consents, AcceptConsentUseCase(consents, fixedClock()), SavedStateHandle(saved.keys().associateWith { saved.get<Any>(it) }))
        assertEquals(setOf(ConsentDocument.TERMS_OF_USE, ConsentDocument.PRIVACY_POLICY), restored.checked.value)
        assertFalse(restored.canAccept.value)
        restored.setChecked(ConsentDocument.WELLNESS_DISCLAIMER, true)
        assertTrue(restored.canAccept.value)
    }

    @Test
    fun aDoubleTapStoresTheConsentOnce() = runTest {
        val vm = viewModel()
        vm.checkAll()

        vm.accept()
        vm.accept()
        assertTrue(vm.acceptState.value.accepting)
        consents.release.complete(Unit)

        assertEquals(1, consents.saves)
        assertFalse(vm.acceptState.value.accepting)
        assertEquals(ConsentPolicy.CURRENT_VERSION, consents.record.value?.version)
    }

    @Test
    fun aFailedAcceptIsShownAndCanBeRetried() = runTest {
        val vm = viewModel()
        vm.checkAll()
        consents.failNext = true
        consents.release.complete(Unit)

        vm.accept()
        assertTrue(vm.acceptState.value.failed)
        assertFalse(vm.acceptState.value.accepting)

        vm.accept()
        assertFalse(vm.acceptState.value.failed)
        assertEquals(2, consents.saves)
        assertEquals(ConsentPolicy.CURRENT_VERSION, consents.record.value?.version)
    }
}

private class GatedProfileRepository(private val existing: UserProfile?) : ProfileRepository {
    val stored = MutableStateFlow(existing)
    val readGate = CompletableDeferred<Unit>()
    val saveGate = CompletableDeferred<Unit>()
    var saves = 0

    override fun observe(): Flow<UserProfile?> = stored

    override suspend fun get(): UserProfile? {
        readGate.await()
        return existing
    }

    var failSaves = false

    override suspend fun save(profile: UserProfile) {
        saves++
        saveGate.await()
        if (failSaves) throw IllegalStateException("disk full")
        stored.value = profile
    }
}

class ProfileViewModelRobustnessTest : MainDispatcherTest() {
    private val clock = fixedClock()

    private fun viewModel(profiles: ProfileRepository) = ProfileViewModel(profiles, SaveProfileUseCase(profiles, clock), clock)

    @Test
    fun aDoubleTapSavesOnceAndReportsSavedOnce() = runTest {
        val profiles = GatedProfileRepository(existing = null).apply { readGate.complete(Unit) }
        val vm = viewModel(profiles)
        vm.setLastPeriodStart(TODAY.minusDays(3))

        vm.saved.test {
            vm.save()
            vm.save()
            assertTrue(vm.state.value.saving)
            profiles.saveGate.complete(Unit)
            awaitItem()
            expectNoEvents()
        }
        assertEquals(1, profiles.saves)
        assertTrue("the button stays disabled while the screen closes", vm.state.value.saving)
    }

    @Test
    fun anInvalidSaveReEnablesTheButton() = runTest {
        val profiles = GatedProfileRepository(existing = null).apply { readGate.complete(Unit) }
        val vm = viewModel(profiles)

        vm.save()

        assertFalse(vm.state.value.saving)
        assertTrue(vm.state.value.errors.isNotEmpty())
        assertEquals(0, profiles.saves)
    }

    @Test
    fun aFailedSaveIsShownAndTheButtonComesBack() = runTest {
        val profiles = GatedProfileRepository(existing = null).apply {
            readGate.complete(Unit)
            saveGate.complete(Unit)
            failSaves = true
        }
        val vm = viewModel(profiles)
        vm.setLastPeriodStart(TODAY.minusDays(3))

        vm.saved.test {
            vm.save()
            expectNoEvents()
        }
        assertTrue(vm.state.value.saveFailed)
        assertFalse(vm.state.value.saving)
    }

    @Test
    fun aLatePrefillDoesNotOverwriteWhatTheUserAlreadyEdited() = runTest {
        val profiles = GatedProfileRepository(existing = sampleProfile().copy(cycleLength = 30))
        val vm = viewModel(profiles)

        vm.setCycleLength(35)
        profiles.readGate.complete(Unit)

        assertEquals(35, vm.state.value.input.cycleLength)
    }

    @Test
    fun theExistingProfilePrefillsAnUntouchedForm() = runTest {
        val profiles = GatedProfileRepository(existing = sampleProfile().copy(cycleLength = 30))
        val vm = viewModel(profiles)

        profiles.readGate.complete(Unit)

        assertEquals(30, vm.state.value.input.cycleLength)
    }
}

class HomeTodayFollowsTheClockTest : MainDispatcherTest() {
    @Test
    fun todayIsRecomputedWhenTheScreenComesBackAfterMidnight() = runTest {
        val clock = MutableClock()
        val checkIns = FakeCheckInRepository()
        val profiles = FakeProfileRepository(sampleProfile(lastPeriodStart = TODAY.minusDays(22)))
        val vm = HomeViewModel(ObserveCycleForecastUseCase(profiles, checkIns), checkIns, clock)

        vm.state.test {
            assertEquals(23, awaitNonNull().dayOfCycle)
            clock.advanceDays(1)
            vm.refreshToday()
            assertEquals(24, awaitNonNull().dayOfCycle)
        }
    }

    private suspend fun <T : Any> ReceiveTurbine<T?>.awaitNonNull(): T {
        while (true) awaitItem()?.let { return it }
    }
}

class SettingsEraseFailureTest : MainDispatcherTest() {
    @Test
    fun aFailedEraseIsShownWithoutReportingCompletionAndCanBeRetried() = runTest {
        val eraser = FakeEraser().apply { failing = true }
        val vm = SettingsViewModel(FakeProfileRepository(sampleProfile()), FakeReminderSettings(), FakeReminderScheduler(), eraser)

        vm.events.test {
            vm.eraseAll()
            expectNoEvents()
            val failed = vm.state.first { it.eraseFailed }
            assertFalse(failed.erasing)

            eraser.failing = false
            vm.eraseAll()
            awaitItem()
        }
        assertEquals(2, eraser.calls)
        assertFalse(vm.state.value.eraseFailed)
    }
}

class AppGateRetryTest : MainDispatcherTest() {
    @Test
    fun retryChecksTheStorageAgain() = runTest {
        var keystoreReady = false
        val consents = FakeConsentRepository()
        val gate = ObserveAppGateUseCase(
            consents = { if (keystoreReady) consents else throw StorageTemporarilyUnavailableException() },
            profiles = { FakeProfileRepository() },
        )
        val vm = AppGateViewModel(gate)
        assertEquals(AppGate.STORAGE_UNAVAILABLE, vm.gate.first { it != null })

        keystoreReady = true
        vm.retry()

        assertEquals(AppGate.CONSENT_REQUIRED, vm.gate.first { it != AppGate.STORAGE_UNAVAILABLE && it != null })
    }
}
