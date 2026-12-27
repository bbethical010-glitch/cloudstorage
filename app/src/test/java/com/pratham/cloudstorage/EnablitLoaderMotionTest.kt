package com.pratham.cloudstorage

import com.pratham.cloudstorage.ui_v2.components.EnablitLoaderMotion
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The boot loader follows the Uiverse CSS keyframes it was adapted from. */
class EnablitLoaderMotionTest {
    private val eps = 0.001f

    @Test
    fun letterDashHitsTheCssKeyframes() {
        assertArrayEquals(floatArrayOf(0f, 1f, 359f, 0f), EnablitLoaderMotion.letterDash(0f), eps)
        assertArrayEquals(floatArrayOf(0f, 359f, 1f, 0f), EnablitLoaderMotion.letterDash(0.5f), eps)
        assertArrayEquals(floatArrayOf(359f, 1f, 0f, 0f), EnablitLoaderMotion.letterDash(1f), eps)
    }

    @Test
    fun ringDashHitsTheCssKeyframes() {
        assertArrayEquals(floatArrayOf(270f, 90f), EnablitLoaderMotion.ringDash(0f), eps)
        assertArrayEquals(floatArrayOf(0f, 360f), EnablitLoaderMotion.ringDash(0.5f), eps)
        assertArrayEquals(floatArrayOf(270f, 90f), EnablitLoaderMotion.ringDash(1f), eps)
    }

    @Test
    fun dashPatternsAlwaysCoverOnePathLength() {
        for (i in 0..40) {
            val f = i / 40f
            assertEquals(360f, EnablitLoaderMotion.letterDash(f).sum(), 0.01f)
            assertEquals(360f, EnablitLoaderMotion.ringDash(f).sum(), 0.01f)
        }
    }

    @Test
    fun dashOffsetRunsFrom365To5() {
        assertEquals(365f, EnablitLoaderMotion.dashOffset(0f), eps)
        assertEquals(5f, EnablitLoaderMotion.dashOffset(1f), eps)
    }

    @Test
    fun spinTurns270DegreesThenHolds() {
        assertEquals(0f, EnablitLoaderMotion.spinDegrees(0f), eps)
        assertEquals(270f, EnablitLoaderMotion.spinDegrees(0.125f), eps)
        assertEquals(270f, EnablitLoaderMotion.spinDegrees(0.2f), eps)
        assertEquals(540f, EnablitLoaderMotion.spinDegrees(0.375f), eps)
        assertEquals(810f, EnablitLoaderMotion.spinDegrees(0.7f), eps)
        assertEquals(1080f, EnablitLoaderMotion.spinDegrees(1f), eps)
        // Eased: half-way through a turn is half the turn.
        assertEquals(135f, EnablitLoaderMotion.spinDegrees(0.0625f), 0.5f)
    }

    @Test
    fun visibleRangesWrapAroundThePathEnd() {
        // A full word at the start of the cycle: everything but 1 unit is drawn.
        val ranges = EnablitLoaderMotion.visibleRanges(EnablitLoaderMotion.letterDash(0f), EnablitLoaderMotion.dashOffset(0f))
        val drawn = ranges.sumOf { (it.endInclusive - it.start).toDouble() }
        assertEquals(359.0, drawn, 0.01)
        ranges.forEach { assertTrue(it.start >= 0f && it.endInclusive <= 360f) }

        // The ring's 270-unit dash shifted by 300 wraps: 60..330 → split at the end of the circle.
        val ring = EnablitLoaderMotion.visibleRanges(floatArrayOf(270f, 90f), 300f)
        assertEquals(listOf(60f..330f), ring)
        val wrapped = EnablitLoaderMotion.visibleRanges(floatArrayOf(270f, 90f), 30f)
        assertEquals(listOf(330f..360f, 0f..240f), wrapped)
    }

    @Test
    fun drawnInOnceTheRingStartsEmptyAndEndsWhole() {
        assertArrayEquals(floatArrayOf(0f, 360f), EnablitLoaderMotion.ringDrawnIn(0f), eps)
        assertArrayEquals(floatArrayOf(360f, 0f), EnablitLoaderMotion.ringDrawnIn(1f), eps)
        assertEquals(360f, EnablitLoaderMotion.visibleRanges(EnablitLoaderMotion.ringDrawnIn(1f), -270f).sumOf { (it.endInclusive - it.start).toDouble() }.toFloat(), 0.01f)
    }
}
