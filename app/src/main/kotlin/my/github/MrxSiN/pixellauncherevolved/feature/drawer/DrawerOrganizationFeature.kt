package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.content.ComponentName
import android.content.Context
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.view.View

import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.IdentityHashMap
import java.util.WeakHashMap
import java.util.function.Predicate

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.core.Reflect
import my.github.MrxSiN.pixellauncherevolved.diagnostics.CompatibilityFeature
import my.github.MrxSiN.pixellauncherevolved.feature.apps.AppDrawerList
import my.github.MrxSiN.pixellauncherevolved.feature.apps.EffectiveHiddenApps
import my.github.MrxSiN.pixellauncherevolved.feature.apps.HideAppsSelection
import my.github.MrxSiN.pixellauncherevolved.feature.labels.DrawerOrder
import my.github.MrxSiN.pixellauncherevolved.feature.settings.PageHost
import my.github.MrxSiN.pixellauncherevolved.focus.FocusMode
import my.github.MrxSiN.pixellauncherevolved.focus.ModeOverrides
import my.github.MrxSiN.pixellauncherevolved.focus.SharedPreferencesFocusStore
import my.github.MrxSiN.pixellauncherevolved.hook.FeatureContext
import my.github.MrxSiN.pixellauncherevolved.hook.LauncherFeature
import my.github.MrxSiN.pixellauncherevolved.settings.LauncherSettings
import my.github.MrxSiN.pixellauncherevolved.settings.SettingsSource

/** The list [DrawerOrganizationFeature] last handed the launcher, so the Mode section can tell it from a stock one. */
internal object OrganizedList {
    @Volatile
    var current: List<*>? = null

    fun owns(list: List<*>?): Boolean = list != null && list === current
}

/**
 * Organizes the personal All apps list: sort order, folders, tabs and categories, and search by
 * group name. What is organized, and how, is a [DrawerOrganization] chosen in settings.
 *
 * ```
 * AlphabeticalAppsList.addAppsWithSections(int, List)   the personal list is given its order and folders
 *   AdapterHolder.setup(View, Predicate)                tells the personal list from the work list
 * View.performClick / performLongClick                  a folder's row opens its panel
 * chip tap / long-press                                 the list slides to the chip ([DrawerListTransition]); its settings open
 * FloatingHeaderView ...                                the chip row, see [DrawerHeaderHooks]
 * ActivityAllAppsContainerView.setSearchResults         see [DrawerSearchHook]
 * Launcher.onResume                                     a change made in settings is applied
 * QuickstepLauncher.onStateSetEnd                       the drawer closing puts the chips back on All
 * ```
 *
 * The launcher's own list is never changed: `mApps` stays as it built it, hidden apps already out
 * and sorted A to Z, and the list it is about to turn into rows is replaced for that one call. A
 * folder's row is a copy of its first app's entry ([FolderRows]). Anything that goes wrong leaves
 * the stock list: each step that fails is caught, logged, and passed over.
 *
 * Nothing here runs while apps are being picked for hiding ([HideAppsSelection]): every app is
 * then in its own place, once.
 */
class DrawerOrganizationFeature : LauncherFeature {

    override val compatibility = CompatibilityFeature.DRAWER_ORGANIZATION

    override val id: String = "app_drawer_organization"

    override fun isEnabled(settings: SettingsSource): Boolean = true

    private val model = DrawerChipModel()
    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

    /** What the personal list was last built for; a different one on resume means build it again. */
    private var applied: DrawerOrganization = DrawerOrganization.NONE

    private lateinit var baseStore: DrawerOrganizationStore
    private lateinit var modeStore: DrawerOrganizationStore

    private fun organization(): DrawerOrganization {
        ModeOverrides.drawerOrganizationMode?.let { id ->
            val own = modeStore.read(id)
            if (!own.isEmpty) return own
        }
        return baseStore.read(null)
    }

