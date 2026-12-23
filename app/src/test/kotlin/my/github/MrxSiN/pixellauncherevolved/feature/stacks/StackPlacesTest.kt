package my.github.MrxSiN.pixellauncherevolved.feature.stacks

import org.junit.Assert.assertEquals
import org.junit.Test

class StackPlacesTest {

    @Test
    fun `places round trip, and unreadable text is none`() {
        val places = listOf(StackPlace("a1", "Home, \"sweet\"", -6.2, 106.8, 100), StackPlace("b2", "Work", 1.5, -2.25, 1000))
        assertEquals(places, StackPlaces.parse(StackPlaces.format(places)))
        assertEquals(emptyList<StackPlace>(), StackPlaces.parse("garbage"))
        assertEquals(emptyList<StackPlace>(), StackPlaces.parse(null))
        assertEquals(emptyList<StackPlace>(), StackPlaces.parse("[{\"name\":\"no id\"}]"))
    }

    @Test
    fun `a place is left only past its margin`() {
        val place = StackPlace("a", "Home", 0.0, 0.0, 250)
        assertEquals(250, StackPlaces.askRadius(place, wasInside = false))
        assertEquals(250 + StackPlaces.LEAVE_MARGIN, StackPlaces.askRadius(place, wasInside = true))
    }
}
