package com.ayudaendo.shared

/** Identifies the shared domain build; used by both apps to verify linkage. */
object SharedInfo {
    const val CONTRACTS_VERSION: String = "0.1.0"

    /** Version of `docs/safety/rules-v1.md`; must equal `rules_version` in every golden vector file. */
    const val SAFETY_RULES_VERSION: String = "1"

    /** Version of `docs/architecture/cycle-engine-v1.md`; must equal `rules_version` in `cycle.json`. */
    const val CYCLE_RULES_VERSION: String = "1"
}