    override fun install(context: FeatureContext) {
        val preferences = LauncherSettings.preferences(context.appContext)
        baseStore = DrawerOrganizationStore(preferences)
        modeStore = DrawerOrganizationStore(preferences)
        val hidden = EffectiveHiddenApps(preferences)
        // A read that lands builds the list again with it; the build asks only for what it lacks, so this ends.
        val stats = DrawerStats(context.appContext, context.logger) {
            runCatching { AppDrawerList.rebuild() }.onFailure { context.logger.warn("App drawer: the list could not be organized again", it) }
        }
        val categories by lazy { DrawerCategoryAsset.load(context.moduleResources) }
        val rows = FolderRows.of(context)
        val panel = FolderPanel(context)

        val list = requireNotNull(context.findClass(APPS_LIST))
        val appInfo = requireNotNull(context.findClass(APP_INFO))
        val holder = requireNotNull(context.findClass(ADAPTER_HOLDER))

        val addApps = Reflect.declaredMethod(list, "addAppsWithSections", Int::class.javaPrimitiveType!!, List::class.java)
        val apps = Reflect.declaredField(list, "mApps")
        val setup = requireNotNull(Reflect.method(holder, "setup", View::class.java, Predicate::class.java))
        val holderType = Reflect.declaredField(holder, "mType")
        val holderList = Reflect.declaredField(holder, "mAppsList")
        val component = Reflect.declaredField(appInfo, "componentName")

        // The launcher's own order and letters; without them folders and tabs still work, A to Z by title.
        val ownComparator: Field? = runCatching { Reflect.declaredField(list, "mAppNameComparator") }.getOrNull()
        val compare: Method? = runCatching {
            Reflect.declaredMethod(requireNotNull(context.findClass(APP_INFO_COMPARATOR)), "compare", appInfo, appInfo)
        }.getOrNull()
        val title: Field? = runCatching { Reflect.declaredField(requireNotNull(context.findClass(ITEM_INFO)), "title") }.getOrNull()
        val sections: Field? = runCatching { Reflect.declaredField(list, "mFastScrollerSections") }.getOrNull()
        val newSection: Constructor<*>? = runCatching {
            requireNotNull(context.findClass("$APPS_LIST\$FastScrollSectionInfo"))
                .getDeclaredConstructor(Int::class.javaPrimitiveType, CharSequence::class.java).apply { isAccessible = true }
        }.getOrNull()
        if (sections == null || newSection == null) {
            context.logger.warn("App drawer: the fast scroller keeps the launcher's letters when apps are not sorted A to Z")
        }

        // Only the personal list is organized; the work list and the search list are not.
        val personal: MutableSet<Any> = Collections.newSetFromMap(WeakHashMap())
        val strings = context.moduleResources

        model.label = { chip ->
            when {
                chip.isAll -> strings?.getString(R.string.drawer_hooks_tab_all) ?: "All"
                chip.tab != null -> chip.tab.name
                chip.category != null -> categoryName(strings, chip.category)
                else -> ""
            }
        }

        fun packageOf(app: Any): String = (component.get(app) as ComponentName).packageName

        val headers = DrawerHeaderHooks(context, model)
        var headerInstalled = false

        fun publishChips(chips: List<DrawerChip>) {
            val old = model.chips
            val same = chips.size == old.size && chips.indices.all { chips[it].id == old[it].id && model.label(chips[it]) == model.label(old[it]) }
            if (same) return
            model.chips = chips
            if (headerInstalled) main.post { headers.refreshAll() }
        }

        val transition = DrawerListTransition()

        /** The personal list's apps as the launcher last gave them, A to Z, for a chip menu's header. */
        var lastShown: List<Any> = emptyList()

        /** Picks the chip [id]; [animate] slides the list over to it, as for a tap on the chip row. */
        fun select(id: String, animate: Boolean) {
            if (model.selected == id) return
            val chips = model.chips
            val from = chips.indexOfFirst { it.id == model.selected }
            val to = chips.indexOfFirst { it.id == id }
            model.selected = id
            if (headerInstalled) headers.refreshAll()
            val direction = if (animate && from >= 0 && to >= 0) Integer.signum(to - from) else 0
            transition.run(direction) {
                runCatching { AppDrawerList.rebuild() }.onFailure { context.logger.warn("App drawer: the list could not be built again for a chip", it) }
            }
        }
        model.onPick = { id -> select(id, animate = true) }
        // Made on the first long-press, not while the hooks go in. Without the module's own resources there is
        // nothing to label a menu with: a long-press then does nothing.
        val actions by lazy(LazyThreadSafetyMode.NONE) { strings?.let { moduleStrings -> DrawerChipActions(
            strings = moduleStrings,
            logger = context.logger,
            preferences = preferences,
            model = model,
            organization = ::organization,
            ownMode = ::ownMode,
            membersOf = { chip, org ->
                if (chip.isAll) {
                    lastShown
                } else {
                    val data = if (org.smartCategories) categories else DrawerCategoryData.NONE
                    lastShown.filter { app -> packageOf(app).let { DrawerTabs.includes(chip, it, stats.categoryOf(it), org, data) } }
                }
            },
            iconOf = ChipIcons(context)::of,
            select = ::select,
            rebuild = { fade ->
                transition.run(0, animate = fade) {
                    runCatching { AppDrawerList.rebuild() }.onFailure { context.logger.warn("App drawer: the list could not be organized again", it) }
                }
            },
            openOrganize = { view -> openOrganize(context, view) },
        ) } }
        model.onEdit = { chip, view ->
            runCatching { actions?.open(chip, view) }.onFailure { context.logger.warn("App drawer: a chip's menu could not be opened", it) }
        }

        /** The personal list as the person organized it, or null to leave the launcher's own. [flat]: its order is not A to Z. */
        class Plan(val list: List<Any>, val flat: Boolean)

        fun plan(self: Any, stock: List<Any>): Plan? {
            val org = organization()
            applied = org
            if (org.isEmpty || HideAppsSelection.isSelecting) {
                publishChips(emptyList())
                return null
            }
            val shown = stock.filter { it != null }
            lastShown = shown
            // Each app's package read once per build, not at every comparison and test below.
            val packages = IdentityHashMap<Any, String>(shown.size * 2)
            for (app in shown) packages[app] = packageOf(app)
            fun cachedPackage(app: Any): String = packages[app] ?: (component.get(app) as ComponentName).packageName
            val wantsInstalled = org.sort == DrawerSort.INSTALLED || org.smartCategories
            if (wantsInstalled) stats.ensureInstalled(shown.map(::cachedPackage))
            var sort = org.sort
            if (sort == DrawerSort.USAGE) {
                stats.ensureUsage()
                if (!stats.usageAvailable) sort = DrawerSort.ALPHABETICAL
            }

            val data = if (org.smartCategories) categories else DrawerCategoryData.NONE
            val present = DrawerTabs.categoriesPresent(shown, ::cachedPackage, stats::categoryOf, org, data)
            val chips = DrawerTabs.chips(org, present)
            publishChips(chips)
            val chip = DrawerTabs.find(chips, model.selected)
            if (chip == null && model.selected != DrawerTabs.ALL) model.selected = DrawerTabs.ALL
            val include: ((Any) -> Boolean)? = chip?.let { picked ->
                { app -> DrawerTabs.includes(picked, cachedPackage(app), stats.categoryOf(cachedPackage(app)), org, data) }
            }
            if (sort == DrawerSort.ALPHABETICAL && org.folders.isEmpty() && include == null) return null

            val alphabetical: Comparator<Any> = run {
                val by = ownComparator?.get(self)
                DrawerOrder.shown?.let { return@run it(self) }
                if (by != null && compare != null) {
                    Comparator { a, b -> compare.invoke(by, a, b) as Int }
                } else {
                    Comparator { a, b -> (title?.get(a)?.toString().orEmpty()).compareTo(title?.get(b)?.toString().orEmpty(), ignoreCase = true) }
                }
            }
            val night = FolderPreview.isNight(context.appContext)
            rows?.beginBuild()
            val arranged = DrawerArrangement.arrange(
                stock = shown,
                packageOf = ::cachedPackage,
                org = org,
                sort = sort,
                include = include,
                signals = stats,
                alphabetical = alphabetical,
                folderRow = rows?.let { made -> { folder: DrawerFolder, members: List<Any> -> made.rowFor(folder, members, night) } },
            )
            val handles = IdentityHashMap<Any, FolderHandle>()
            for (row in arranged) row.folder?.let { handles[row.item] = FolderHandle(it, row.members) }
            rows?.publish(self, handles)
            return Plan(ArrayList<Any>(arranged.size).also { out -> arranged.mapTo(out) { it.item } }, sort != DrawerSort.ALPHABETICAL)
        }

        context.xposed.hook(setup).intercept { chain ->
            runCatching {
                if ((holderType.get(chain.thisObject) as Number).toInt() == MAIN_HOLDER) {
                    holderList.get(chain.thisObject)?.let(personal::add)
                    (chain.getArg(0) as? View)?.let(transition::attach)
                }
            }
            chain.proceed()
        }

        context.xposed.hook(addApps).intercept { chain ->
            val self = chain.thisObject
            val source = chain.getArg(1) as? List<*>
            if (self == null || source == null || source !== apps.get(self) || self !in personal) return@intercept chain.proceed()

            val made = runCatching {
                @Suppress("UNCHECKED_CAST")
                plan(self, source as List<Any>)
            }.onFailure { context.logger.warn("App drawer: the list could not be organized; showing the launcher's own", it) }.getOrNull()
            if (made == null) {
                OrganizedList.current = null
                rows?.publish(self, IdentityHashMap())
                return@intercept chain.proceed()
            }

            val arranged = made.list
            val flat = made.flat
            @Suppress("UNCHECKED_CAST")
            val held = sections?.get(self) as? MutableList<Any>
            val before = held?.size ?: 0
            OrganizedList.current = arranged
            val result = chain.proceed(arrayOf(chain.getArg(0), arranged))
            if (flat && held != null && newSection != null && held.size > before) {
                runCatching {
                    // One section for the whole list: the letters of an order that is not A to Z are no way to scroll.
                    while (held.size > before) held.removeAt(held.size - 1)
                    held.add(newSection.newInstance(chain.getArg(0), FLAT_SECTION))
                }.onFailure { context.logger.warn("App drawer: the fast scroller keeps the launcher's letters", it) }
            }
            result
        }
        context.logger.info("App drawer: the personal list can be sorted, put in folders and filtered by tabs")

        // Folders: a tap opens the panel, a long-press does nothing (the launcher's own menu would act on the first app).
        if (rows != null) {
            val performClick = requireNotNull(Reflect.method(View::class.java, "performClick"))
            val performLongClick = requireNotNull(Reflect.method(View::class.java, "performLongClick"))
            context.xposed.hook(performClick).intercept { chain ->
                val view = chain.thisObject as? View
                val handle = if (rows.active) rows.handleOf(view?.tag) else null
                if (view == null || handle == null) {
                    chain.proceed()
                } else {
                    runCatching { panel.show(view, handle) }.onFailure { context.logger.warn("App drawer: a folder could not be opened", it) }
                    true
                }
            }
            context.xposed.hook(performLongClick).intercept { chain ->
                val view = chain.thisObject as? View
                if (rows.active && view != null && rows.handleOf(view.tag) != null) true else chain.proceed()
            }
        }

        headerInstalled = headers.install().also { error ->
            if (error != null) context.logger.warn("App drawer: tabs and categories cannot be shown as chips in this launcher", error)
        } == null

        DrawerSearchHook(context, this::organization) { hidden.hidden() }.install()?.let {
            context.logger.warn("App drawer: search does not find a folder's or tab's apps by its name", it)
        }

        // A change made in settings applies when the launcher comes back to the front.
        context.findClass(LAUNCHER)?.let { launcher ->
            context.hookAfter(launcher, ON_RESUME) { _, _ ->
                val now = organization()
                stats.onResume(now.sort == DrawerSort.USAGE)
                if (now != applied) {
                    runCatching { AppDrawerList.rebuild() }
                        .onFailure { context.logger.warn("App drawer: the list could not be organized again", it) }
                }
            }
        }

        // Leaving the drawer puts the chips back on All and closes a folder.
        val baseState = context.findClass(BASE_STATE)
        val allApps = context.findClass(LAUNCHER_STATE)?.let { runCatching { Reflect.field(it, ALL_APPS)?.get(null) }.getOrNull() }
        val stateHost = context.findClass(QUICKSTEP_LAUNCHER) ?: context.findClass(LAUNCHER)
        val settled = if (baseState != null && stateHost != null) Reflect.method(stateHost, "onStateSetEnd", baseState) else null
        if (settled != null && allApps != null) {
            context.xposed.hook(settled).intercept { chain ->
                chain.proceed().also {
                    if (chain.getArg(0) !== allApps) {
                        panel.dismiss()
                        if (model.selected != DrawerTabs.ALL) select(DrawerTabs.ALL, animate = false)
                    }
                }
            }
        } else {
            context.logger.warn("App drawer: leaving the drawer cannot be noticed; a chosen tab stays chosen")
        }
    }

