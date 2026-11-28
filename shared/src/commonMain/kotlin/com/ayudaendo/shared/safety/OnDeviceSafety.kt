package com.ayudaendo.shared.safety

import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.RiskProfile

/** SAF-5 on any screen of either app: deterministic, on the device and offline. */
object OnDeviceSafety {
    /**
     * SAF-5: the pregnancy, breastfeeding and anticoagulant disclaimers the profile calls for, in wire-code order,
     * the same rule as the edge's `requiredDisclaimers`; `null` (no profile yet) counts as no flags. The general
     * "not medical advice" line is left out: every screen shows its own.
     */
    fun profileDisclaimers(risk: RiskProfile?): List<Disclaimer> = buildList {
        if (risk?.pregnant == true) add(Disclaimer.PREGNANCY)
        if (risk?.breastfeeding == true) add(Disclaimer.BREASTFEEDING)
        if (risk?.anticoagulants == true) add(Disclaimer.ANTICOAGULANTS)
    }.sortedBy { it.name }
}
