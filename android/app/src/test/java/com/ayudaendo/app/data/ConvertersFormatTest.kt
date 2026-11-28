package com.ayudaendo.app.data

import com.ayudaendo.app.data.db.Converters
import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.model.Symptom
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/**
 * The text stored on the device is a persisted format: renaming an enum constant, reordering or
 * changing the separator would make existing rows unreadable. These literals must only change
 * together with a Room migration.
 */
class ConvertersFormatTest {
    private val converters = Converters()

    @Test
    fun symptomsAreStoredAsSortedCommaSeparatedNames() {
        assertEquals("", converters.symptomsToText(emptySet()))
        assertEquals("FEVER,PERITONEAL_SIGNS,SYNCOPE", converters.symptomsToText(setOf(Symptom.SYNCOPE, Symptom.FEVER, Symptom.PERITONEAL_SIGNS)))
    }

    @Test
    fun storedSymptomTextIsReadBack() {
        assertEquals(emptySet<Symptom>(), converters.textToSymptoms(""))
        assertEquals(setOf(Symptom.SYNCOPE, Symptom.FEVER), converters.textToSymptoms("FEVER,SYNCOPE"))
        assertEquals(setOf(Symptom.PERITONEAL_SIGNS), converters.textToSymptoms("PERITONEAL_SIGNS"))
    }

    @Test
    fun emergencyReasonsKeepTheirOrderAsCommaSeparatedNames() {
        assertEquals("", converters.reasonsToText(emptyList()))
        assertEquals(
            "SUDDEN_SEVERE_PAIN,ABNORMAL_HEAVY_BLEEDING,PERITONEAL_SIGNS,SYNCOPE,FEVER",
            converters.reasonsToText(
                listOf(
                    EmergencyReason.SUDDEN_SEVERE_PAIN,
                    EmergencyReason.ABNORMAL_HEAVY_BLEEDING,
                    EmergencyReason.PERITONEAL_SIGNS,
                    EmergencyReason.SYNCOPE,
                    EmergencyReason.FEVER,
                ),
            ),
        )
    }

    @Test
    fun storedEmergencyReasonTextIsReadBack() {
        assertEquals(emptyList<EmergencyReason>(), converters.textToReasons(""))
        assertEquals(listOf(EmergencyReason.SYNCOPE, EmergencyReason.FEVER), converters.textToReasons("SYNCOPE,FEVER"))
    }

    @Test
    fun everyConstantHasAPinnedStoredName() {
        // A new constant is fine; renaming or removing one needs a migration.
        assertEquals(listOf("FEVER", "SYNCOPE", "PERITONEAL_SIGNS"), Symptom.entries.map { converters.symptomsToText(setOf(it)) })
        assertEquals(
            listOf("SUDDEN_SEVERE_PAIN", "ABNORMAL_HEAVY_BLEEDING", "PERITONEAL_SIGNS", "SYNCOPE", "FEVER"),
            EmergencyReason.entries.map { converters.reasonsToText(listOf(it)) },
        )
    }

    @Test
    fun datesAreStoredAsIsoText() {
        assertEquals("2026-11-28", converters.dateToText(LocalDate.of(2026, 11, 28)))
        assertEquals(LocalDate.of(2026, 1, 5), converters.textToDate("2026-01-05"))
    }
}
