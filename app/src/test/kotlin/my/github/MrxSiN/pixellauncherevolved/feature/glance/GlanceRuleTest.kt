package my.github.MrxSiN.pixellauncherevolved.feature.glance

import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceRule
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceWhen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlanceRuleTest {

    private val nine = 9 * 60
    private val noon = 12 * 60
    private fun bits(vararg states: String) = states.fold(0) { bits, value -> bits or GlanceWhen.bit(value) }

    @Test
    fun oneStoredValueReadsAsItDid() {
        val rule = GlanceRule.parse("charging")
        assertTrue(rule.holds(0, bits(GlanceWhen.CHARGING)))
        assertFalse(rule.holds(0, bits(GlanceWhen.WIFI)))
        assertFalse(rule.needsClock)
        assertEquals("charging", rule.format())
        assertTrue(GlanceRule.parse(null).holds(0, 0))
        assertNull(GlanceRule.parse("").format())
        // A value from a newer version never hides content.
        assertTrue(GlanceRule.parse("someday").holds(0, 0))
    }

    @Test
    fun anyNeedsOneOfThem() {
        val rule = GlanceRule.parse("morning,charging")
        assertTrue(rule.holds(nine, 0))
        assertTrue(rule.holds(noon, bits(GlanceWhen.CHARGING)))
        assertFalse(rule.holds(noon, bits(GlanceWhen.WIFI)))
        assertTrue(rule.needsClock)
    }

    @Test
    fun allNeedsEveryStateAndOneOfTheTimes() {
        val rule = GlanceRule.parse("all,morning,evening,charging,wifi")
        val both = bits(GlanceWhen.CHARGING, GlanceWhen.WIFI)
        assertTrue(rule.holds(nine, both))
        assertTrue(rule.holds(18 * 60, both))
        assertFalse(rule.holds(noon, both))
        assertFalse(rule.holds(nine, bits(GlanceWhen.CHARGING)))
    }

    @Test
    fun allNeedsOneOfTheDaysModesAndPlacesToo() {
        val rule = GlanceRule.parse("all,morning,weekdays,weekends,mode:a,mode:b,place:home,charging")
        val charging = bits(GlanceWhen.CHARGING)
        assertTrue(rule.holds(nine, charging, 3, setOf("b"), setOf("home")))
        assertTrue(rule.holds(nine, charging, 0, setOf("a"), setOf("home")))
        assertFalse(rule.holds(noon, charging, 3, setOf("a"), setOf("home")))
        assertFalse(rule.holds(nine, 0, 3, setOf("a"), setOf("home")))
        assertFalse(rule.holds(nine, charging, 3, emptySet(), setOf("home")))
        assertFalse(rule.holds(nine, charging, 3, setOf("a"), setOf("work")))
        assertFalse(GlanceRule.parse("all,weekdays,charging").holds(nine, charging, 0))
    }

    @Test
    fun anyTakesASingleDayModeOrPlace() {
        val rule = GlanceRule.parse("weekends,mode:a,place:home,charging")
        assertTrue(rule.holds(noon, 0, 6))
        assertTrue(rule.holds(noon, 0, 3, setOf("a")))
        assertTrue(rule.holds(noon, 0, 3, placesIn = setOf("home")))
        assertTrue(rule.holds(noon, bits(GlanceWhen.CHARGING), 3))
        assertFalse(rule.holds(noon, 0, 3, setOf("other"), setOf("other")))
    }

    @Test
    fun aGoneModeOrPlaceDoesNotReadAsAlways() {
        for (value in listOf("mode:gone", "place:gone")) {
            val rule = GlanceRule.parse(value)
            assertFalse(rule.holds(nine, 0, 3))
            assertFalse(rule.needsClock)
            assertEquals(value, rule.format())
        }
    }

    @Test
    fun theDayGroupCountsTowardsAll() {
        assertTrue(GlanceRule.parse("all,morning,weekdays").canMatchAll)
        assertTrue(GlanceRule.parse("weekdays").needsClock)
        assertFalse(GlanceRule.parse("weekdays,weekends").canMatchAll)
        assertFalse(GlanceRule.parse("mode:a,mode:b").canMatchAll)
        assertTrue(GlanceRule.parse("mode:a,place:b").canMatchAll)
        // "all" means nothing to one group, so it is not stored.
        assertEquals("weekdays,weekends", GlanceRule.parse("all,weekdays,weekends").format())
        val text = "all,morning,weekdays,wifi,mode:a,place:b"
        assertEquals(text, GlanceRule.parse("all,place:b,wifi,mode:a,weekdays,morning").format())
        assertEquals(text, GlanceRule.parse(text).format())
    }

    @Test
    fun customTimesAndAllSurviveStoring() {
        val custom = GlanceWhen.custom(nine, noon, 0b0111110)
        val text = GlanceRule(listOf(GlanceWhen.WIFI, custom, GlanceWhen.MORNING), all = true).format()
        assertEquals("all,$custom,morning,wifi", text)
        assertEquals(text, GlanceRule.parse(text).format())
        // Times alone, or one state, have nothing for "all" to change.
        assertEquals("morning,evening", GlanceRule(listOf(GlanceWhen.MORNING, GlanceWhen.EVENING), all = true).format())
        assertEquals("wifi", GlanceRule(listOf(GlanceWhen.WIFI), all = true).format())
    }
}
