package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class DrawerOrganizationEditsTest {

    private val edits = DrawerOrganizationEdits
    private val apps = listOf("com.a" to "Alpha", "com.b" to "bravo", "com.c" to "Charlie", "com.d" to "Delta")

    @Test
    fun `an app is in one folder at most`() {
        var org = requireNotNull(edits.addFolder(DrawerOrganization.NONE, "One", listOf("com.a", "com.b"))).organization
        org = requireNotNull(edits.addFolder(org, "Two", listOf("com.b", "com.c"))).organization

        assertEquals(listOf("com.a"), org.folders[0].apps)
        assertEquals(listOf("com.b", "com.c"), org.folders[1].apps)
        assertEquals("Two", org.folderOf("com.b")?.name)
    }

    @Test
    fun `choosing apps for a folder keeps apps that are not installed and the places of the rest`() {
        val installed = setOf("com.a", "com.b", "com.c")
        var org = requireNotNull(edits.addFolder(DrawerOrganization.NONE, "F", listOf("com.b", "com.gone", "com.a"))).organization

        org = edits.setFolderApps(org, "f1", setOf("com.c", "com.a"), installed)

        assertEquals(listOf("com.gone", "com.a", "com.c"), org.folders[0].apps)
    }

    @Test
    fun `ids are never reused by a folder or a tab`() {
        var org = requireNotNull(edits.addFolder(DrawerOrganization.NONE, "A")).organization
        org = requireNotNull(edits.addFolder(org, "B")).organization
        org = edits.deleteFolder(org, "f1")
        val again = requireNotNull(edits.addFolder(org, "C"))

        assertEquals("f1", again.createdFolder)
        assertEquals(listOf("f2", "f1"), again.organization.folders.map { it.id })
        assertEquals("t1", requireNotNull(edits.addTab(again.organization, "T")).createdFolder)
    }

    @Test
    fun `deleting a folder gives its apps back and forgets its place in the order`() {
        var org = requireNotNull(edits.addFolder(DrawerOrganization.NONE, "F", listOf("com.a"))).organization
        org = org.copy(order = listOf("folder:f1", "com.b"))

        org = edits.deleteFolder(org, "f1")

        assertEquals(emptyList<DrawerFolder>(), org.folders)
        assertEquals(listOf("com.b"), org.order)
        assertNull(org.folderOf("com.a"))
    }

    @Test
    fun `names are cleaned and an empty rename changes nothing`() {
        val org = requireNotNull(edits.addFolder(DrawerOrganization.NONE, "  Wo\nrk  ")).organization

        assertEquals("Wo rk", org.folders[0].name)
        assertSame(org, edits.renameFolder(org, "f1", "   "))
        assertEquals("Play", edits.renameFolder(org, "f1", " Play ").folders[0].name)
    }

    @Test
    fun `the limit of folders is kept`() {
        var org = DrawerOrganization.NONE
        repeat(DrawerOrganizationFormat.MAX_GROUPS) { org = requireNotNull(edits.addFolder(org, "F$it")).organization }

        assertNull(edits.addFolder(org, "one more"))
        assertEquals(false, edits.canAddFolder(org))
    }

    @Test
    fun `a tab may share apps with another tab`() {
        var org = requireNotNull(edits.addTab(DrawerOrganization.NONE, "One", listOf("com.a", "com.a", "com.b"))).organization
        org = requireNotNull(edits.addTab(org, "Two", listOf("com.a"))).organization
        org = edits.setTabApps(org, "t2", setOf("com.a", "com.c"), null)

        assertEquals(listOf("com.a", "com.b"), org.tabs[0].apps)
        assertEquals(listOf("com.a", "com.c"), org.tabs[1].apps)
        assertEquals(listOf("com.a"), edits.removeFromTab(org, "t1", "com.b").tabs[0].apps)
    }

    @Test
    fun `a category is chosen, taken out of every category, or handed back`() {
        var org = edits.setCategory(DrawerOrganization.NONE, "com.a", "finance")
        assertEquals("finance", org.categoryOverrides["com.a"])

        org = edits.setCategory(org, "com.a", DrawerOrganization.NO_CATEGORY)
        assertEquals(DrawerOrganization.NO_CATEGORY, org.categoryOverrides["com.a"])

        org = edits.setCategory(org, "com.a", null)
        assertEquals(emptyMap<String, String>(), org.categoryOverrides)

        assertSame(org, edits.setCategory(org, "com.a", "not a category"))
    }

    @Test
    fun `manual items follow the order and the rest follow by name, leaving out apps in folders`() {
        val org = requireNotNull(edits.addFolder(DrawerOrganization.NONE, "Zed", listOf("com.d"))).organization
            .copy(order = listOf("com.c", "gone", "folder:f1"))

        val items = edits.manualItems(org, apps)

        assertEquals(listOf("com.c", "folder:f1", "com.a", "com.b"), items.map { it.key })
    }

    @Test
    fun `dropping an app on an app makes a folder of both where the target was`() {
        val org = DrawerOrganization(sort = DrawerSort.MANUAL)
        val items = edits.manualItems(org, apps)

        val dropped = requireNotNull(edits.drop(org, items, from = 2, target = 0, newFolderName = "New"))

        assertEquals("f1", dropped.createdFolder)
        assertEquals(listOf("com.a", "com.c"), dropped.organization.folders[0].apps)
        assertEquals("New", dropped.organization.folders[0].name)
        assertEquals(listOf("folder:f1", "com.b", "com.d"), dropped.organization.order)
    }

    @Test
    fun `dropping an app on a folder adds it and takes it out of another folder`() {
        var org = requireNotNull(edits.addFolder(DrawerOrganization.NONE, "One", listOf("com.a"))).organization
        org = requireNotNull(edits.addFolder(org, "Two", listOf("com.b"))).organization
        val items = edits.manualItems(org, apps)
        val from = items.indexOf(DrawerItem.App("com.c"))
        val target = items.indexOf(DrawerItem.Folder("f1"))

        val dropped = requireNotNull(edits.drop(org, items, from, target, "unused"))

        assertNull(dropped.createdFolder)
        assertEquals(listOf("com.a", "com.c"), dropped.organization.folders[0].apps)
        assertEquals(listOf("com.b"), dropped.organization.folders[1].apps)
        assertEquals(false, "com.c" in dropped.organization.order)
        assertNotNull(dropped.organization.order.firstOrNull { it == "folder:f1" })
    }

    @Test
    fun `a folder dropped on anything only moves`() {
        val org = requireNotNull(edits.addFolder(DrawerOrganization.NONE, "One", listOf("com.a"))).organization
        val items = edits.manualItems(org, apps)

        assertNull(edits.drop(org, items, from = items.indexOf(DrawerItem.Folder("f1")), target = 0, newFolderName = "x"))
        assertNull(edits.drop(org, items, from = 1, target = 1, newFolderName = "x"))
    }

    @Test
    fun `moving an item stores the whole order`() {
        val org = DrawerOrganization(sort = DrawerSort.MANUAL)
        val items = edits.move(edits.manualItems(org, apps), 3, 0)

        assertEquals(listOf("com.d", "com.a", "com.b", "com.c"), edits.withOrder(org, items).order)
    }

    @Test
    fun `a tab moves along the row and stops at either end`() {
        val org = DrawerOrganization(tabs = listOf(DrawerTab("a", "A", emptyList()), DrawerTab("b", "B", emptyList()), DrawerTab("c", "C", emptyList())))
        assertEquals(listOf("b", "a", "c"), DrawerOrganizationEdits.moveTab(org, "a", 1).tabs.map { it.id })
        assertEquals(listOf("c", "a", "b"), DrawerOrganizationEdits.moveTab(org, "c", -5).tabs.map { it.id })
        assertSame(org, DrawerOrganizationEdits.moveTab(org, "c", 1))
        assertSame(org, DrawerOrganizationEdits.moveTab(org, "gone", 1))
    }
}
