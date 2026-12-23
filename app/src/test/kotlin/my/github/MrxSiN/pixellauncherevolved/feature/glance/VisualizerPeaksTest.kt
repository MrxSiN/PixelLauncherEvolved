package my.github.MrxSiN.pixellauncherevolved.feature.glance

import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.VisualizerPeaks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VisualizerPeaksTest {

    @Test
    fun peakHoldsThenFallsEverFasterAndLandsOnTheLevel() {
        val peaks = VisualizerPeaks(1)
        assertFalse(peaks.step(0, 1f, 16f, false))
        // Held for 350 ms.
        repeat(7) { assertTrue(peaks.step(0, 0.2f, 50f, false)) }
        assertEquals(1f, peaks.at[0], 0f)
        var before = peaks.at[0]
        var drop = 0f
        while (peaks.step(0, 0.2f, 16f, false)) {
            val next = before - peaks.at[0]
            assertTrue(next > drop)
            drop = next
            before = peaks.at[0]
        }
        assertEquals(0.2f, peaks.at[0], 0.01f)
        repeat(3) { peaks.step(0, 0.2f, 16f, false) }
        assertEquals(0.2f, peaks.at[0], 0f)
        assertFalse(peaks.step(0, 0.2f, 16f, false))
    }

    @Test
    fun reducedMotionSitsOnTheLevel() {
        val peaks = VisualizerPeaks(1)
        peaks.step(0, 1f, 16f, true)
        assertFalse(peaks.step(0, 0.3f, 16f, true))
        assertEquals(0.3f, peaks.at[0], 0f)
    }

    @Test
    fun segmentsStayInBounds() {
        assertEquals(3, VisualizerPeaks.segmentCount(-5f, 6f))
        assertEquals(5, VisualizerPeaks.segmentCount(34f, 6f))
        assertEquals(16, VisualizerPeaks.segmentCount(1_000f, 6f))
        assertEquals(1, VisualizerPeaks.litSegments(0f, 8))
        assertEquals(4, VisualizerPeaks.litSegments(0.5f, 8))
        assertEquals(8, VisualizerPeaks.litSegments(1.5f, 8))
    }
}
