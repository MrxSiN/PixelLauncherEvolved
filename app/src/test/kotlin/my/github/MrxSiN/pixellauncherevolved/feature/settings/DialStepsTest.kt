package my.github.MrxSiN.pixellauncherevolved.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class DialStepsTest {
    @Test
    fun `stops are the usual numbers and the one set, in order`() {
        assertEquals(listOf(0, 5, 15, 42), DialSteps.stops(listOf(0, 15, 5), 42))
        assertEquals(listOf(8000, 10000), DialSteps.stops(listOf(10000, 8000), 10000))
    }

    @Test
    fun `a step lands on round numbers and stays in range`() {
        val minutes = listOf(0, 5, 15, 30, 60)
        assertEquals(1, DialSteps.nudge(0, true, minutes))
        assertEquals(0, DialSteps.nudge(1, false, minutes))
        assertEquals(0, DialSteps.nudge(0, false, minutes))
        assertEquals(25, DialSteps.nudge(20, true, minutes))
        assertEquals(19, DialSteps.nudge(20, false, minutes))
        assertEquals(20, DialSteps.nudge(23, false, minutes))
        assertEquals(1, DialSteps.nudge(1, false, listOf(15, 30)))
        assertEquals(10_500, DialSteps.nudge(10_000, true, listOf(10_000, 6_000)))
        // Temperatures lie close together, so they go by ones.
        assertEquals(41, DialSteps.nudge(40, true, listOf(40, 43, 45)))
        assertEquals(DialSteps.MOST, DialSteps.nudge(DialSteps.MOST, true, minutes))
    }
}
