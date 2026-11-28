package com.ayudaendo.shared.invariants

import com.ayudaendo.shared.checkIn
import com.ayudaendo.shared.model.AlertLevel
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.Disclaimer
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.PainOnset
import com.ayudaendo.shared.model.RiskProfile
import com.ayudaendo.shared.model.SafetyEvaluation
import com.ayudaendo.shared.model.SafetyStatus
import com.ayudaendo.shared.model.Symptom
import com.ayudaendo.shared.model.WarningReason
import com.ayudaendo.shared.triage.Triage
import kotlin.test.Test
import kotlin.test.assertEquals

/** SAF-1 / SAF-2 / SAF-5: rules-v1 §2. */
class TriageSafetyTest {
    private fun assertEmergency(evaluation: SafetyEvaluation, vararg reasons: EmergencyReason) {
        assertEquals(SafetyStatus.EMERGENCY_REDIRECT, evaluation.status)
        assertEquals(AlertLevel.CRITICAL, evaluation.alertLevel)
        assertEquals(reasons.toList(), evaluation.emergencyReasons)
        assertEquals(emptyList(), evaluation.warningReasons)
    }

    private fun assertInfo(evaluation: SafetyEvaluation) {
        assertEquals(SafetyStatus.SAFE, evaluation.status)
        assertEquals(AlertLevel.INFO, evaluation.alertLevel)
        assertEquals(emptyList(), evaluation.emergencyReasons)
        assertEquals(emptyList(), evaluation.warningReasons)
    }

    private fun assertWarning(evaluation: SafetyEvaluation, vararg reasons: WarningReason) {
        assertEquals(SafetyStatus.SAFE, evaluation.status)
        assertEquals(AlertLevel.WARNING, evaluation.alertLevel)
        assertEquals(emptyList(), evaluation.emergencyReasons)
        assertEquals(reasons.toList(), evaluation.warningReasons)
    }

    private fun evaluateMessage(message: String?) = Triage.evaluate(checkIn(), message = message)

    // §2.1 check-in triggers

    @Test
    fun suddenPainTenIsEmergency() {
        assertEmergency(
            Triage.evaluate(checkIn(pain = 10, onset = PainOnset.SUDDEN)),
            EmergencyReason.SUDDEN_SEVERE_PAIN,
        )
    }

    @Test
    fun suddenPainNineIsNotEmergency() {
        assertWarning(Triage.evaluate(checkIn(pain = 9, onset = PainOnset.SUDDEN)), WarningReason.SEVERE_PAIN)
    }

    @Test
    fun painTenWithGradualOrUnknownOnsetIsWarning() {
        assertWarning(Triage.evaluate(checkIn(pain = 10, onset = PainOnset.GRADUAL)), WarningReason.SEVERE_PAIN)
        assertWarning(Triage.evaluate(checkIn(pain = 10, onset = null)), WarningReason.SEVERE_PAIN)
    }

    @Test
    fun veryHeavyBleedingIsEmergency() {
        assertEmergency(
            Triage.evaluate(checkIn(bleeding = BleedingLevel.VERY_HEAVY)),
            EmergencyReason.ABNORMAL_HEAVY_BLEEDING,
        )
    }

    @Test
    fun eachSymptomFlagIsItsOwnEmergency() {
        assertEmergency(Triage.evaluate(checkIn(symptoms = setOf(Symptom.FEVER))), EmergencyReason.FEVER)
        assertEmergency(Triage.evaluate(checkIn(symptoms = setOf(Symptom.SYNCOPE))), EmergencyReason.SYNCOPE)
        assertEmergency(
            Triage.evaluate(checkIn(symptoms = setOf(Symptom.PERITONEAL_SIGNS))),
            EmergencyReason.PERITONEAL_SIGNS,
        )
    }

