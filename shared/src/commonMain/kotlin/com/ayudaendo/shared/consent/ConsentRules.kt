package com.ayudaendo.shared.consent

/**
 * What the app must show before the main destinations become usable. [STORAGE_LOCKED] means the encrypted data on
 * this device can no longer be opened; [STORAGE_UNAVAILABLE] means opening it failed in a way that may pass, so
 * retrying comes first. Each app maps its own storage failures to those two; [ConsentRules.gate] decides the rest.
 */
enum class AppGate { STORAGE_LOCKED, STORAGE_UNAVAILABLE, CONSENT_REQUIRED, PROFILE_REQUIRED, READY }

/**
 * Bump [CURRENT_VERSION] whenever the consent text changes materially: everyone is asked again.
 *
 * - 1 (Phase 2): fully offline.
 * - 2 (Phase 5): the menu feature sends a minimal, unnamed summary to the edge when the user asks for it.
 * - 3 (Phase 5 review): the text names the external AI service and the explicit consent covers sending.
 * - 4 (Phase 6): sending also covers personalizing the movement session.
 */
object ConsentRules {
    const val CURRENT_VERSION: Int = 4

    /** True only for an acceptance of the current text; `null` means nothing was accepted. */
    fun isCurrent(acceptedVersion: Int?): Boolean = acceptedVersion == CURRENT_VERSION

    /** The gate once the storage opened: consent first, then the profile. */
    fun gate(acceptedVersion: Int?, hasProfile: Boolean): AppGate = when {
        !isCurrent(acceptedVersion) -> AppGate.CONSENT_REQUIRED
        !hasProfile -> AppGate.PROFILE_REQUIRED
        else -> AppGate.READY
    }
}
