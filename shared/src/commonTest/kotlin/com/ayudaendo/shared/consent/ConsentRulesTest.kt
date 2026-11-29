package com.ayudaendo.shared.consent

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConsentRulesTest {
    @Test
    fun onlyTheCurrentVersionCounts() {
        assertEquals(5, ConsentRules.CURRENT_VERSION)
        assertTrue(ConsentRules.isCurrent(ConsentRules.CURRENT_VERSION))
        assertFalse(ConsentRules.isCurrent(null))
        for (version in 1 until ConsentRules.CURRENT_VERSION) assertFalse(ConsentRules.isCurrent(version), "version $version")
        assertFalse(ConsentRules.isCurrent(ConsentRules.CURRENT_VERSION + 1))
    }

    /** M6: a user who accepted v4 (before the privacy policy, terms and wellness disclaimer) is routed to v5. */
    @Test
    fun aStoredVersion4ConsentIsAskedForVersion5() {
        assertFalse(ConsentRules.isCurrent(4))
        assertEquals(AppGate.CONSENT_REQUIRED, ConsentRules.gate(acceptedVersion = 4, hasProfile = true))
        assertEquals(AppGate.CONSENT_REQUIRED, ConsentRules.gate(acceptedVersion = 4, hasProfile = false))
        assertEquals(AppGate.READY, ConsentRules.gate(acceptedVersion = 5, hasProfile = true))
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

    /** v5: the wellness disclaimer, the terms and the privacy policy are each accepted explicitly, in this order. */
    @Test
    fun acceptingNeedsEveryOneOfTheThreeDocuments() {
        assertEquals(
            listOf(ConsentDocument.WELLNESS_DISCLAIMER, ConsentDocument.TERMS_OF_USE, ConsentDocument.PRIVACY_POLICY),
            ConsentDocument.entries,
        )
        assertTrue(ConsentRules.canAccept(ConsentDocument.entries.toSet()))
        assertFalse(ConsentRules.canAccept(emptySet()))
        for (missing in ConsentDocument.entries) {
            assertFalse(ConsentRules.canAccept(ConsentDocument.entries.toSet() - missing), "without $missing")
        }
    }

    @Test
    fun eachDocumentLinksToItsPublicPageOnTheEdgeHost() {
        val base = "https://marea.services-nba.com"
        assertEquals("https://marea.services-nba.com/legal/privacidad", ConsentRules.documentUrl(base, ConsentDocument.PRIVACY_POLICY))
        assertEquals("https://marea.services-nba.com/legal/terminos", ConsentRules.documentUrl(base, ConsentDocument.TERMS_OF_USE))
        assertEquals(
            "https://marea.services-nba.com/legal/terminos#aviso-de-bienestar",
            ConsentRules.documentUrl(base, ConsentDocument.WELLNESS_DISCLAIMER),
        )
        // The same base URL config as the gateway: trailing slashes and blanks are trimmed; no base means no link.
        assertEquals("http://10.0.2.2:8787/legal/privacidad", ConsentRules.documentUrl(" http://10.0.2.2:8787// ", ConsentDocument.PRIVACY_POLICY))
        assertNull(ConsentRules.documentUrl("", ConsentDocument.PRIVACY_POLICY))
        assertNull(ConsentRules.documentUrl(null, ConsentDocument.PRIVACY_POLICY))
    }
}
