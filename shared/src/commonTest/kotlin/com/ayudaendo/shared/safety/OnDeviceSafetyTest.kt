package com.ayudaendo.shared.safety

import com.ayudaendo.shared.checkIn
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.Symptom
import kotlin.test.Test
import kotlin.test.assertEquals

class OnDeviceSafetyTest {
    private val calm = checkIn(pain = 2, energy = 4)

    @Test
    fun theNeutralCheckInHasNoPainMiddleEnergyNoBloatingAndNoBleeding() {
        assertEquals(checkIn(pain = 0, energy = 3, bloating = 0, bleeding = BleedingLevel.NONE), OnDeviceSafety.NEUTRAL_CHECK_IN)
    }

    @Test
    fun aCalmDayHasNoRedFlags() {
        assertEquals(emptyList(), OnDeviceSafety.redFlags(calm, RiskProfile(), note = "un día tranquilo", storedEmergency = emptyList(), message = "sin gluten"))
    }

    @Test
    fun theCheckInTheNoteAndTheMessageAreAllTriaged() {
        assertEquals(listOf(EmergencyReason.FEVER), OnDeviceSafety.redFlags(checkIn(symptoms = setOf(Symptom.FEVER)), RiskProfile(), null, emptyList(), null))
        assertEquals(listOf(EmergencyReason.SYNCOPE), OnDeviceSafety.redFlags(calm, RiskProfile(), "me he desmayado", emptyList(), null))
        assertEquals(listOf(EmergencyReason.PERITONEAL_SIGNS), OnDeviceSafety.redFlags(calm, RiskProfile(), null, emptyList(), "tengo el abdomen duro"))
    }

    @Test
    fun aStoredEmergencyStaysOneAndReasonsAreUniqueAndSortedByName() {
        val found = OnDeviceSafety.redFlags(
            checkIn(symptoms = setOf(Symptom.FEVER)),
            RiskProfile(),
            note = "tengo fiebre",
            storedEmergency = listOf(EmergencyReason.SYNCOPE, EmergencyReason.FEVER),
            message = "sangrado abundante",
        )
        assertEquals(listOf(EmergencyReason.ABNORMAL_HEAVY_BLEEDING, EmergencyReason.FEVER, EmergencyReason.SYNCOPE), found)
    }

    @Test
    fun onlyAStoredEmergencyRedirectCarriesItsReasons() {
        val reasons = listOf(EmergencyReason.FEVER)
        assertEquals(reasons, OnDeviceSafety.storedEmergency(SafetyStatus.EMERGENCY_REDIRECT, reasons))
        assertEquals(emptyList(), OnDeviceSafety.storedEmergency(SafetyStatus.SAFE, reasons))
    }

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
}
