package my.github.MrxSiN.pixellauncherevolved.feature.labels

import org.junit.Assert.assertEquals
import org.junit.Test

class DrawerOrderTest {

    private class App(val own: String, val name: String = own)

    private val order = Comparator<App> { a, b -> a.name.compareTo(b.name) }

    private fun moved(vararg apps: App): List<String> =
        apps.toMutableList().also { list -> DrawerOrder.move(list, order) { it.name != it.own } }.map { it.name }

    @Test
    fun renamedAppsMoveToTheirNewPlaces() {
        assertEquals(
            listOf("A", "B", "C", "D", "Z"),
            moved(App("A"), App("B", "Z"), App("C"), App("D"), App("Q", "B")),
        )
    }

    @Test
    fun aListWithoutRenamedAppsIsLeftAlone() {
        assertEquals(listOf("C", "A"), moved(App("C"), App("A")))
    }

    @Test
    fun everyAppRenamed() {
        assertEquals(listOf("1", "2", "3"), moved(App("A", "3"), App("B", "1"), App("C", "2")))
    }
}
