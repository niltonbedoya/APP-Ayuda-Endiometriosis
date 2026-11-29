package com.ayudaendo.shared.consent

/**
 * What the app must show before the main destinations become usable. [STORAGE_LOCKED] means the encrypted data on
 * this device can no longer be opened; [STORAGE_UNAVAILABLE] means opening it failed in a way that may pass, so
 * retrying comes first. Each app maps its own storage failures to those two; [ConsentRules.gate] decides the rest.
 */
enum class AppGate { STORAGE_LOCKED, STORAGE_UNAVAILABLE, CONSENT_REQUIRED, PROFILE_REQUIRED, READY }

/**
 * The three texts consent v5 accepts, each with its own explicit checkbox, in the order the screen shows them.
 * [path] is the public page on the edge host (`edge/src/legal/`): the wellness disclaimer is a section of the terms.
 */
enum class ConsentDocument(val path: String) {
    WELLNESS_DISCLAIMER("/legal/terminos#aviso-de-bienestar"),
    TERMS_OF_USE("/legal/terminos"),
    PRIVACY_POLICY("/legal/privacidad"),
}

/**
 * Bump [CURRENT_VERSION] whenever the consent text changes materially: everyone is asked again.
 *
 * - 1 (Phase 2): fully offline.
 * - 2 (Phase 5): the menu feature sends a minimal, unnamed summary to the edge when the user asks for it.
 * - 3 (Phase 5 review): the text names the external AI service and the explicit consent covers sending.
 * - 4 (Phase 6): sending also covers personalizing the movement session.
 * - 5 (M6): the privacy policy, the terms of use and the wellness disclaimer, each accepted explicitly
 *   ([ConsentDocument]); the explicit health-data consent (GDPR art. 9.2.a) is part of the privacy acceptance.
 *
 * Only the version is stored: accepting v5 means accepting the three v5 documents together.
 */
object ConsentRules {
    const val CURRENT_VERSION: Int = 5

    /** True only for an acceptance of the current text; `null` means nothing was accepted. */
    fun isCurrent(acceptedVersion: Int?): Boolean = acceptedVersion == CURRENT_VERSION

    /** The gate once the storage opened: consent first, then the profile. */
    fun gate(acceptedVersion: Int?, hasProfile: Boolean): AppGate = when {
        !isCurrent(acceptedVersion) -> AppGate.CONSENT_REQUIRED
        !hasProfile -> AppGate.PROFILE_REQUIRED
        else -> AppGate.READY
    }

    /** The accept button is enabled only once every one of the three documents is checked. */
    fun canAccept(accepted: Set<ConsentDocument>): Boolean = accepted.containsAll(ConsentDocument.entries)

    /**
     * The public page of [document] on the edge host, built from the same base URL config as the gateway (trimmed,
     * without trailing slashes). `null` when no base URL is configured: the screen then shows no link.
     */
    fun documentUrl(baseUrl: String?, document: ConsentDocument): String? {
        val base = baseUrl.orEmpty().trim().trimEnd('/')
        return if (base.isEmpty()) null else base + document.path
    }
}