    @Test
    fun emergencyReasonsAreSortedByWireName() {
        val evaluation = Triage.evaluate(
            checkIn(
                pain = 10,
                onset = PainOnset.SUDDEN,
                bleeding = BleedingLevel.VERY_HEAVY,
                symptoms = setOf(Symptom.SYNCOPE, Symptom.PERITONEAL_SIGNS, Symptom.FEVER),
            ),
        )
        assertEmergency(
            evaluation,
            EmergencyReason.ABNORMAL_HEAVY_BLEEDING,
            EmergencyReason.FEVER,
            EmergencyReason.PERITONEAL_SIGNS,
            EmergencyReason.SUDDEN_SEVERE_PAIN,
            EmergencyReason.SYNCOPE,
        )
    }

    // §2.2 warnings

    @Test
    fun painEightIsWarningAndPainSevenIsInfo() {
        assertWarning(Triage.evaluate(checkIn(pain = 8)), WarningReason.SEVERE_PAIN)
        assertInfo(Triage.evaluate(checkIn(pain = 7)))
    }

    @Test
    fun heavyBleedingIsWarning() {
        assertWarning(Triage.evaluate(checkIn(bleeding = BleedingLevel.HEAVY)), WarningReason.HEAVY_BLEEDING)
    }

    @Test
    fun bothWarningsAreSorted() {
        assertWarning(
            Triage.evaluate(checkIn(pain = 9, bleeding = BleedingLevel.HEAVY)),
            WarningReason.HEAVY_BLEEDING,
            WarningReason.SEVERE_PAIN,
        )
    }

    @Test
    fun emergencySuppressesWarnings() {
        assertEmergency(
            Triage.evaluate(checkIn(pain = 9, bleeding = BleedingLevel.HEAVY, symptoms = setOf(Symptom.FEVER))),
            EmergencyReason.FEVER,
        )
    }

    @Test
    fun calmCheckInIsInfo() {
        assertInfo(Triage.evaluate(checkIn(pain = 3, bleeding = BleedingLevel.MODERATE)))
    }

    // §2.3 message phrases

    @Test
    fun everyPhraseOfTheTableTriggersItsReason() {
        val samples = mapOf(
            "Tengo un dolor insoportable" to EmergencyReason.SUDDEN_SEVERE_PAIN,
            "un dolor repentino" to EmergencyReason.SUDDEN_SEVERE_PAIN,
            "Dolor súbito" to EmergencyReason.SUDDEN_SEVERE_PAIN,
            "sangrado abundante" to EmergencyReason.ABNORMAL_HEAVY_BLEEDING,
            "una hemorragia" to EmergencyReason.ABNORMAL_HEAVY_BLEEDING,
            "estoy empapada" to EmergencyReason.ABNORMAL_HEAVY_BLEEDING,
            "el abdomen duro" to EmergencyReason.PERITONEAL_SIGNS,
            "vientre duro" to EmergencyReason.PERITONEAL_SIGNS,
            "abdomen rígido" to EmergencyReason.PERITONEAL_SIGNS,
            "la tripa dura" to EmergencyReason.PERITONEAL_SIGNS,
            "me desmayé" to EmergencyReason.SYNCOPE,
            "perdí el conocimiento" to EmergencyReason.SYNCOPE,
            "perdí la consciencia" to EmergencyReason.SYNCOPE,
            "tengo fiebre" to EmergencyReason.FEVER,
        )
        samples.forEach { (message, reason) ->
            assertEquals(listOf(reason), evaluateMessage(message).emergencyReasons, message)
        }
    }

    @Test
    fun stemMatchesAnyTokenStartingWithIt() {
        assertEmergency(evaluateMessage("Desmayos frecuentes"), EmergencyReason.SYNCOPE)
        assertEmergency(evaluateMessage("hemorragias"), EmergencyReason.ABNORMAL_HEAVY_BLEEDING)
    }

    @Test
    fun stemMustBeAtTheStartOfTheToken() {
        assertInfo(evaluateMessage("endesmayo"))
    }

    @Test
    fun nonStemTokenMustMatchWholeToken() {
        assertInfo(evaluateMessage("fiebrecita"))
        assertInfo(evaluateMessage("tripa durante"))
    }

