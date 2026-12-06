package com.ayudaendo.app.ui.components

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** S4: a tap on the ring maps to the cycle day whose segment the ring draws there. */
class CycleRingGeometryTest {
    private val size = 300f

    @Test
    fun theCenterOfEverySegmentMapsBackToItsDayForRingsOfEveryLength() {
        listOf(21, 28, 35, 45).forEach { count ->
            (0 until count).forEach { index ->
                val point = CycleRingGeometry.centerOf(index, size, count)
                assertEquals("ring of $count, day index $index", index, CycleRingGeometry.dayAt(point, size, count))
            }
        }
    }

    @Test
    fun theFirstDayStartsAtTheTopAndDaysGoClockwise() {
        // The ring starts at 12 o'clock: just right of the top is day 1, just left of it is the last day.
        val top = CycleRingGeometry.centerOf(0, size, 28)
        assertEquals(0, CycleRingGeometry.dayAt(Offset(size / 2f + 2f, top.y), size, 28))
        assertEquals(27, CycleRingGeometry.dayAt(Offset(size / 2f - 2f, top.y), size, 28))
        // A quarter of the way round (7 of 28 days) is at 3 o'clock.
        assertEquals(7, CycleRingGeometry.dayAt(Offset(size - size * 0.08f, size / 2f + 2f), size, 28))
    }

    @Test
    fun aTapInTheMiddleOrOutsideTheRingHitsNoDay() {
        assertNull(CycleRingGeometry.dayAt(Offset(size / 2f, size / 2f), size, 28))
        assertNull(CycleRingGeometry.dayAt(Offset(1f, 1f), size, 28))
        assertNull(CycleRingGeometry.dayAt(Offset(size / 2f, 0f), size, 28))
    }

    @Test
    fun aRingWithoutDaysHitsNothing() {
        assertNull(CycleRingGeometry.dayAt(Offset(size / 2f, size * 0.1f), size, 0))
    }
}
