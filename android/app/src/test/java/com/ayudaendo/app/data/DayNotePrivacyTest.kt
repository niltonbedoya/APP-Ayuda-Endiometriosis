package com.ayudaendo.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * S4, PRIV-1: day notes stay on the device. The code that talks to the edge (`data/network`, `domain/nutrition`,
 * `domain/workout`) and the records export (`data/export`, `domain/export`) never touches the day notes.
 */
class DayNotePrivacyTest {
    private val main = File("src/main/java/com/ayudaendo/app")

    private fun sources(vararg dirs: String): List<File> = dirs.flatMap { dir ->
        File(main, dir).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    @Test
    fun noEdgeOrExportCodeReadsTheDayNotes() {
        val files = sources("data/network", "data/export", "domain/export", "domain/nutrition", "domain/workout", "domain/checkin")
        assertTrue("sources found under $main", files.size > 5)

        val offenders = files.filter { file -> file.readText().let { "DayNote" in it || "dayNotes" in it || "day_notes" in it } }

        assertEquals(emptyList<File>(), offenders)
    }
}
