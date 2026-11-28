package com.ayudaendo.app.ui

import com.ayudaendo.app.ui.components.ringSegmentWeight
import com.ayudaendo.shared.model.TrafficLight
import org.junit.Assert.assertTrue
import org.junit.Test

/** CLAUDE.md "never color alone": ring segments also differ in thickness, ordered by severity. */
class CycleRingEncodingTest {
    @Test
    fun segmentThicknessGrowsWithSeverity() {
        val unlogged = ringSegmentWeight(null)
        val green = ringSegmentWeight(TrafficLight.GREEN)
        val yellow = ringSegmentWeight(TrafficLight.YELLOW)
        val red = ringSegmentWeight(TrafficLight.RED)

        assertTrue("unlogged $unlogged < green $green", unlogged < green)
        assertTrue("green $green < yellow $yellow", green < yellow)
        assertTrue("yellow $yellow < red $red", yellow < red)
        assertTrue("red is the full stroke", red == 1f)
    }

    @Test
    fun neighbouringLevelsDifferEnoughToSeeWithoutColor() {
        val weights = listOf(null, TrafficLight.GREEN, TrafficLight.YELLOW, TrafficLight.RED).map(::ringSegmentWeight)

        weights.zipWithNext().forEach { (thinner, thicker) ->
            assertTrue("$thinner vs $thicker: at least 25 % thicker", thicker >= thinner * 1.25f)
        }
    }
}
