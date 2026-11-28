package com.ayudaendo.shared.consent

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConsentRulesTest {
    @Test
    fun onlyTheCurrentVersionCounts() {
        assertEquals(4, ConsentRules.CURRENT_VERSION)
        assertTrue(ConsentRules.isCurrent(ConsentRules.CURRENT_VERSION))
        assertFalse(ConsentRules.isCurrent(null))
        for (version in 1 until ConsentRules.CURRENT_VERSION) assertFalse(ConsentRules.isCurrent(version), "version $version")
        assertFalse(ConsentRules.isCurrent(ConsentRules.CURRENT_VERSION + 1))
    }

    @Test
    fun theGateAsksForConsentThenProfileThenOpens() {
        assertEquals(AppGate.CONSENT_REQUIRED, ConsentRules.gate(acceptedVersion = null, hasProfile = false))
        assertEquals(AppGate.PROFILE_REQUIRED, ConsentRules.gate(ConsentRules.CURRENT_VERSION, hasProfile = false))
        assertEquals(AppGate.READY, ConsentRules.gate(ConsentRules.CURRENT_VERSION, hasProfile = true))
    }

    @Test
    fun anOutdatedConsentIsAskedAgainEvenWithAProfile() {
        for (version in 1 until ConsentRules.CURRENT_VERSION) {
            assertEquals(AppGate.CONSENT_REQUIRED, ConsentRules.gate(version, hasProfile = true), "version $version")
        }
    }

    @Test
    fun theGateListsTheStorageStatesFirst() {
        assertEquals(
            listOf(AppGate.STORAGE_LOCKED, AppGate.STORAGE_UNAVAILABLE, AppGate.CONSENT_REQUIRED, AppGate.PROFILE_REQUIRED, AppGate.READY),
            AppGate.entries,
        )
    }
}
