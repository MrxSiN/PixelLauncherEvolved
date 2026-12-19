package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import java.util.Locale

/** What the drawer knows of its apps besides their names, by package. Read once per list build. */
interface DrawerSignals {
    /** `PackageInfo.firstInstallTime`, or 0 when unknown. */
    fun installedAt(packageName: String): Long

    /** Foreground time in the recent past, or 0 when unknown. */
    fun usedFor(packageName: String): Long
}

/**
 * One row of the arranged list: an app, or a [folder] standing in for [members].
 * [item] is what the list carries (for a folder, the stand-in row the host made for it).
 */
class DrawerRow<T>(val item: T, val folder: DrawerFolder?, val members: List<T>)

/**
 * Which apps the drawer shows, and in what order.
 *
 * Free of Android and of any launcher class: the host hands in the launcher's own list (its own
 * alphabetical order, hidden apps already out) and gets rows back. The order is stable, so apps
 * that tie on the chosen key stay in the launcher's order.
 */
object DrawerArrangement {

    /**
     * @param stock the launcher's list, in its own (alphabetical) order.
     * @param include a tab's or category's test; null for All. A tab shows its apps flat: folders
     * exist only on All, so an app in a folder is found in the tabs that name it.
     * @param alphabetical orders a folder's stand-in row among [stock]'s apps (and ties of [sort]).
     * @param folderRow makes the row for a folder; null leaves every app in its own place.
     */
    fun <T> arrange(
        stock: List<T>,
        packageOf: (T) -> String,
        org: DrawerOrganization,
        sort: DrawerSort,
        include: ((T) -> Boolean)?,
        signals: DrawerSignals,
        alphabetical: Comparator<T>,
        folderRow: ((DrawerFolder, List<T>) -> T)?,
    ): List<DrawerRow<T>> {
        val shown = if (include == null) stock else stock.filter(include)
        val rows = ArrayList<DrawerRow<T>>(shown.size)

        if (include == null && folderRow != null && org.folders.isNotEmpty()) {
            val inside = HashMap<String, ArrayList<T>>()
            for (app in shown) {
                val folder = org.folderOf(packageOf(app))
                if (folder == null) rows += DrawerRow(app, null, emptyList()) else inside.getOrPut(folder.id) { ArrayList() } += app
            }
            for (folder in org.folders) {
                val members = inside[folder.id] ?: continue
                val ordered = members.sortedBy { folder.apps.indexOf(packageOf(it)) }
                val row = DrawerRow(folderRow(folder, ordered), folder, ordered)
                var at = rows.size
                for (i in rows.indices) {
                    if (alphabetical.compare(row.item, rows[i].item) < 0) { at = i; break }
                }
                rows.add(at, row)
            }
        } else {
            shown.mapTo(rows) { DrawerRow(it, null, emptyList()) }
        }

        fun installed(row: DrawerRow<T>): Long =
            if (row.folder == null) signals.installedAt(packageOf(row.item)) else row.members.maxOf { signals.installedAt(packageOf(it)) }

        fun used(row: DrawerRow<T>): Long =
            if (row.folder == null) signals.usedFor(packageOf(row.item)) else row.members.sumOf { signals.usedFor(packageOf(it)) }

        return when (sort) {
            DrawerSort.ALPHABETICAL -> rows
            DrawerSort.INSTALLED -> rows.sortedByDescending(::installed)
            DrawerSort.USAGE -> rows.sortedByDescending(::used)
            DrawerSort.MANUAL -> {
                val place = HashMap<String, Int>(org.order.size * 2)
                org.order.forEachIndexed { index, key -> place.putIfAbsent(key, index) }
                rows.sortedBy { row ->
                    place[row.folder?.let { DrawerOrganization.folderKey(it.id) } ?: packageOf(row.item)] ?: Int.MAX_VALUE
                }
            }
        }
    }
}

/** A chip above the list. */
class DrawerChip(val id: String, val tab: DrawerTab?, val category: DrawerCategory?) {
    val isAll: Boolean get() = id == DrawerTabs.ALL
}

/** The chips and what each one shows. */
object DrawerTabs {

    /** The id of the chip that shows everything. */
    const val ALL = ""

    fun categoryId(category: DrawerCategory) = "category:${category.key}"

    /**
     * All, the person's own tabs, then each smart category in [present]. Empty when there is
     * nothing but All to show, so the row stays hidden.
     */
    fun chips(org: DrawerOrganization, present: Set<DrawerCategory>): List<DrawerChip> {
        val others = ArrayList<DrawerChip>()
        for (tab in org.tabs) others += DrawerChip(tab.id, tab, null)
        if (org.smartCategories) {
            for (category in DrawerCategory.entries) if (category in present) others += DrawerChip(categoryId(category), null, category)
        }
        return if (others.isEmpty()) emptyList() else listOf(DrawerChip(ALL, null, null)) + others
    }

    /** The chip with [id], or null for All or one that is gone. */
    fun find(chips: List<DrawerChip>, id: String): DrawerChip? = chips.firstOrNull { it.id == id && !it.isAll }

    /** The smart categories at least one of [apps] belongs to. */
    fun <T> categoriesPresent(
        apps: List<T>,
        packageOf: (T) -> String,
        androidCategoryOf: (String) -> Int,
        org: DrawerOrganization,
        data: DrawerCategoryData,
    ): Set<DrawerCategory> {
        if (!org.smartCategories) return emptySet()
        val found = java.util.EnumSet.noneOf(DrawerCategory::class.java)
        for (app in apps) {
            val pkg = packageOf(app)
            org.categoryOf(pkg, androidCategoryOf(pkg), data)?.let(found::add)
            if (found.size == DrawerCategory.entries.size) break
        }
        return found
    }

    /** Whether the app [packageName] belongs on [chip]. */
    fun includes(chip: DrawerChip, packageName: String, androidCategory: Int, org: DrawerOrganization, data: DrawerCategoryData): Boolean =
        when {
            chip.tab != null -> packageName in chip.tab.apps
            chip.category != null -> org.categoryOf(packageName, androidCategory, data) == chip.category
            else -> true
        }
}

/** Finds a folder's or a tab's apps by the name typed in search. */
object DrawerSearch {

    /** Whether [query] is the start of [name], or of one of its words, ignoring case. */
    fun nameMatches(query: String, name: String): Boolean {
        val typed = query.trim().lowercase(Locale.ROOT)
        if (typed.isEmpty()) return false
        val lower = name.lowercase(Locale.ROOT)
        if (lower.startsWith(typed)) return true
        var start = 0
        while (start < lower.length) {
            if (!lower[start].isLetterOrDigit()) { start++; continue }
            if (lower.startsWith(typed, start)) return true
            while (start < lower.length && lower[start].isLetterOrDigit()) start++
        }
        return false
    }

    /** The packages of every folder and tab whose name matches [query]. */
    fun packagesMatching(query: String, org: DrawerOrganization): Set<String> {
        if (query.isBlank()) return emptySet()
        val found = LinkedHashSet<String>()
        for (folder in org.folders) if (nameMatches(query, folder.name)) found.addAll(folder.apps)
        for (tab in org.tabs) if (nameMatches(query, tab.name)) found.addAll(tab.apps)
        return found
    }
}
