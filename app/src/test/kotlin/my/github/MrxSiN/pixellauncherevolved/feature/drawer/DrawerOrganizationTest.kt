package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class DrawerOrganizationTest {

    private val org = DrawerOrganization(
        sort = DrawerSort.MANUAL,
        folders = listOf(DrawerFolder("f1", "Work", listOf("com.b", "com.c"), 0xFF336699.toInt()), DrawerFolder("f2", "Dyn", listOf("com.b", "com.e"))),
        tabs = listOf(DrawerTab("t1", "Daily", listOf("com.c"))),
        smartCategories = true,
        order = listOf("folder:f1", "com.a"),
        categoryOverrides = mapOf("com.d" to "finance", "com.g" to DrawerOrganization.NO_CATEGORY),
    )

    @Test
    fun `written text reads back as the same organization`() {
        assertEquals(org, DrawerOrganizationFormat.read(DrawerOrganizationFormat.write(org)))
    }

    @Test
    fun `empty, broken and newer text read as nothing`() {
        assertSame(DrawerOrganization.NONE, DrawerOrganizationFormat.read(null))
        assertSame(DrawerOrganization.NONE, DrawerOrganizationFormat.read("{"))
        assertSame(DrawerOrganization.NONE, DrawerOrganizationFormat.read("""{"version":99,"sort":"manual"}"""))
    }

    @Test
    fun `bad entries are skipped and the rest kept`() {
        val read = DrawerOrganizationFormat.read(
            """{"version":1,"sort":"nope","folders":[{"id":"","name":"x"},{"id":"a","name":"A\nB","apps":["p","p",""]},{"id":"a","name":"dup"}],
               "categories":{"q":"bogus","r":"games"}}""",
        )
        assertEquals(DrawerSort.ALPHABETICAL, read.sort)
        assertEquals(listOf(DrawerFolder("a", "A B", listOf("p"))), read.folders)
        assertEquals(mapOf("r" to "games"), read.categoryOverrides)
    }

    @Test
    fun `an app is in the first folder that lists it`() {
        assertEquals("f1", org.folderOf("com.b")?.id)
        assertNull(org.folderOf("com.z"))
    }

    @Test
    fun `category comes from a person, then the data file, then the app`() {
        val data = DrawerCategoryData.read("""{"shopping":["com.s"],"finance":["com.d"],"bogus":["x"]}""")
        assertEquals(DrawerCategory.FINANCE, org.categoryOf("com.d", 0, data))
        assertNull(org.categoryOf("com.g", 0, data))
        assertEquals(DrawerCategory.SHOPPING, org.categoryOf("com.s", -1, data))
        assertEquals(DrawerCategory.GAMES, org.categoryOf("com.x", 0, data))
        assertEquals(DrawerCategory.PRODUCTIVITY, org.categoryOf("com.x", 7, data))
        assertNull(org.categoryOf("com.x", -1, data))
    }

    @Test
    fun `names are trimmed and cut on a code point`() {
        val long = "😀".repeat(50)
        assertEquals(DrawerOrganizationFormat.MAX_NAME, DrawerOrganizationFormat.normalizeName(long).let { it.codePointCount(0, it.length) })
    }
}
