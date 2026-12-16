package my.github.MrxSiN.pixellauncherevolved.feature.glance

import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceWhen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlanceWhenTest {

    private fun holds(value: String?, hour: Int, minute: Int = 0, vararg state: String) =
        GlanceWhen.holds(value, hour * 60 + minute, bits(*state))

    private fun bits(vararg state: String) = state.fold(0) { bits, value -> bits or GlanceWhen.bit(value) }

    @Test
    fun absentAndUnknownMeanAlways() {
        assertTrue(holds(null, 3))
        assertTrue(holds("someday", 3))
    }

    @Test
    fun periodsCoverTheirHoursOnly() {
        assertTrue(holds(GlanceWhen.MORNING, 5))
        assertFalse(holds(GlanceWhen.MORNING, 12))
        assertTrue(holds(GlanceWhen.AFTERNOON, 16, 59))
        assertTrue(holds(GlanceWhen.EVENING, 17))
        assertTrue(holds(GlanceWhen.NIGHT, 23))
        assertTrue(holds(GlanceWhen.NIGHT, 2))
        assertFalse(holds(GlanceWhen.NIGHT, 5))
    }

    @Test
    fun musicAndChargingFollowTheirState() {
        assertTrue(holds(GlanceWhen.MUSIC, 9, 0, GlanceWhen.MUSIC))
        assertFalse(holds(GlanceWhen.MUSIC, 9))
        assertTrue(holds(GlanceWhen.CHARGING, 9, 0, GlanceWhen.CHARGING))
        assertFalse(holds(GlanceWhen.CHARGING, 9, 0, GlanceWhen.MUSIC))
    }

    @Test
    fun networkAndHeadphonesFollowTheirState() {
        assertTrue(holds(GlanceWhen.WIFI, 0, 0, GlanceWhen.WIFI))
        assertFalse(holds(GlanceWhen.WIFI, 0, 0, GlanceWhen.MOBILE))
        assertTrue(holds(GlanceWhen.MOBILE, 0, 0, GlanceWhen.MOBILE))
        assertTrue(holds(GlanceWhen.HEADPHONES, 0, 0, GlanceWhen.HEADPHONES))
        assertNull(GlanceWhen.minutesToNextBoundary(listOf(GlanceWhen.WIFI, GlanceWhen.HEADPHONES), 0))
    }

    @Test
    fun nextBoundaryIsTheNearestStartOrEnd() {
        assertEquals(60, GlanceWhen.minutesToNextBoundary(listOf(GlanceWhen.MORNING), 11 * 60))
        assertEquals(7 * 60, GlanceWhen.minutesToNextBoundary(listOf(GlanceWhen.NIGHT), 22 * 60))
        assertEquals(7 * 60, GlanceWhen.minutesToNextBoundary(listOf(GlanceWhen.MORNING), 5 * 60))
        assertNull(GlanceWhen.minutesToNextBoundary(listOf(GlanceWhen.MUSIC), 0))
    }

    @Test
    fun customTimesHoldInsideTheirRangeAndDays() {
        val nineToFive = GlanceWhen.custom(9 * 60, 17 * 60, 0)
        assertTrue(GlanceWhen.holds(nineToFive, 9 * 60, 0, dayOfWeek = 3))
        assertFalse(GlanceWhen.holds(nineToFive, 17 * 60, 0, dayOfWeek = 3))
        // Weekdays only (Monday to Friday): not on Sunday.
        val weekdays = GlanceWhen.custom(9 * 60, 17 * 60, 0b0111110)
        assertTrue(GlanceWhen.holds(weekdays, 10 * 60, 0, dayOfWeek = 1))
        assertFalse(GlanceWhen.holds(weekdays, 10 * 60, 0, dayOfWeek = 0))
        // Past midnight counts as the day it started: Friday 23:00 to 02:00 holds early Saturday.
        val lateFriday = GlanceWhen.custom(23 * 60, 2 * 60, 1 shl 5)
        assertTrue(GlanceWhen.holds(lateFriday, 60, 0, dayOfWeek = 6))
        assertFalse(GlanceWhen.holds(lateFriday, 60, 0, dayOfWeek = 5))
        // Unreadable custom values read as always, like any unknown value.
        assertTrue(GlanceWhen.holds("time:9-x:0", 0, 0))
        assertEquals(-1, GlanceWhen.parseCustom("time:1500-60:0"))
    }

    @Test
    fun customTimesScheduleTheirEdgesAndMidnightWhenDaysMatter() {
        assertEquals(60, GlanceWhen.minutesToNextBoundary(listOf(GlanceWhen.custom(9 * 60, 17 * 60, 0)), 8 * 60))
        assertEquals(60, GlanceWhen.minutesToNextBoundary(listOf(GlanceWhen.custom(9 * 60, 17 * 60, 0b0111110)), 23 * 60))
    }

    @Test
    fun newConditionsFollowTheirOwnBitOnly() {
        val added = listOf(GlanceWhen.LOW_BATTERY, GlanceWhen.SAVER, GlanceWhen.OFFLINE, GlanceWhen.VPN, GlanceWhen.AIRPLANE, GlanceWhen.DND)
        for (value in added) {
            assertTrue(value, holds(value, 0, 0, value))
            assertFalse(value, holds(value, 0, 0, *GlanceWhen.stateValues.filter { it != value }.toTypedArray()))
            assertTrue(value in GlanceWhen.values)
            assertTrue(GlanceWhen.isState(value))
        }
        assertNull(GlanceWhen.minutesToNextBoundary(added, 0))
    }

    @Test
    fun stateBitsKeepTheirOrder() {
        // Append only: a bit's index is its place in stateValues.
        assertEquals(
            listOf("music", "headphones", "charging", "wifi", "mobile", "low_battery", "saver", "offline", "vpn", "airplane", "dnd"),
            GlanceWhen.stateValues,
        )
        GlanceWhen.stateValues.forEachIndexed { i, value -> assertEquals(1 shl i, GlanceWhen.bit(value)) }
        assertEquals(0, GlanceWhen.bit(GlanceWhen.MORNING))
        assertFalse(GlanceWhen.isState(GlanceWhen.MORNING))
    }
}
