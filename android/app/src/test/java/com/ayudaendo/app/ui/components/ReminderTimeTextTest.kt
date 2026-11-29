package com.ayudaendo.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

/** S2: the compact time field shows "HH:MM" and accepts only a time between 00:00 and 23:59. */
class ReminderTimeTextTest {
    @Test
    fun showsTheTimeWithTwoDigits() {
        assertEquals(listOf("00:00", "08:05", "23:59"), listOf(0, 485, 1_439).map(ReminderTimeText::format))
    }

    @Test
    fun acceptsTheUsualWaysOfTypingATime() {
        assertEquals(
            listOf(510, 510, 510, 480, 1_215, 0),
            listOf("08:30", "8:30", "0830", "8", "2015", "00:00").map(ReminderTimeText::parse),
        )
    }

    @Test
    fun rejectsAnythingThatIsNotATimeOfTheDay() {
        listOf("", "24:00", "23:60", "8:3", "12345", ":30", "08:", "1:2:3", "9999").forEach {
            assertEquals(it, null, ReminderTimeText.parse(it))
        }
    }
}
