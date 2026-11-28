package com.ayudaendo.shared.model

import com.ayudaendo.shared.text.isNonBlankForEdge
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class EvidenceLevel { HIGH, MODERATE, PRELIMINARY }

/**
 * Output of the `fitoterapista` agent (`edge/src/core/contracts/supplement-fact-sheet.ts`): informational only,
 * never a dose (SAF-6, enforced by the edge auditor).
 */
@Serializable
data class SupplementFactSheet(
    @SerialName("compound") val compound: String,
    @SerialName("biological_target") val biologicalTarget: String,
    @SerialName("evidence_level") val evidenceLevel: EvidenceLevel,
    @SerialName("suggested_bioavailability_notes") val suggestedBioavailabilityNotes: String,
    @SerialName("warnings") val warnings: List<String>,
    @SerialName("mandatory_disclaimer") val mandatoryDisclaimer: String,
) {
    init {
        require(compound.isNonBlankForEdge()) { "compound must not be blank" }
        require(mandatoryDisclaimer.isNonBlankForEdge()) { "mandatory_disclaimer must not be blank" }
    }
}
