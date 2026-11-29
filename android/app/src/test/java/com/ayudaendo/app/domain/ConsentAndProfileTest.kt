package com.ayudaendo.app.domain

import app.cash.turbine.test
import com.ayudaendo.app.domain.consent.AcceptConsentUseCase
import com.ayudaendo.app.domain.consent.ConsentPolicy
import com.ayudaendo.app.domain.consent.ObserveAppGateUseCase
import com.ayudaendo.app.domain.model.ConsentRecord
import com.ayudaendo.app.domain.port.ConsentRepository
import com.ayudaendo.app.domain.port.StorageLockedException
import com.ayudaendo.app.domain.port.StorageTemporarilyUnavailableException
import com.ayudaendo.app.domain.profile.ProfileInput
import com.ayudaendo.app.domain.profile.ProfileSaveResult
import com.ayudaendo.app.domain.profile.ProfileValidator
import com.ayudaendo.app.domain.profile.SaveProfileUseCase
import com.ayudaendo.app.fakes.FakeConsentRepository
import com.ayudaendo.app.fakes.FakeProfileRepository
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.app.fakes.fixedClock
import com.ayudaendo.app.fakes.sampleProfile
import com.ayudaendo.shared.consent.AppGate
import com.ayudaendo.shared.profile.ProfileError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class ConsentGateTest {
    private val consents = FakeConsentRepository()
    private val profiles = FakeProfileRepository()
    private val gate = ObserveAppGateUseCase({ consents }, { profiles })

    @Test
    fun gateAsksForConsentThenProfileThenOpens() = runTest {
        gate().test {
            assertEquals(AppGate.CONSENT_REQUIRED, awaitItem())

            consents.record.value = ConsentRecord(ConsentPolicy.CURRENT_VERSION, Instant.EPOCH)
            assertEquals(AppGate.PROFILE_REQUIRED, awaitItem())

            profiles.profile.value = sampleProfile()
            assertEquals(AppGate.READY, awaitItem())
        }
    }

    @Test
    fun gateReportsLockedStorageInsteadOfThrowing() = runTest {
        val locked = ObserveAppGateUseCase(consents = { throw StorageLockedException() }, profiles = { profiles })

        locked().test {
            assertEquals(AppGate.STORAGE_LOCKED, awaitItem())
            awaitComplete()
        }
    }

    @Test
    fun lockedStorageSurfacingWhileObservingIsAlsoReported() = runTest {
        val failing = object : ConsentRepository by consents {
            override fun observe(): Flow<ConsentRecord?> = flow { throw StorageLockedException() }
        }

        ObserveAppGateUseCase({ failing }, { profiles })().test {
            assertEquals(AppGate.STORAGE_LOCKED, awaitItem())
            awaitComplete()
        }
    }

    @Test
    fun temporarilyUnavailableStorageIsNotReportedAsLocked() = runTest {
        ObserveAppGateUseCase({ throw StorageTemporarilyUnavailableException() }, { profiles })().test {
            assertEquals(AppGate.STORAGE_UNAVAILABLE, awaitItem())
            awaitComplete()
        }
    }

    @Test
    fun otherStorageErrorsAreNotDisguisedAsLocked() = runTest {
        ObserveAppGateUseCase({ throw IllegalArgumentException("bug") }, { profiles })().test {
            assertTrue(awaitError() is IllegalArgumentException)
        }
    }

    @Test
    fun aStoredVersion4ConsentRoutesToTheVersion5Screen() = runTest {
        profiles.profile.value = sampleProfile()
        consents.record.value = ConsentRecord(4, Instant.EPOCH)
        gate().test {
            assertEquals(AppGate.CONSENT_REQUIRED, awaitItem())
            consents.record.value = ConsentRecord(5, Instant.EPOCH)
            assertEquals(AppGate.READY, awaitItem())
        }
    }

    @Test
    fun everyOutdatedConsentVersionIsAskedAgainEvenWithAProfile() = runTest {
        profiles.profile.value = sampleProfile()
        for (version in 1 until ConsentPolicy.CURRENT_VERSION) {
            consents.record.value = ConsentRecord(version, Instant.EPOCH)
            gate().test { assertEquals("version $version", AppGate.CONSENT_REQUIRED, awaitItem()) }
        }
    }

    @Test
    fun anAcceptanceOfTheTextThatDidNotNameTheAiServiceIsAskedAgain() = runTest {
        consents.record.value = ConsentRecord(2, Instant.EPOCH)
        profiles.profile.value = sampleProfile()

        gate().test { assertEquals(AppGate.CONSENT_REQUIRED, awaitItem()) }
    }

    @Test
    fun anAcceptanceOfTheTextBeforeTheMenuFeatureIsAskedAgain() = runTest {
        // Version 2: the menu feature sends a minimal summary to the edge, so version 1 no longer describes the app.
        consents.record.value = ConsentRecord(1, Instant.EPOCH)
        profiles.profile.value = sampleProfile()

        gate().test { assertEquals(AppGate.CONSENT_REQUIRED, awaitItem()) }
    }

    @Test
    fun acceptingStoresTheCurrentVersionAndTimestamp() = runTest {
        val clock = fixedClock()

        AcceptConsentUseCase(consents, clock)()

        assertEquals(ConsentRecord(ConsentPolicy.CURRENT_VERSION, clock.instant()), consents.record.value)
    }
}

