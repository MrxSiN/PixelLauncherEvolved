package my.github.MrxSiN.pixellauncherevolved.feature.stacks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StackRotationTest {

    private val morning = StackGraph.Slot.MORNING
    private val start = StackRotation.GRACE_MS * 2

    private fun stack(vararg rules: String, shown: Int = 0) = StackGraph.Stack(
        IntArray(rules.size) { it + 1 }, shown,
        rules.map { if (it.isEmpty()) emptyList() else it.split(' ') },
    )

    private fun StackRotation.turn(
        stack: StackGraph.Stack,
        holding: Set<String>,
        now: Long = start,
        since: Long = 0L,
        smart: Boolean = true,
        promoting: Boolean = false,
    ) = evaluate(stack, smart, promoting, now, morning, { it in holding }, { since })

    @Test
    fun `the loudest condition wins and ties go to stack order`() {
        val order = listOf("morning", "time:0-60:127", "wifi", "charging", "saver", "music", "mode:1", "place:1")
        val stack = stack(*order.toTypedArray())
        for (top in order.indices) {
            val holding = order.take(top + 1).toSet()
            assertEquals(order[top], StackRotation.pick(stack, true, 0, { it in holding })?.value)
        }
        assertEquals(0, StackRotation.pick(stack("wifi", "vpn"), true, 0, { true })?.index)
        assertEquals(null, StackRotation.pick(stack("something_new", "quiet"), true, 0, { true }))
    }

    @Test
    fun `the widget replaced comes back when the condition ends`() {
        val rotation = StackRotation()
        assertEquals(1, rotation.turn(stack("", "music", ""), setOf("music")))
        assertEquals(0, rotation.turn(stack("", "music", "", shown = 1), emptySet()))
        assertEquals(-1, rotation.turn(stack("", "music", ""), emptySet()))
    }

    @Test
    fun `a swipe away from what was brought forward is left alone when the condition ends`() {
        val rotation = StackRotation()
        assertEquals(1, rotation.turn(stack("", "music", ""), setOf("music")))
        val swiped = stack("", "music", "", shown = 2)
        rotation.chosen(swiped, start)
        assertEquals(-1, rotation.turn(swiped, emptySet()))
    }

    @Test
    fun `the person's choice holds two hours unless a condition starts after it`() {
        val rotation = StackRotation()
        val stack = stack("", "music")
        rotation.chosen(stack, start)
        assertEquals(-1, rotation.turn(stack, setOf("music"), now = start + 1000, since = 0))
        assertEquals(1, rotation.turn(stack, setOf("music"), now = start + 1000, since = start + 500))
        val again = StackRotation()
        again.chosen(stack, start)
        assertEquals(1, again.turn(stack, setOf("music"), now = start + StackRotation.GRACE_MS + 1))
    }

    @Test
    fun `no conditions shares the day out, only with smart rotate`() {
        val rotation = StackRotation()
        assertEquals(0, rotation.turn(stack("", "", shown = 1), emptySet()))
        assertEquals(-1, rotation.turn(stack("", "", shown = 1), emptySet(), smart = false))
    }

    @Test
    fun `new content is brought forward once in two minutes, for thirty, then goes back`() {
        val rotation = StackRotation()
        val stack = stack("", "")
        assertTrue(rotation.promote(stack, 2, start))
        assertFalse(rotation.promote(stack, 1, start + StackRotation.PROMOTE_EVERY_MS - 1))
        assertEquals(1, rotation.turn(stack, emptySet(), smart = false, promoting = true))
        val after = start + StackRotation.PROMOTED_FOR_MS
        assertEquals(0, rotation.turn(stack("", "", shown = 1), emptySet(), now = after, smart = false, promoting = true))
        assertTrue(rotation.promote(stack, 2, after))
    }

    @Test
    fun `new content ranks above time and below music, and waits five minutes after a choice`() {
        val rotation = StackRotation()
        val stack = stack("", "morning", "")
        rotation.promote(stack, 3, start)
        assertEquals(2, rotation.turn(stack, setOf("morning"), promoting = true))
        val music = StackRotation()
        val listening = stack("", "music", "")
        music.promote(listening, 3, start)
        assertEquals(1, music.turn(listening, setOf("music"), promoting = true))

        val chose = StackRotation()
        chose.chosen(stack, start)
        chose.promote(stack, 3, start)
        assertEquals(-1, chose.turn(stack, emptySet(), now = start + 1, smart = false, promoting = true))
        val later = start + StackRotation.PROMOTED_GRACE_MS + 1
        assertEquals(2, chose.turn(stack, emptySet(), now = later, smart = false, promoting = true))
    }

    @Test
    fun `a condition counts as started only when seen to start`() {
        val clock = ConditionClock()
        val values = setOf("music", "wifi")
        clock.observe(values, 10) { it == "wifi" }
        assertEquals(0, clock.since("wifi"))
        clock.observe(values, 20) { true }
        assertEquals(20, clock.since("music"))
        clock.observe(values, 30) { true }
        assertEquals(20, clock.since("music"))
    }
}
