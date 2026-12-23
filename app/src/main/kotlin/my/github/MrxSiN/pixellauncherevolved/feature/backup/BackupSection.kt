package my.github.MrxSiN.pixellauncherevolved.feature.backup

import androidx.annotation.StringRes

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.catalog.BoolSetting
import my.github.MrxSiN.pixellauncherevolved.catalog.FeatureCatalog
import my.github.MrxSiN.pixellauncherevolved.catalog.IntSetting
import my.github.MrxSiN.pixellauncherevolved.catalog.Settings

/**
 * A part of the settings a person can restore or share on its own.
 *
 * Every [SettingsSnapshot] value and every catalogue switch belongs to exactly one section, which a
 * test holds: a switch added later fails it until it is placed here.
 *
 * @param key how a preset names the section; stored, so never renamed.
 * @param values the names the section owns in a backup file, besides its switches'.
 * @param isPersonal names installed apps, so a new preset leaves it out unless asked.
 */
enum class BackupSection(
    val key: String,
    @param:StringRes val titleRes: Int,
    private val values: List<String>,
    val switches: List<BoolSetting>,
    val isPersonal: Boolean = false,
) {
    HOME_SCREEN(
        "homeScreen", R.string.backup_section_home_screen, listOf("blurStrength", "dockIcons"),
        listOf(
            Settings.HOME_BLUR_WALLPAPER, Settings.FOCUS_HOME_SCREENS, Settings.HOME_DOUBLE_TAP_TO_SLEEP,
            Settings.STATUS_BAR_DOUBLE_TAP_TO_SLEEP, Settings.HOME_SEARCH_OPENS_DRAWER, Settings.DOCK_HIDDEN,
            Settings.DOCK_MOVE_TO_HOME, Settings.HOME_PAGE_WALLPAPERS,
        ),
    ),
    GRID("grid", R.string.backup_section_grid, listOf("grid"), emptyList()),
    WIDGET_STACKS(
        "widgetStacks", R.string.backup_section_widget_stacks, listOf("widgetStacksIndicator"),
        listOf(
            Settings.WIDGET_STACKS, Settings.WIDGET_STACKS_SIDEWAYS, Settings.WIDGET_STACKS_REMEMBER,
            Settings.WIDGET_STACKS_SMART_ROTATE, Settings.WIDGET_STACKS_PROMOTE,
        ),
    ),
    GLANCE("glance", R.string.backup_section_glance, listOf("glance"), listOf(Settings.HOME_GLANCE_ALL_SCREENS)),
    ICONS_AND_LABELS(
        "iconsAndLabels", R.string.backup_section_icons, listOf("useIconPack", "iconPack", "iconOverrides", "appLabels"),
        listOf(Settings.APP_LABELS_HOME_ONLY, Settings.LABELS_HIDE_HOME, Settings.LABELS_HIDE_FOLDERS, Settings.LABELS_HIDE_DRAWER),
        isPersonal = true,
    ),
    APP_DRAWER(
        "appDrawer", R.string.backup_section_app_drawer, listOf("webSearchApp", "drawerOrganization"),
        listOf(
            Settings.APP_DRAWER_SEARCH_HIDE_WEB, Settings.APP_DRAWER_SEARCH_HIDE_PLAY_STORE,
            Settings.APP_DRAWER_SEARCH_HIDE_SEARCH_IN_APPS,
        ),
        isPersonal = true,
    ),
    HIDDEN_APPS("hiddenApps", R.string.backup_section_hidden_apps, listOf("hiddenApps"), emptyList(), isPersonal = true),
    OVERVIEW(
        "overview", R.string.backup_section_overview, emptyList(),
        listOf(
            Settings.OVERVIEW_BUBBLE_BUTTON, Settings.OVERVIEW_SPLIT_BUTTON, Settings.OVERVIEW_CLEAR_ALL_IN_ACTIONS,
            Settings.OVERVIEW_HIDE_SCREENSHOT, Settings.OVERVIEW_HIDE_SELECT,
        ),
    ),
    LAYOUT("layout", R.string.backup_section_layout, listOf("layoutMode"), listOf(Settings.OVERVIEW_HIDE_TASKBAR_ALL_APPS)),
    OTHER("other", R.string.backup_section_other, emptyList(), listOf(Settings.UPDATE_CHECK));

    /** Every name this section owns in a backup file. */
    val names: List<String>
        get() = values + switches.map { setting -> SettingsBackupFormat.SWITCHES.entries.first { it.value == setting }.key }

    /** [into] with this section's values taken from [from]. */
    private fun take(from: SettingsSnapshot, into: SettingsSnapshot): SettingsSnapshot {
        val base = into.copy(switches = into.switches + switches.associateWith { from.switches.of(it) })
        return when (this) {
            HOME_SCREEN -> base.copy(blurStrength = from.blurStrength, dockIcons = from.dockIcons)
            GRID -> base.copy(grid = from.grid)
            WIDGET_STACKS -> base.copy(stackIndicator = from.stackIndicator)
            GLANCE -> base.copy(glance = from.glance)
            ICONS_AND_LABELS -> base.copy(
                useIconPack = from.useIconPack,
                iconPack = from.iconPack,
                iconOverrides = from.iconOverrides,
                appLabels = from.appLabels,
            )
            APP_DRAWER -> base.copy(webSearchApp = from.webSearchApp, drawerOrganization = from.drawerOrganization)
            HIDDEN_APPS -> base.copy(hiddenApps = from.hiddenApps)
            LAYOUT -> base.copy(layoutMode = from.layoutMode)
            OVERVIEW, OTHER -> base
        }
    }

    /** What differs between [a] and [b] here, each as the name a person knows it by. */
    private fun differences(a: SettingsSnapshot, b: SettingsSnapshot): List<Int> {
        val found = ArrayList<Int>()
        for (setting in switches) {
            if (a.switches.of(setting) != b.switches.of(setting)) found += FeatureCatalog.entries.first { it.setting == setting }.titleRes
        }
        fun item(@StringRes name: Int, differs: Boolean) {
            if (differs) found += name
        }
        fun grid(setting: IntSetting) = (a.grid[setting] ?: setting.default) != (b.grid[setting] ?: setting.default)
        when (this) {
            HOME_SCREEN -> {
                item(R.string.backup_item_blur_strength, a.blurStrength != b.blurStrength)
                item(R.string.feature_dock_icons_title, a.dockIcons != b.dockIcons)
            }
            GRID -> {
                item(R.string.backup_item_columns, grid(Settings.GRID_COLUMNS))
                item(R.string.backup_item_rows, grid(Settings.GRID_ROWS))
                item(R.string.backup_item_icon_size, grid(Settings.GRID_ICON_SIZE))
                item(R.string.backup_item_spacing, grid(Settings.GRID_SPACING_X) || grid(Settings.GRID_SPACING_Y))
                item(R.string.backup_item_drawer_columns, grid(Settings.APP_DRAWER_COLUMNS))
            }
            WIDGET_STACKS -> item(R.string.backup_item_stack_dots, a.stackIndicator != b.stackIndicator)
            GLANCE -> {
                item(R.string.backup_item_glance_on, a.glance.on != b.glance.on)
                item(R.string.backup_item_glance_when, a.glance.whens != b.glance.whens)
                item(R.string.backup_item_glance_order, a.glance.order != b.glance.order)
                item(R.string.backup_item_glance_options, a.glance.options != b.glance.options)
            }
            ICONS_AND_LABELS -> {
                item(R.string.backup_item_icon_pack, a.useIconPack != b.useIconPack || a.iconPack != b.iconPack)
                item(R.string.backup_item_app_icons, a.iconOverrides.toSet() != b.iconOverrides.toSet())
                item(R.string.backup_item_app_names, a.appLabels.toSet() != b.appLabels.toSet())
            }
            APP_DRAWER -> {
                item(R.string.backup_item_web_app, a.webSearchApp != b.webSearchApp)
                item(R.string.backup_item_drawer_folders, a.drawerOrganization.everywhere != b.drawerOrganization.everywhere)
                item(R.string.backup_item_drawer_modes, a.drawerOrganization.modes != b.drawerOrganization.modes)
            }
            HIDDEN_APPS -> item(R.string.backup_section_hidden_apps, a.hiddenApps != b.hiddenApps)
            LAYOUT -> item(R.string.settings_group_layout_mode, a.layoutMode != b.layoutMode)
            OVERVIEW, OTHER -> Unit
        }
        return found
    }

    /** The apps (and icon pack) this section of [snapshot] names, to say which are not installed. */
    fun packagesIn(snapshot: SettingsSnapshot): Set<String> = when (this) {
        HIDDEN_APPS -> snapshot.hiddenApps
        ICONS_AND_LABELS -> buildSet {
            snapshot.iconOverrides.forEach { add(it.packageName) }
            snapshot.appLabels.forEach { add(it.label.packageName) }
            snapshot.iconPack?.takeIf { snapshot.useIconPack }?.let(::add)
        }
        APP_DRAWER -> buildSet {
            snapshot.webSearchApp?.let(::add)
            val organizations = listOf(snapshot.drawerOrganization.everywhere) + snapshot.drawerOrganization.modes.values
            for (organization in organizations) {
                organization.folders.forEach { addAll(it.apps) }
                organization.tabs.forEach { addAll(it.apps) }
            }
        }
        else -> emptySet()
    }

    /** One section's differences; [items] name them. */
    class Changes(val section: BackupSection, val items: List<Int>) {
        val count: Int get() = items.size
    }

    companion object {
        private fun Map<BoolSetting, Boolean>.of(setting: BoolSetting): Boolean = this[setting] ?: setting.default

        fun of(key: String?): BackupSection? = entries.firstOrNull { it.key == key }

        /** [current] with only [sections] replaced by [incoming]'s. */
        fun merge(current: SettingsSnapshot, incoming: SettingsSnapshot, sections: Set<BackupSection>): SettingsSnapshot =
            sections.fold(current) { into, section -> section.take(incoming, into) }

        /** What taking [incoming] would change, for each of [sections], in this enum's order. */
        fun changes(
            current: SettingsSnapshot,
            incoming: SettingsSnapshot,
            sections: Set<BackupSection> = entries.toSet(),
        ): List<Changes> = entries.filter { it in sections }.map { Changes(it, it.differences(current, incoming)) }

        /** Only a layout mode asks for the launcher to be restarted; everything else applies as it is written. */
        fun needsRestart(before: SettingsSnapshot, after: SettingsSnapshot): Boolean = before.layoutMode != after.layoutMode
    }
}