class ProfileValidationTest {
    private val valid = ProfileInput(lastPeriodStart = TODAY.minusDays(3))

    @Test
    fun defaultsAreValid() {
        assertEquals(emptySet<ProfileError>(), ProfileValidator.validate(valid, TODAY))
        assertEquals(28, valid.cycleLength)
        assertEquals(5, valid.periodLength)
    }

    @Test
    fun cycleLengthAccepts21To45() {
        assertEquals(emptySet<ProfileError>(), ProfileValidator.validate(valid.copy(cycleLength = 21), TODAY))
        assertEquals(emptySet<ProfileError>(), ProfileValidator.validate(valid.copy(cycleLength = 45), TODAY))
        assertEquals(setOf(ProfileError.CYCLE_LENGTH_OUT_OF_RANGE), ProfileValidator.validate(valid.copy(cycleLength = 20), TODAY))
        assertEquals(setOf(ProfileError.CYCLE_LENGTH_OUT_OF_RANGE), ProfileValidator.validate(valid.copy(cycleLength = 46), TODAY))
    }

    @Test
    fun periodLengthAccepts2To10() {
        assertEquals(emptySet<ProfileError>(), ProfileValidator.validate(valid.copy(periodLength = 2), TODAY))
        assertEquals(emptySet<ProfileError>(), ProfileValidator.validate(valid.copy(periodLength = 10), TODAY))
        assertEquals(setOf(ProfileError.PERIOD_LENGTH_OUT_OF_RANGE), ProfileValidator.validate(valid.copy(periodLength = 1), TODAY))
        assertEquals(setOf(ProfileError.PERIOD_LENGTH_OUT_OF_RANGE), ProfileValidator.validate(valid.copy(periodLength = 11), TODAY))
    }

    @Test
    fun lastPeriodIsRequiredAndCannotBeInTheFuture() {
        assertEquals(setOf(ProfileError.LAST_PERIOD_MISSING), ProfileValidator.validate(valid.copy(lastPeriodStart = null), TODAY))
        assertEquals(emptySet<ProfileError>(), ProfileValidator.validate(valid.copy(lastPeriodStart = TODAY), TODAY))
        assertEquals(
            setOf(ProfileError.LAST_PERIOD_IN_FUTURE),
            ProfileValidator.validate(valid.copy(lastPeriodStart = TODAY.plusDays(1)), TODAY),
        )
    }

    @Test
    fun datesBeyondTheSharedEpochDayRangeKeepTheirSideOfTodayInsteadOfThrowing() {
        assertEquals(setOf(ProfileError.LAST_PERIOD_IN_FUTURE), ProfileValidator.validate(valid.copy(lastPeriodStart = LocalDate.MAX), TODAY))
        assertEquals(emptySet<ProfileError>(), ProfileValidator.validate(valid.copy(lastPeriodStart = LocalDate.MIN), TODAY))
    }

    @Test
    fun saveStoresValidProfileAndRejectsInvalidOnes() = runTest {
        val profiles = FakeProfileRepository()
        val save = SaveProfileUseCase(profiles, fixedClock())

        val rejected = save(valid.copy(cycleLength = 50))
        assertEquals(ProfileSaveResult.Invalid(setOf(ProfileError.CYCLE_LENGTH_OUT_OF_RANGE)), rejected)
        assertNull(profiles.profile.value)

        val saved = save(valid.copy(cycleLength = 30, periodLength = 4))
        val stored = requireNotNull(profiles.profile.value)
        assertEquals(ProfileSaveResult.Saved(stored), saved)
        assertEquals(30, stored.cycleLength)
        assertEquals(4, stored.periodLength)
        assertEquals(TODAY.minusDays(3), stored.lastPeriodStart)
    }
}
