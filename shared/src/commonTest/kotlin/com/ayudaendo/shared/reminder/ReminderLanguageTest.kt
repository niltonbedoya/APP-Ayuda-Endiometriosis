package com.ayudaendo.shared.reminder

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** S5: the feature is "Recordatorios"; no app string uses a drug word. The apps' string tests use this list. */
class ReminderLanguageTest {
    @Test
    fun theListHoldsTheWordsTheUserRuledOut() {
        assertTrue(ReminderLanguage.FORBIDDEN_TERMS.containsAll(listOf("medicación", "medicamento", "pastilla", "dosis")))
    }

    @Test
    fun matchingFoldsCaseAccentsAndInflections() {
        assertEquals(listOf("medicación"), ReminderLanguage.forbiddenTermsIn("Tu MEDICACION de hoy"))
        assertEquals(listOf("medicación"), ReminderLanguage.forbiddenTermsIn("medicaciones"))
        assertEquals(listOf("medicamento"), ReminderLanguage.forbiddenTermsIn("Medicamentos"))
        assertEquals(listOf("pastilla"), ReminderLanguage.forbiddenTermsIn("dos pastillas"))
        assertEquals(listOf("dosis"), ReminderLanguage.forbiddenTermsIn("Dósis"))
        assertEquals(listOf("medicamento", "pastilla"), ReminderLanguage.forbiddenTermsIn("pastilla y medicamento"))
    }

    @Test
    fun matchingIsWholeWordOnly() {
        for (text in listOf("Recordatorios", "Recordatorio de agua", "medicar", "pastillero", "medicamentoso", "")) {
            assertEquals(emptyList(), ReminderLanguage.forbiddenTermsIn(text), text)
        }
    }
}