    /** The Mode whose own organization the drawer shows now, or null for everywhere's. */
    private fun ownMode(): String? = ModeOverrides.drawerOrganizationMode?.takeIf { !modeStore.read(it).isEmpty }

    /** Opens Organize apps over the drawer from [view], on the organization the drawer shows. */
    private fun openOrganize(context: FeatureContext, view: View) {
        val strings = context.moduleResources ?: return
        val preferences = LauncherSettings.preferences(context.appContext)
        val mode = ownMode()
        val modes = mode?.let { listOf(FocusMode(it, SharedPreferencesFocusStore(preferences).nameOf(it).orEmpty(), isActive = true)) }.orEmpty()
        PageHost.open(view.context, strings.getString(R.string.drawer_org_title)) { screen ->
            runCatching { DrawerOrganizeScreen(DrawerUi(screen, strings), preferences, modes, context.logger, initialMode = mode).show() }
                .onFailure { context.logger.warn("App drawer: Organize apps could not be opened", it) }
        }
    }

    /**
     * An app's icon as the drawer draws it, from the launcher's own entry: `ItemInfoWithIcon.bitmap` drawn
     * through `BitmapInfo.newIcon(Context, 0, null)`, which applies the home screen's icon shape (the stored
     * bitmap has none); null where it cannot be. Read when a chip's menu opens, never on a frame.
     */
    private class ChipIcons(private val context: FeatureContext) {
        private val members: Pair<Field, Method>? by lazy {
            runCatching {
                val shape = requireNotNull(context.findClass(ICON_SHAPE))
                Reflect.declaredField(requireNotNull(context.findClass(ITEM_INFO_WITH_ICON)), "bitmap") to
                    requireNotNull(Reflect.method(requireNotNull(context.findClass(BITMAP_INFO)), "newIcon", Context::class.java, Int::class.javaPrimitiveType!!, shape))
            }.onFailure { context.logger.warn("App drawer: a chip menu shows no app icons", it) }.getOrNull()
        }

