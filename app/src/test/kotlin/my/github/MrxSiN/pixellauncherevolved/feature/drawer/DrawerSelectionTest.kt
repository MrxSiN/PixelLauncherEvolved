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
}
