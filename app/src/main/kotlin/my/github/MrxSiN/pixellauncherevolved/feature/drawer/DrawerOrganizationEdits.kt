package my.github.MrxSiN.pixellauncherevolved.feature.drawer

/** One entry of the manual order: an app that is in no folder, or a folder. */
sealed interface DrawerItem {

    /** What the entry is called in [DrawerOrganization.order]. */
    val key: String

    data class App(val packageName: String) : DrawerItem {
        override val key: String get() = packageName
    }

    data class Folder(val id: String) : DrawerItem {
        override val key: String get() = DrawerOrganization.folderKey(id)
    }
}

/** What dropping one item on another did: the new organization, and the folder it made, if it made one. */
data class DrawerDrop(val organization: DrawerOrganization, val createdFolder: String? = null)

/**
 * Every change the Organize apps page makes, as a function from an organization to the next one.
 *
 * No view, no preference and no Android class in sight, so the rules (an app is in one folder,
 * dropping an app on an app makes a folder, a deleted folder gives its apps back) are tested alone.
 * Every function returns its argument unchanged when there is nothing to change, so a caller can
 * compare and skip a write.
 */
object DrawerOrganizationEdits {

    fun setSort(org: DrawerOrganization, sort: DrawerSort): DrawerOrganization =
        if (org.sort == sort) org else org.copy(sort = sort)

    fun setSmartCategories(org: DrawerOrganization, on: Boolean): DrawerOrganization =
        if (org.smartCategories == on) org else org.copy(smartCategories = on)

    /**
     * A person's own category for [packageName]: a [DrawerCategory], [DrawerOrganization.NO_CATEGORY]
     * to take the app out of all of them, or null to follow the app's own again.
     */
    fun setCategory(org: DrawerOrganization, packageName: String, category: String?): DrawerOrganization {
        val valid = category == null || category == DrawerOrganization.NO_CATEGORY || DrawerCategory.of(category) != null
        if (!valid || org.categoryOverrides[packageName] == category) return org
        val next = if (category == null) org.categoryOverrides - packageName else org.categoryOverrides + (packageName to category)
        return org.copy(categoryOverrides = next)
    }

    // ---- Folders -----------------------------------------------------------------------------

    fun canAddFolder(org: DrawerOrganization) = org.folders.size < DrawerOrganizationFormat.MAX_GROUPS

    /** A new, empty folder named [name] (as [DrawerOrganizationFormat.normalizeName] keeps it), or null at the limit. */
    fun addFolder(org: DrawerOrganization, name: String, apps: List<String> = emptyList()): DrawerDrop? {
        if (!canAddFolder(org)) return null
        val id = nextId(org, "f")
        val added = org.copy(folders = org.folders + DrawerFolder(id, DrawerOrganizationFormat.normalizeName(name), emptyList()))
        return DrawerDrop(setFolderApps(added, id, apps, installed = null), id)
    }

    fun renameFolder(org: DrawerOrganization, id: String, name: String): DrawerOrganization {
        val clean = DrawerOrganizationFormat.normalizeName(name)
        if (clean.isEmpty()) return org
        return mapFolder(org, id) { it.copy(name = clean) }
    }

    /** [color] as ARGB, or null for the wallpaper's. */
    fun setFolderColor(org: DrawerOrganization, id: String, color: Int?): DrawerOrganization =
        mapFolder(org, id) { it.copy(color = color) }

    /** The folder goes; its apps are in the drawer again, where the order or the sort puts them. */
    fun deleteFolder(org: DrawerOrganization, id: String): DrawerOrganization {
        if (org.folders.none { it.id == id }) return org
        return org.copy(
            folders = org.folders.filterNot { it.id == id },
            order = org.order - DrawerOrganization.folderKey(id),
        )
    }