        fun of(app: Any): Drawable? {
            val (bitmap, newIcon) = members ?: return null
            return runCatching { bitmap.get(app)?.let { newIcon.invoke(it, context.appContext, 0, null) } as? Drawable }.getOrNull()
        }
    }

    private fun categoryName(strings: Resources?, category: DrawerCategory): String {
        val id = when (category) {
            DrawerCategory.GAMES -> R.string.drawer_hooks_category_games
            DrawerCategory.FINANCE -> R.string.drawer_hooks_category_finance
            DrawerCategory.SOCIAL -> R.string.drawer_hooks_category_social
            DrawerCategory.SHOPPING -> R.string.drawer_hooks_category_shopping
            DrawerCategory.PRODUCTIVITY -> R.string.drawer_hooks_category_productivity
        }
        return strings?.getString(id) ?: category.key
    }

    private companion object {
        const val APPS_LIST = "com.android.launcher3.allapps.AlphabeticalAppsList"
        const val ADAPTER_HOLDER = "com.android.launcher3.allapps.ActivityAllAppsContainerView\$AdapterHolder"
        const val APP_INFO = "com.android.launcher3.model.data.AppInfo"
        const val ITEM_INFO = "com.android.launcher3.model.data.ItemInfo"
        const val ITEM_INFO_WITH_ICON = "com.android.launcher3.model.data.ItemInfoWithIcon"
        const val BITMAP_INFO = "com.android.launcher3.icons.BitmapInfo"
        const val ICON_SHAPE = "com.android.launcher3.icons.IconShape"
        const val APP_INFO_COMPARATOR = "com.android.launcher3.allapps.AppInfoComparator"
        const val LAUNCHER = "com.android.launcher3.Launcher"
        const val QUICKSTEP_LAUNCHER = "com.android.launcher3.uioverrides.QuickstepLauncher"
        const val LAUNCHER_STATE = "com.android.launcher3.LauncherState"
        const val BASE_STATE = "com.android.launcher3.statemanager.BaseState"
        const val ALL_APPS = "ALL_APPS"
        const val ON_RESUME = "onResume"

        /** `AdapterHolder.MAIN`: the personal list's holder (work is 1, search 2). */
        const val MAIN_HOLDER = 0

        /** The one letter of the fast scroller when the order is not A to Z. */
        const val FLAT_SECTION = "•"
    }
}

/** The categories asset: well-known packages Android files under no category, read once. */
internal object DrawerCategoryAsset {

    const val FILE = "drawer_categories.json"

    fun load(resources: Resources?): DrawerCategoryData = runCatching {
        resources!!.assets.open(FILE).bufferedReader().use { DrawerCategoryData.read(it.readText()) }
    }.getOrDefault(DrawerCategoryData.NONE)
}