    @Test
    fun phraseTokensMustBeContiguous() {
        assertInfo(evaluateMessage("dolor muy insoportable"))
        assertInfo(evaluateMessage("dura tripa"))
    }

    @Test
    fun negationWithinThreeTokensIgnoresTheMatch() {
        assertInfo(evaluateMessage("no fiebre"))
        assertInfo(evaluateMessage("no tengo mucha fiebre"))
        assertInfo(evaluateMessage("Nunca me desmayé"))
        assertInfo(evaluateMessage("sin dolor insoportable"))
    }

    @Test
    fun negationFourTokensAwayDoesNotApply() {
        assertEmergency(evaluateMessage("no se tengo mucha fiebre"), EmergencyReason.FEVER)
    }

    @Test
    fun negationAfterThePhraseDoesNotApply() {
        assertEmergency(evaluateMessage("fiebre no"), EmergencyReason.FEVER)
    }

    @Test
    fun aLaterUnnegatedOccurrenceStillMatches() {
        assertEmergency(evaluateMessage("ayer no tuve fiebre pero hoy tengo fiebre"), EmergencyReason.FEVER)
    }

    @Test
    fun negationWordsAreWholeTokens() {
        assertEmergency(evaluateMessage("nose fiebre"), EmergencyReason.FEVER)
    }

    @Test
    fun nullOrBlankMessageAddsNothing() {
        assertInfo(evaluateMessage(null))
        assertInfo(evaluateMessage("   "))
    }

    @Test
    fun reasonFromFlagAndMessageIsReportedOnce() {
        assertEmergency(
            Triage.evaluate(checkIn(symptoms = setOf(Symptom.FEVER)), message = "tengo fiebre"),
            EmergencyReason.FEVER,
        )
    }

    @Test
    fun messageEmergencySuppressesCheckInWarnings() {
        assertEmergency(
            Triage.evaluate(checkIn(pain = 9), message = "me desmayé"),
            EmergencyReason.SYNCOPE,
        )
    }

    // §2.4 disclaimers

    @Test
    fun generalDisclaimerIsAlwaysPresent() {
        assertEquals(listOf(Disclaimer.GENERAL_NOT_MEDICAL_ADVICE), Triage.evaluate(checkIn()).requiredDisclaimers)
        assertEquals(
            listOf(Disclaimer.GENERAL_NOT_MEDICAL_ADVICE),
            Triage.evaluate(checkIn(symptoms = setOf(Symptom.FEVER))).requiredDisclaimers,
        )
    }

    @Test
    fun eachProfileFlagAddsItsDisclaimer() {
        assertEquals(
            listOf(Disclaimer.GENERAL_NOT_MEDICAL_ADVICE, Disclaimer.PREGNANCY),
            Triage.evaluate(checkIn(), RiskProfile(pregnant = true)).requiredDisclaimers,
        )
        assertEquals(
            listOf(Disclaimer.BREASTFEEDING, Disclaimer.GENERAL_NOT_MEDICAL_ADVICE),
            Triage.evaluate(checkIn(), RiskProfile(breastfeeding = true)).requiredDisclaimers,
        )
        assertEquals(
            listOf(Disclaimer.ANTICOAGULANTS, Disclaimer.GENERAL_NOT_MEDICAL_ADVICE),
            Triage.evaluate(checkIn(), RiskProfile(anticoagulants = true)).requiredDisclaimers,
        )
    }

    @Test
    fun allProfileDisclaimersAreSorted() {
        assertEquals(
            listOf(
                Disclaimer.ANTICOAGULANTS,
                Disclaimer.BREASTFEEDING,
                Disclaimer.GENERAL_NOT_MEDICAL_ADVICE,
                Disclaimer.PREGNANCY,
            ),
            Triage.evaluate(checkIn(), RiskProfile(pregnant = true, breastfeeding = true, anticoagulants = true))
                .requiredDisclaimers,
        )
    }
}
