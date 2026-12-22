package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerArrangementTest {

    // Apps are their own package; the launcher's list is already A to Z.
    private val stock = listOf("a.alpha", "b.bank", "c.chat", "d.dice", "e.mail")

    private val signals = object : DrawerSignals {
        val installed = mapOf("a.alpha" to 1L, "b.bank" to 5L, "c.chat" to 3L, "d.dice" to 4L, "e.mail" to 2L)
        val used = mapOf("c.chat" to 100L, "e.mail" to 50L)
        override fun installedAt(packageName: String) = installed[packageName] ?: 0L
        override fun usedFor(packageName: String) = used[packageName] ?: 0L
    }

    private fun arrange(
        org: DrawerOrganization,
        sort: DrawerSort = org.sort,
        include: ((String) -> Boolean)? = null,
        folders: Boolean = true,
    ): List<String> = DrawerArrangement.arrange(
        stock = stock,
        packageOf = { it },
        org = org,
        sort = sort,
        include = include,
        signals = signals,
        alphabetical = compareBy { it.substringAfter('.') },
        folderRow = if (folders) { folder, _ -> "folder.${folder.name}" } else null,
    ).map { it.item }

    @Test
    fun `each sort orders the list, and alphabetical keeps the launcher's order`() {
        assertEquals(stock, arrange(DrawerOrganization()))
        assertEquals(listOf("b.bank", "d.dice", "c.chat", "e.mail", "a.alpha"), arrange(DrawerOrganization(sort = DrawerSort.INSTALLED)))
        // Unused apps tie at 0 and keep the launcher's order.
        assertEquals(listOf("c.chat", "e.mail", "a.alpha", "b.bank", "d.dice"), arrange(DrawerOrganization(sort = DrawerSort.USAGE)))
        assertEquals(
            listOf("e.mail", "c.chat", "a.alpha", "b.bank", "d.dice"),
            arrange(DrawerOrganization(sort = DrawerSort.MANUAL, order = listOf("e.mail", "c.chat"))),
        )
    }

    @Test
    fun `a folder replaces its apps with one row filed by its name`() {
        val org = DrawerOrganization(folders = listOf(DrawerFolder("1", "money", listOf("d.dice", "b.bank"))))
        val rows = DrawerArrangement.arrange(stock, { it }, org, DrawerSort.ALPHABETICAL, null, signals, compareBy { it.substringAfter('.') }) { f, _ ->
            "folder.${f.name}"
        }
        assertEquals(listOf("a.alpha", "c.chat", "e.mail", "folder.money"), rows.map { it.item })
        // Members keep the folder's own order, not A to Z.
        assertEquals(listOf("d.dice", "b.bank"), rows.last().members)
        // No row maker: apps stay in their own places.
        assertEquals(stock, arrange(org, folders = false))
    }

    @Test
    fun `a folder sorts by its newest app and by the use of all its apps, and manual by its key`() {
        val folder = DrawerFolder("1", "talk", listOf("c.chat", "e.mail"))
        val org = DrawerOrganization(folders = listOf(folder))
        assertEquals("folder.talk", arrange(org, DrawerSort.USAGE).first())
        assertEquals(listOf("b.bank", "d.dice", "folder.talk", "a.alpha"), arrange(org, DrawerSort.INSTALLED))
        val manual = org.copy(sort = DrawerSort.MANUAL, order = listOf("d.dice", DrawerOrganization.folderKey("1")))
        assertEquals(listOf("d.dice", "folder.talk", "a.alpha", "b.bank"), arrange(manual))
    }

    @Test
    fun `a tab shows its apps flat, folders included`() {
        val tab = DrawerTab("t", "Fun", listOf("d.dice", "c.chat"))
        val org = DrawerOrganization(tabs = listOf(tab), folders = listOf(DrawerFolder("1", "x", listOf("c.chat", "d.dice"))))
        val chip = DrawerChip(tab.id, tab, null)
        val shown = arrange(org, include = { DrawerTabs.includes(chip, it, -1, org, DrawerCategoryData.NONE) })
        assertEquals(listOf("c.chat", "d.dice"), shown)
    }

    @Test
    fun `chips are All, tabs, then the smart categories that have apps`() {
        val tab = DrawerTab("t", "Fun", listOf("d.dice"))
        assertTrue(DrawerTabs.chips(DrawerOrganization(), emptySet()).isEmpty())
        val org = DrawerOrganization(tabs = listOf(tab), smartCategories = true, categoryOverrides = mapOf("c.chat" to "social"))
        val data = DrawerCategoryData(mapOf("b.bank" to DrawerCategory.FINANCE))
        val present = DrawerTabs.categoriesPresent(stock, { it }, { if (it == "d.dice") 0 else -1 }, org, data)
        assertEquals(setOf(DrawerCategory.FINANCE, DrawerCategory.SOCIAL, DrawerCategory.GAMES), present)
        val chips = DrawerTabs.chips(org, present)
        assertEquals(
            listOf(DrawerTabs.ALL, "t", "category:games", "category:finance", "category:social"),
            chips.map { it.id },
        )
        val finance = DrawerTabs.find(chips, "category:finance")!!
        assertTrue(DrawerTabs.includes(finance, "b.bank", -1, org, data))
        assertFalse(DrawerTabs.includes(finance, "a.alpha", -1, org, data))
        assertEquals(null, DrawerTabs.find(chips, DrawerTabs.ALL))
        assertEquals(null, DrawerTabs.find(chips, "gone"))
    }

    @Test
    fun `a folder or tab name finds its apps by the start of a word`() {
        assertTrue(DrawerSearch.nameMatches("ban", "My Banks"))
        assertTrue(DrawerSearch.nameMatches(" MY ", "my banks"))
        assertFalse(DrawerSearch.nameMatches("anks", "My Banks"))
        assertFalse(DrawerSearch.nameMatches("  ", "My Banks"))
        val org = DrawerOrganization(
            folders = listOf(DrawerFolder("1", "Money", listOf("b.bank"))),
            tabs = listOf(DrawerTab("t", "Mobile games", listOf("d.dice", "b.bank"))),
        )
        assertEquals(listOf("b.bank", "d.dice"), DrawerSearch.packagesMatching("mo", org).toList())
        assertEquals(setOf("d.dice", "b.bank"), DrawerSearch.packagesMatching("gam", org))
        assertTrue(DrawerSearch.packagesMatching("zzz", org).isEmpty())
    }
}
