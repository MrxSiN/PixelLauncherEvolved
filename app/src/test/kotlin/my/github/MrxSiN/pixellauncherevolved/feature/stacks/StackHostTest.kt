package my.github.MrxSiN.pixellauncherevolved.feature.stacks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StackHostTest {

    private open class PlainParams
    private class PageParams : PlainParams() {
        @JvmField var useTmpCoords = true
    }

    /** A widget parked for the first time has plain params; one that was on a page has the page's. Either may come first. */
    @Test
    fun aKeptFieldIsNotUsedOnAnOwnerWithoutIt() {
        val field = StackHost.FieldOf("useTmpCoords")
        assertNull(field.of(PlainParams()))
        assertEquals("useTmpCoords", field.of(PageParams())?.name)
        assertNull(field.of(PlainParams()))
        assertEquals(true, field[PageParams()])
    }
}
