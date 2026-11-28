package com.ayudaendo.shared.safety

import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.RiskProfile
import kotlin.test.Test
import kotlin.test.assertEquals

/** SAF-5 on the device; it no longer goes through triage, and keeps the same result. */
class OnDeviceSafetyTest {
    @Test
    fun profileDisclaimersFollowTheFlagsWithoutTheGeneralLine() {
        assertEquals(emptyList(), OnDeviceSafety.profileDisclaimers(null))
        assertEquals(emptyList(), OnDeviceSafety.profileDisclaimers(RiskProfile()))
        assertEquals(listOf(Disclaimer.PREGNANCY), OnDeviceSafety.profileDisclaimers(RiskProfile(pregnant = true)))
        assertEquals(
            listOf(Disclaimer.PREGNANCY, Disclaimer.BREASTFEEDING, Disclaimer.ANTICOAGULANTS),
            OnDeviceSafety.profileDisclaimers(RiskProfile(pregnant = true, breastfeeding = true, anticoagulants = true)).sortedBy { it.ordinal },
        )
    }

    @Test
    fun profileDisclaimersAreSortedByWireCode() {
        assertEquals(
            listOf(Disclaimer.ANTICOAGULANTS, Disclaimer.BREASTFEEDING, Disclaimer.PREGNANCY),
            OnDeviceSafety.profileDisclaimers(RiskProfile(pregnant = true, breastfeeding = true, anticoagulants = true)),
        )
    }
}