    /**
     * Makes [apps] the apps of folder [id], taking each out of any other folder: an app is in one
     * folder. Packages the folder holds that are not in [installed] (an app uninstalled for now)
     * are kept; null means every package is known. Kept apps keep their place, new ones follow.
     */
    fun setFolderApps(org: DrawerOrganization, id: String, apps: Collection<String>, installed: Set<String>?): DrawerOrganization {
        val folder = org.folders.firstOrNull { it.id == id } ?: return org
        val chosen = apps.toCollection(LinkedHashSet())
        val kept = folder.apps.filter { it in chosen || (installed != null && it !in installed) }
        val next = (kept + chosen.filter { it !in kept }).take(DrawerOrganizationFormat.MAX_APPS)
        val nextSet = next.toSet()
        return org.copy(
            folders = org.folders.map { other ->
                if (other.id == id) other.copy(apps = next) else other.copy(apps = other.apps.filter { it !in nextSet })
            },
            // A package in a folder is no longer a top-level entry of the manual order.
            order = org.order.filter { it !in nextSet },
        )
    }

    fun removeFromFolder(org: DrawerOrganization, id: String, packageName: String): DrawerOrganization =
        mapFolder(org, id) { folder -> if (packageName in folder.apps) folder.copy(apps = folder.apps - packageName) else folder }

    // ---- Tabs --------------------------------------------------------------------------------

    fun canAddTab(org: DrawerOrganization) = org.tabs.size < DrawerOrganizationFormat.MAX_GROUPS

    fun addTab(org: DrawerOrganization, name: String, apps: List<String> = emptyList()): DrawerDrop? {
        if (!canAddTab(org)) return null
        val id = nextId(org, "t")
        val tab = DrawerTab(id, DrawerOrganizationFormat.normalizeName(name), apps.distinct().take(DrawerOrganizationFormat.MAX_APPS))
        return DrawerDrop(org.copy(tabs = org.tabs + tab), id)
    }

    fun renameTab(org: DrawerOrganization, id: String, name: String): DrawerOrganization {
        val clean = DrawerOrganizationFormat.normalizeName(name)
        if (clean.isEmpty()) return org
        return mapTab(org, id) { it.copy(name = clean) }
    }

    fun deleteTab(org: DrawerOrganization, id: String): DrawerOrganization =
        if (org.tabs.none { it.id == id }) org else org.copy(tabs = org.tabs.filterNot { it.id == id })

    /** Moves the tab [id] [by] places along the chip row, stopping at either end; unchanged when it cannot move. */
    fun moveTab(org: DrawerOrganization, id: String, by: Int): DrawerOrganization {
        val from = org.tabs.indexOfFirst { it.id == id }
        if (from < 0) return org
        val to = (from + by).coerceIn(0, org.tabs.lastIndex)
        if (to == from) return org
        val tabs = org.tabs.toMutableList()
        tabs.add(to, tabs.removeAt(from))
        return org.copy(tabs = tabs)
    }

    /** As [setFolderApps], except that a tab is a filter over the drawer: an app may be on several tabs. */
    fun setTabApps(org: DrawerOrganization, id: String, apps: Collection<String>, installed: Set<String>?): DrawerOrganization =
        mapTab(org, id) { tab ->
            val chosen = apps.toCollection(LinkedHashSet())
            val kept = tab.apps.filter { it in chosen || (installed != null && it !in installed) }
            tab.copy(apps = (kept + chosen.filter { it !in kept }).take(DrawerOrganizationFormat.MAX_APPS))
        }

    fun removeFromTab(org: DrawerOrganization, id: String, packageName: String): DrawerOrganization =
        mapTab(org, id) { tab -> if (packageName in tab.apps) tab.copy(apps = tab.apps - packageName) else tab }

    // ---- Manual order ------------------------------------------------------------------------

