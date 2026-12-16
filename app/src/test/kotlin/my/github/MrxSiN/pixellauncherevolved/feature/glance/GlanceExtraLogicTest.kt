package my.github.MrxSiN.pixellauncherevolved.feature.glance

import java.time.ZoneId

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.extras.GlanceExtraLogic

class GlanceExtraLogicTest {

    @Test
    fun percentRoundsDownAndRejectsNoLevel() {
        assertEquals(50, GlanceExtraLogic.percent(50, 100))
        assertEquals(33, GlanceExtraLogic.percent(1, 3))
        assertEquals(-1, GlanceExtraLogic.percent(-1, 100))
        assertEquals(-1, GlanceExtraLogic.percent(10, 0))
    }

    @Test
    fun previewPercentAgreesWithTheMomentsLowBattery() {
        val LOW = 15
        // Low: the real level when it is low, else a low stand-in.
        assertEquals(9, GlanceExtraLogic.previewPercent(9, true, LOW))
        assertEquals(LOW, GlanceExtraLogic.previewPercent(80, true, LOW))
        assertEquals(LOW, GlanceExtraLogic.previewPercent(-1, true, LOW))
        // Not low: the real level when it is not low, else a normal stand-in.
        assertEquals(80, GlanceExtraLogic.previewPercent(80, false, LOW))
        assertTrue(GlanceExtraLogic.previewPercent(9, false, LOW) > LOW)
        assertTrue(GlanceExtraLogic.previewPercent(-1, false, LOW) > LOW)
    }

    @Test
    fun nextMidnightIsTheStartOfTomorrowInThatZone() {
        val noon = 12L * 3600_000 // 1970-01-01T12:00Z
        assertEquals(24L * 3600_000, GlanceExtraLogic.nextMidnight(noon, ZoneId.of("UTC")))
        // Tokyo is 21:00 on the 1st, so its midnight is 15:00Z
        assertEquals(15L * 3600_000, GlanceExtraLogic.nextMidnight(noon, ZoneId.of("Asia/Tokyo")))
    }
}
