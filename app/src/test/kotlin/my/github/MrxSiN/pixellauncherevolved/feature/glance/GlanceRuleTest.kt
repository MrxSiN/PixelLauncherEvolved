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