    /**
     * What the manual order lists: [apps] (package to label) that are in no folder, and the
     * folders, in [DrawerOrganization.order]; what the order does not name follows, by name.
     */
    fun manualItems(org: DrawerOrganization, apps: List<Pair<String, String>>): List<DrawerItem> {
        val inFolder = org.folders.flatMapTo(HashSet()) { it.apps }
        val names = HashMap<String, String>()
        val items = ArrayList<DrawerItem>()
        for ((pkg, label) in apps) {
            if (pkg in inFolder || names.containsKey(DrawerItem.App(pkg).key)) continue
            names[pkg] = label
            items += DrawerItem.App(pkg)
        }
        for (folder in org.folders) {
            names[DrawerOrganization.folderKey(folder.id)] = folder.name
            items += DrawerItem.Folder(folder.id)
        }
        val position = HashMap<String, Int>()
        org.order.forEachIndexed { index, key -> position.putIfAbsent(key, index) }
        return items.sortedWith(
            compareBy<DrawerItem> { position[it.key] ?: Int.MAX_VALUE }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { names[it.key].orEmpty() }
                .thenBy { it.key },
        )
    }

    /** [items] as the order that stores them. */
    fun withOrder(org: DrawerOrganization, items: List<DrawerItem>): DrawerOrganization {
        val order = items.map { it.key }
        return if (order == org.order) org else org.copy(order = order)
    }

    fun move(items: List<DrawerItem>, from: Int, to: Int): List<DrawerItem> {
        if (from !in items.indices || to !in items.indices || from == to) return items
        return items.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** Whether [from] dropped on [target] does something other than reorder: an app on an app or a folder. */
    fun canDrop(items: List<DrawerItem>, from: Int, target: Int): Boolean =
        from != target && items.getOrNull(from) is DrawerItem.App && items.getOrNull(target) != null

    /**
     * Drops the app at [from] on the item at [target]: on another app, both go into a new folder
     * named [newFolderName] that takes the target's place in the order; on a folder, the app joins
     * it. Null when [from] is not an app, or the folder limit is reached. The order is stored in full.
     */
    fun drop(org: DrawerOrganization, items: List<DrawerItem>, from: Int, target: Int, newFolderName: String): DrawerDrop? {
        if (!canDrop(items, from, target)) return null
        val dragged = items[from] as DrawerItem.App
        val onto = items[target]
        var created: String? = null
        val next: DrawerOrganization
        val order: List<DrawerItem>
        when (onto) {
            is DrawerItem.App -> {
                val made = addFolder(org, newFolderName, listOf(onto.packageName, dragged.packageName)) ?: return null
                created = made.createdFolder
                next = made.organization
                order = items.mapIndexedNotNull { index, item ->
                    when (index) {
                        from -> null
                        target -> DrawerItem.Folder(requireNotNull(created))
                        else -> item
                    }
                }
            }
            is DrawerItem.Folder -> {
                val folder = org.folders.firstOrNull { it.id == onto.id } ?: return null
                next = setFolderApps(org, onto.id, folder.apps + dragged.packageName, installed = null)
                order = items.filterIndexed { index, _ -> index != from }
            }
        }
        return DrawerDrop(withOrder(next, order), created)
    }

    // ---- Internals ---------------------------------------------------------------------------

    /** The smallest `<prefix><n>` no folder or tab uses: ids are shared by both lists in the stored file. */
    internal fun nextId(org: DrawerOrganization, prefix: String): String {
        val used = HashSet<String>().apply {
            org.folders.mapTo(this) { it.id }
            org.tabs.mapTo(this) { it.id }
        }
        var n = 1
        while ("$prefix$n" in used) n++
        return "$prefix$n"
    }

    private fun mapFolder(org: DrawerOrganization, id: String, change: (DrawerFolder) -> DrawerFolder): DrawerOrganization {
        var changed = false
        val folders = org.folders.map { folder ->
            if (folder.id != id) folder else change(folder).also { if (it != folder) changed = true }
        }
        return if (changed) org.copy(folders = folders) else org
    }

    private fun mapTab(org: DrawerOrganization, id: String, change: (DrawerTab) -> DrawerTab): DrawerOrganization {
        var changed = false
        val tabs = org.tabs.map { tab ->
            if (tab.id != id) tab else change(tab).also { if (it != tab) changed = true }
        }
        return if (changed) org.copy(tabs = tabs) else org
    }
}
