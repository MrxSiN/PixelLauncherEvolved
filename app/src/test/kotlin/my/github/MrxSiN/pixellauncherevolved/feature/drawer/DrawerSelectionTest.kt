package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerSelectionTest {

    @Test
    fun `an app is picked per profile and dropped by a second tap`() {
        val apps = AppSelection<Int, String, String>()
        assertTrue(apps.toggle(0, "a", "a"))
        assertTrue(apps.toggle(10, "a", "work a"))
        assertFalse(apps.toggle(0, "a", "a"))
        assertFalse(apps.contains(0, "a"))
        assertTrue(apps.contains(10, "a"))
        assertEquals(1, apps.size)
        assertEquals(listOf("work a"), apps.items())
    }

    @Test
    fun `steps run one at a time until none are left or they are cancelled`() {
        val started = ArrayList<Int>()
        val queue = StepQueue<Int> { started += it }
        queue.run(listOf(1, 2, 3))
        assertEquals(listOf(1), started)
        queue.next()
        assertEquals(listOf(1, 2), started)
        queue.cancel()
        queue.next()
        assertEquals(listOf(1, 2), started)
        assertFalse(queue.running)
    }

    @Test
    fun `the others take free cells in reading order after the drop, then from the top`() {
        // A 3 by 3 page with (0,0) and the drop's own cell (1,1) taken.
        val taken = setOf(0 to 0, 1 to 1)
        val cells = freeCells(3, 3, 1, 1, 6) { x, y -> x to y in taken }
        assertEquals(listOf(2 to 1, 0 to 2, 1 to 2, 2 to 2, 1 to 0, 2 to 0), cells)
    }

    @Test
    fun `from the dock the page is filled from the top, and a full page gives nothing`() {
        assertEquals(listOf(0 to 0, 1 to 0), freeCells(2, 2, -1, 0, 2) { _, _ -> false })
        assertEquals(emptyList<Pair<Int, Int>>(), freeCells(2, 2, 0, 0, 3) { _, _ -> true })
    }

    @Test
    fun `the wave starts at the first pick and ends at the span`() {
        assertEquals(0L, waveDelay(0f, 0f, 100f, 200L))
        assertEquals(100L, waveDelay(30f, 40f, 100f, 200L))
        assertEquals(200L, waveDelay(300f, 400f, 100f, 200L))
    }

    @Test
    fun `a drag that lands nowhere adds nothing`() {
        assertEquals(null, Landing<String>().take())
    }

    @Test
    fun `a folder wins over the cell reported after it, and a landing is taken once`() {
        val landing = Landing<String>()
        landing.land("folder", folder = true)
        landing.land("item", folder = false)
        val spot = landing.take()!!
        assertEquals("folder", spot.item)
        assertTrue(spot.folder)
        landing.land("item", folder = false)
        assertEquals(null, landing.take())
    }
}
