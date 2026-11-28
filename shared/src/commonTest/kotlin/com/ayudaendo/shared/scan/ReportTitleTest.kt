package com.ayudaendo.shared.scan

import kotlin.test.Test
import kotlin.test.assertEquals

class ReportTitleTest {
    @Test
    fun lineBreaksTabsAndControlCharactersBecomeSpaces() {
        assertEquals("Ecografía marzo 2026", ReportTitle.input("Ecografía\nmarzo\t2026"))
        assertEquals("Analítica  CA-125", ReportTitle.input("Analítica\r\nCA-125"))
        assertEquals("Informe a", ReportTitle.input("Informe\u0000a"))
    }

    @Test
    fun anOrdinaryTitleIsUnchangedIncludingATrailingSpaceWhileTyping() {
        assertEquals("Resonancia ", ReportTitle.input("Resonancia "))
    }

    @Test
    fun aLongTitleIsCutAtTheMaximum() {
        val long = "a".repeat(ReportTitle.MAX_LENGTH + 30)
        assertEquals("a".repeat(ReportTitle.MAX_LENGTH), ReportTitle.input(long))
    }

    @Test
    fun theCutNeverSplitsASurrogatePair() {
        val title = "a".repeat(ReportTitle.MAX_LENGTH - 1) + "😀" + "b"
        val result = ReportTitle.input(title)
        assertEquals("a".repeat(ReportTitle.MAX_LENGTH - 1), result)
    }
}
