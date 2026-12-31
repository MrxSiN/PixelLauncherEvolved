package my.github.MrxSiN.pixellauncherevolved.focus

import android.content.SharedPreferences

import my.github.MrxSiN.pixellauncherevolved.labels.AppLabels
import my.github.MrxSiN.pixellauncherevolved.wallpaper.PageWallpaperStore

/**
 * What the Modes that are on change besides their pages: hidden apps, search
 * groups and the icon pack.
 *
 * Each kind is picked by the same rule as Mode pages ([FocusPlan.winner]): of
 * the Modes that are on and set that kind, the one that came on last. Worked
 * out only when the Modes are read or a Mode's settings are saved, never per
 * app or per frame; the hooks read the fields alone. Unknown Modes (no read
 * yet, or a failed one) leave every field at the everywhere setting: hiding is
 * not a security boundary, and showing an app is the safe mistake.
 */
object ModeOverrides {

    /** The Mode whose hidden apps ([HIDDEN_APPS_KEY]) apply, if any. */
    @Volatile
    var modeId: String? = null
        private set

    /**
     * Search groups the winning Mode hides on top of the everywhere switches,
     * as those switches' keys ([SEARCH_KEY]).
     */
    @Volatile
    var searchHidden: Set<String> = emptySet()
        private set

    /** The winning Mode's icon pack ([ICON_PACK_KEY]): a package, [SYSTEM_ICONS], or null to follow the everywhere choice. */
    @Volatile
    var iconPack: String? = null
        private set

    /** Packages the winning Mode puts at the top of the drawer ([DRAWER_APPS_KEY]), under [drawerTitle]. */
    @Volatile
    var drawerApps: Set<String> = emptySet()
        private set

    /** That Mode's name, as last read from Settings, or null when no Mode puts apps there. */
    @Volatile
    var drawerTitle: String? = null
        private set

    /**
     * The Mode whose own drawer organization applies (`focus_drawer_org_<modeId>`), or null for the
     * everywhere one ([my.github.MrxSiN.pixellauncherevolved.feature.drawer.DrawerOrganizationStore]).
     */
    @Volatile
    var drawerOrganizationMode: String? = null
        private set

    /** The winning Mode's own wallpaper ([PageWallpaperStore.MODE]) as stored, or null for none. */
    @Volatile
    var wallpaper: String? = null
        private set

    /** Told on any thread when [wallpaper] changes, so the picture can cross-fade. */
    @Volatile
    var onWallpaperChanged: (() -> Unit)? = null

    /** The winning Mode's wallpaper blur in percent ([BLUR_KEY]), 0 for none, or null to follow the everywhere setting. */
    @Volatile
    var blur: Int? = null
        private set

    /** The colour the winning Mode lays over the home screen ([SHADE_KEY]), as ARGB; 0 for none. */
    @Volatile
    var shade: Int = 0
        private set

    /** Whether the winning Mode puts At a Glance on every home screen ([GLANCE_KEY]), or null to follow Home settings. */
    @Volatile
    var glanceEveryScreen: Boolean? = null
        private set

    /** The home screen the winning Mode puts At a Glance on ([GLANCE_KEY] holding a screen id), or null for the first. */
    @Volatile
    var glanceScreen: Int? = null
        private set

    /**
     * Told on any thread when [glanceEveryScreen] changes after a Mode's settings are
     * saved. Not told when it changes with the Modes that are on: the Mode pages
     * feature binds the workspace again for that already.
     */
    @Volatile
    var onGlanceChanged: (() -> Unit)? = null

    /** Surfaces ([AppLabels.HIDE_HOME] and the rest) whose labels the winning Mode leaves off ([LABELS_KEY]); -1 to follow the everywhere switches. */
    @Volatile
    var labels: Int = -1
        private set

    /** Told on any thread when [labels] changes, so icons can be bound again. */
    @Volatile
    var onLabelsChanged: (() -> Unit)? = null

    /**
     * Binds the loaded workspace again (`rebindCallbacks`), on the main thread; false when it
     * could not. Set by the Mode pages feature, for overrides applied when an icon is bound.
     */
    @Volatile
    var rebindWorkspace: (() -> Boolean)? = null

    @Volatile
    private var active: Map<String, Long> = emptyMap()

    /** The Modes that were on at the last read, for what follows Modes without being one of these settings. */
    val activeModes: Set<String> get() = active.keys

    /** Each told on any thread when [activeModes] changes: widget stacks and At a Glance both follow. */
    val onActiveChanged = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

    /** Told on any thread when [shade] changes, so the home state can be applied again. */
    @Volatile
    var onShadeChanged: (() -> Unit)? = null

    /** Told on any thread when [modeId] or the drawer section changes, so the drawer can be rebuilt. */
    @Volatile
    var onChanged: (() -> Unit)? = null

    /** Told on any thread when [blur] changes, so the wallpaper can be blurred again. */
    @Volatile
    var onBlurChanged: (() -> Unit)? = null

    /** Told on any thread when [iconPack] changes, so icons can be redrawn. */
    @Volatile
    var onIconsChanged: (() -> Unit)? = null

    fun update(preferences: SharedPreferences, active: Map<String, Long>) {
        val changed = active.keys != this.active.keys
        this.active = active
        recompute(preferences, saved = false)
        if (changed) for (listener in onActiveChanged) listener()
    }

    /** After a Mode's settings are saved ([saved]): it may now change something, or nothing. */
    fun recompute(preferences: SharedPreferences, saved: Boolean = true) {
        val all = preferences.all
        val priority = SharedPreferencesFocusStore(preferences).priority()
        fun winner(prefix: String) = FocusPlan.winner(candidates(all, prefix), priority, active)

        searchHidden = winner(SEARCH_KEY)?.let { (all[SEARCH_KEY + it] as? String).orEmpty().split(',').filterTo(HashSet()) { k -> k.isNotBlank() } }
            ?: emptySet()

        val pack = winner(ICON_PACK_KEY)?.let { all[ICON_PACK_KEY + it] as? String }
        if (pack != iconPack) {
            iconPack = pack
            onIconsChanged?.invoke()
        }

        val wallpaperNow = winner(PageWallpaperStore.MODE)?.let { all[PageWallpaperStore.MODE + it] as? String }
        if (wallpaperNow != wallpaper) {
            wallpaper = wallpaperNow
            onWallpaperChanged?.invoke()
        }

        val blurNow = winner(BLUR_KEY)?.let { (all[BLUR_KEY + it] as? String)?.toIntOrNull()?.coerceIn(0, 100) }
        if (blurNow != blur) {
            blur = blurNow
            onBlurChanged?.invoke()
        }

        val shadeNow = winner(SHADE_KEY)?.let { (all[SHADE_KEY + it] as? String)?.toLongOrNull(16)?.toInt() } ?: 0
        if (shadeNow != shade) {
            shade = shadeNow
            onShadeChanged?.invoke()
        }

        val glanceValue = winner(GLANCE_KEY)?.let { all[GLANCE_KEY + it] as? String }
        val glanceNow = glanceValue?.let { it == GLANCE_EVERY_SCREEN }
        val glanceScreenNow = glanceValue?.toIntOrNull()
        if (glanceNow != glanceEveryScreen || glanceScreenNow != glanceScreen) {
            glanceEveryScreen = glanceNow
            glanceScreen = glanceScreenNow
            if (saved) onGlanceChanged?.invoke()
        }

        val labelsNow = winner(LABELS_KEY)?.let { (all[LABELS_KEY + it] as? String)?.toIntOrNull()?.and(LABEL_SURFACES) } ?: -1
        if (labelsNow != labels) {
            labels = labelsNow
            AppLabels.setModeSurfaces(labelsNow)
            onLabelsChanged?.invoke()
        }

        val drawerMode = winner(DRAWER_APPS_KEY)
        val apps = drawerMode?.let { (all[DRAWER_APPS_KEY + it] as? String).orEmpty().split(',').filterTo(HashSet()) { p -> p.isNotBlank() } }
            ?: emptySet()
        val title = drawerMode?.let { SharedPreferencesFocusStore(preferences).nameOf(it) }
        val orgMode = winner(DRAWER_ORG_KEY)
        val drawerChanged = apps != drawerApps || title != drawerTitle || orgMode != drawerOrganizationMode
        drawerOrganizationMode = orgMode
        drawerApps = apps
        drawerTitle = title

        val next = winner(HIDDEN_APPS_KEY)
        if (next == modeId && !drawerChanged) return
        modeId = next
        onChanged?.invoke()
    }

    private fun candidates(all: Map<String, *>, prefix: String): Set<String> =
        all.mapNotNullTo(HashSet()) { (key, value) ->
            key.removePrefix(prefix).takeIf { it != key && (value as? String).orEmpty().isNotBlank() }
        }

    /** `focus_hidden_apps_<modeId>`: comma-separated packages that Mode hides. */
    const val HIDDEN_APPS_KEY = "focus_hidden_apps_"

    /** `focus_search_hide_<modeId>`: comma-separated keys of the search switches that Mode turns off. */
    const val SEARCH_KEY = "focus_search_hide_"

    /** `focus_icon_pack_<modeId>`: the icon pack's package, or [SYSTEM_ICONS]. */
    const val ICON_PACK_KEY = "focus_icon_pack_"

    /** `focus_drawer_apps_<modeId>`: comma-separated packages that Mode shows at the top of All apps. */
    const val DRAWER_APPS_KEY = "focus_drawer_apps_"

    /** `focus_drawer_org_<modeId>`: that Mode's drawer organization, as JSON. */
    const val DRAWER_ORG_KEY = "focus_drawer_org_"

    /** `focus_blur_<modeId>`: the wallpaper blur in percent while that Mode wins, as text; 0 for none. */
    const val BLUR_KEY = "focus_blur_"

    /** `focus_shade_<modeId>`: ARGB in hex laid over the home screen while that Mode wins (dim or tint). */
    const val SHADE_KEY = "focus_shade_"

    /**
     * `focus_glance_<modeId>` while that Mode wins: [GLANCE_EVERY_SCREEN], or the id of the one home
     * screen that shows At a Glance. Any other value (an older "main") means the Mode's first page.
     */
    const val GLANCE_KEY = "focus_glance_"
    const val GLANCE_EVERY_SCREEN = "all"

    /** `focus_labels_<modeId>`: the surfaces whose labels that Mode leaves off, as a decimal bit set; "0" shows them all. */
    const val LABELS_KEY = "focus_labels_"

    private const val LABEL_SURFACES = AppLabels.HIDE_HOME or AppLabels.HIDE_DRAWER or AppLabels.HIDE_FOLDER

    /** A Mode's icon pack value meaning the system's own icons. */
    const val SYSTEM_ICONS = ":system"
}
