package my.github.MrxSiN.pixellauncherevolved.feature.backup

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

import kotlin.math.roundToInt

import my.github.MrxSiN.pixellauncherevolved.catalog.BoolSetting
import my.github.MrxSiN.pixellauncherevolved.catalog.LayoutMode
import my.github.MrxSiN.pixellauncherevolved.catalog.Settings
import my.github.MrxSiN.pixellauncherevolved.feature.drawer.DrawerOrganization
import my.github.MrxSiN.pixellauncherevolved.feature.drawer.DrawerOrganizationFormat
import my.github.MrxSiN.pixellauncherevolved.feature.drawer.DrawerOrganizations
import my.github.MrxSiN.pixellauncherevolved.icons.IconOverride
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceChoices
import my.github.MrxSiN.pixellauncherevolved.labels.AppLabel
import my.github.MrxSiN.pixellauncherevolved.labels.AppLabelFormat

/**
 * A [SettingsSnapshot] as a JSON file a person can keep, read and move.
 *
 * ```
 * {
 *   "version": 1,
 *   "blur": true,
 *   "blurStrength": 0.5,
 *   "hideWebSearch": true,
 *   "overviewClearAll": true,
 *   "layoutMode": "taskbarOnly",
 *   ...
 * }
 * ```
 *
 * The names are this file's own rather than the stored keys, so a stored key
 * can be renamed without breaking a backup. A name the file leaves out takes
 * its default, because the file is the whole configuration; a name this version
 * does not know is ignored, so a file from a newer module of the same format
 * version still imports.
 *
 * A preset ([Preset]) is the same file holding only some sections' names, with `"preset": {name,
 * note, sections}` and version 2: a module from before presets would give every missing name its
 * default, so it must refuse the file instead.
 */
object SettingsBackupFormat {

    const val VERSION: Int = 1
    const val PRESET_VERSION: Int = 2

    /** The file a switch is written under. Every catalogue switch has one; a test holds that. */
    val SWITCHES: Map<String, BoolSetting> = linkedMapOf(
        "blur" to Settings.HOME_BLUR_WALLPAPER,
        "pageWallpapers" to Settings.HOME_PAGE_WALLPAPERS,
        "modesHomeScreens" to Settings.FOCUS_HOME_SCREENS,
        "glanceAllScreens" to Settings.HOME_GLANCE_ALL_SCREENS,
        "updateCheck" to Settings.UPDATE_CHECK,
        "widgetStacks" to Settings.WIDGET_STACKS,
        "widgetStacksSideways" to Settings.WIDGET_STACKS_SIDEWAYS,
        "widgetStacksRemember" to Settings.WIDGET_STACKS_REMEMBER,
        "widgetStacksSmartRotate" to Settings.WIDGET_STACKS_SMART_ROTATE,
        "widgetStacksPromote" to Settings.WIDGET_STACKS_PROMOTE,
        "doubleTapToSleep" to Settings.HOME_DOUBLE_TAP_TO_SLEEP,
        "statusBarDoubleTapToSleep" to Settings.STATUS_BAR_DOUBLE_TAP_TO_SLEEP,
        "searchBarOpensAppSearch" to Settings.HOME_SEARCH_OPENS_DRAWER,
        "hideDock" to Settings.DOCK_HIDDEN,
        "dockMovesToHome" to Settings.DOCK_MOVE_TO_HOME,
        "appLabelsHomeOnly" to Settings.APP_LABELS_HOME_ONLY,
        "hideLabelsOnHome" to Settings.LABELS_HIDE_HOME,
        "hideLabelsInFolders" to Settings.LABELS_HIDE_FOLDERS,
        "hideLabelsInDrawer" to Settings.LABELS_HIDE_DRAWER,
        "hideWebSearch" to Settings.APP_DRAWER_SEARCH_HIDE_WEB,
        "hidePlayStore" to Settings.APP_DRAWER_SEARCH_HIDE_PLAY_STORE,
        "hideSearchInApps" to Settings.APP_DRAWER_SEARCH_HIDE_SEARCH_IN_APPS,
        "overviewBubble" to Settings.OVERVIEW_BUBBLE_BUTTON,
        "overviewSplitScreen" to Settings.OVERVIEW_SPLIT_BUTTON,
        "overviewClearAll" to Settings.OVERVIEW_CLEAR_ALL_IN_ACTIONS,
        "hideScreenshot" to Settings.OVERVIEW_HIDE_SCREENSHOT,
        "hideSelect" to Settings.OVERVIEW_HIDE_SELECT,
        "hideTaskbarAppDrawerButton" to Settings.OVERVIEW_HIDE_TASKBAR_ALL_APPS,
    )

    private val LAYOUT_MODES = mapOf(
        LayoutMode.DEFAULT to "default",
        LayoutMode.OVERVIEW_ONLY to "overviewOnly",
        LayoutMode.TASKBAR_ONLY to "taskbarOnly",
        LayoutMode.FULL_TABLET to "fullTablet",
    )

    private const val KEY_VERSION = "version"
    private const val KEY_PRESET = "preset"
    private const val KEY_PRESET_NAME = "name"
    private const val KEY_PRESET_NOTE = "note"
    private const val KEY_PRESET_SECTIONS = "sections"
    private const val KEY_BLUR_STRENGTH = "blurStrength"
    private const val KEY_DOCK_ICONS = "dockIcons"
    private const val KEY_STACK_INDICATOR = "widgetStacksIndicator"
    private const val KEY_LAYOUT_MODE = "layoutMode"
    private const val KEY_HIDDEN_APPS = "hiddenApps"
    private const val KEY_WEB_SEARCH_APP = "webSearchApp"
    private const val KEY_USE_ICON_PACK = "useIconPack"
    private const val KEY_ICON_PACK = "iconPack"
    private const val KEY_ICON_OVERRIDES = "iconOverrides"
    private const val KEY_GRID = "grid"
    private const val KEY_APP_LABELS = "appLabels"
    private const val KEY_GLANCE = "glance"
    private const val KEY_DRAWER = "drawerOrganization"
    private const val KEY_DRAWER_EVERYWHERE = "everywhere"
    private const val KEY_DRAWER_MODES = "modes"
    private const val KEY_GLANCE_ON = "on"
    private const val KEY_GLANCE_WHEN = "when"
    private const val KEY_GLANCE_ORDER = "order"
    private const val KEY_GLANCE_OPTIONS = "options"
    private const val KEY_LABEL_PROFILE = "profile"
    private const val KEY_LABEL_NAME = "name"
    private const val KEY_LABEL_HIDE_HOME = "hideHome"
    private const val KEY_LABEL_HIDE_DRAWER = "hideDrawer"

    /** Grid & size's values under `grid`, by this file's own names. */
    private val GRID = linkedMapOf(
        "columns" to Settings.GRID_COLUMNS,
        "rows" to Settings.GRID_ROWS,
        "iconSize" to Settings.GRID_ICON_SIZE,
        "spacingX" to Settings.GRID_SPACING_X,
        "spacingY" to Settings.GRID_SPACING_Y,
        "appDrawerColumns" to Settings.APP_DRAWER_COLUMNS,
    )
    private const val KEY_OVERRIDE_PACKAGE = "package"
    private const val KEY_OVERRIDE_CLASS = "class"
    private const val KEY_OVERRIDE_USER = "user"
    private const val KEY_OVERRIDE_DRAWABLE = "drawable"
    private const val KEY_OVERRIDE_PACK = "pack"
    private const val PERCENT = 100.0

    fun write(snapshot: SettingsSnapshot): String = toJson(snapshot).toString(INDENT)

    /** [preset]'s own sections and nothing else. */
    fun writePreset(preset: Preset): String {
        val json = toJson(preset.values)
        val kept = preset.sections.flatMapTo(HashSet()) { it.names }
        for (name in json.keys().asSequence().toList()) if (name !in kept) json.remove(name)
        json.put(KEY_VERSION, PRESET_VERSION)
        json.put(
            KEY_PRESET,
            JSONObject()
                .put(KEY_PRESET_NAME, preset.name)
                .put(KEY_PRESET_NOTE, preset.note)
                .put(KEY_PRESET_SECTIONS, JSONArray(preset.sections.sorted().map { it.key })),
        )
        return json.toString()
    }

    private fun toJson(snapshot: SettingsSnapshot): JSONObject = JSONObject().apply {
        put(KEY_VERSION, VERSION)
        for ((name, setting) in SWITCHES) put(name, snapshot.switches[setting] ?: setting.default)
        put(KEY_BLUR_STRENGTH, snapshot.blurStrength / PERCENT)
        put(KEY_DOCK_ICONS, snapshot.dockIcons)
        put(KEY_STACK_INDICATOR, snapshot.stackIndicator)
        put(KEY_LAYOUT_MODE, LAYOUT_MODES.getValue(snapshot.layoutMode))
        put(KEY_HIDDEN_APPS, JSONArray(snapshot.hiddenApps.sorted()))
        put(KEY_WEB_SEARCH_APP, snapshot.webSearchApp ?: JSONObject.NULL)
        put(KEY_USE_ICON_PACK, snapshot.useIconPack)
        put(KEY_ICON_PACK, snapshot.iconPack ?: JSONObject.NULL)
        put(KEY_ICON_OVERRIDES, writeOverrides(snapshot.iconOverrides))
        put(KEY_GRID, JSONObject().apply { for ((name, setting) in GRID) put(name, snapshot.grid[setting] ?: setting.default) })
        put(KEY_APP_LABELS, writeLabels(snapshot.appLabels))
        put(KEY_GLANCE, JSONObject().apply {
            put(KEY_GLANCE_ON, JSONArray(snapshot.glance.on.sorted()))
            put(KEY_GLANCE_WHEN, JSONObject(snapshot.glance.whens.toSortedMap() as Map<*, *>))
            put(KEY_GLANCE_ORDER, JSONArray(snapshot.glance.order))
            put(KEY_GLANCE_OPTIONS, JSONObject().apply {
                for ((id, named) in snapshot.glance.options.toSortedMap()) put(id, JSONObject(named.toSortedMap() as Map<*, *>))
            })
        })
        put(KEY_DRAWER, writeDrawer(snapshot.drawerOrganization))
    }

    /** `{"everywhere": {...}, "modes": {"<modeId>": {...}}}`, each organization as [DrawerOrganizationFormat] writes it. */
    private fun writeDrawer(organizations: DrawerOrganizations) = JSONObject().apply {
        put(KEY_DRAWER_EVERYWHERE, DrawerOrganizationFormat.toJson(organizations.everywhere))
        put(KEY_DRAWER_MODES, JSONObject().apply {
            for ((id, org) in organizations.modes.toSortedMap()) put(id, DrawerOrganizationFormat.toJson(org))
        })
    }

    /** A file without the part (from before it existed) reads as no organization; a Mode's entry that is not one is skipped. */
    private fun readDrawer(json: JSONObject?): DrawerOrganizations {
        json ?: return DrawerOrganizations()
        val modes = json.optJSONObject(KEY_DRAWER_MODES)
        val read = LinkedHashMap<String, DrawerOrganization>()
        for (id in modes?.keys()?.asSequence().orEmpty()) {
            if (read.size >= DrawerOrganizationFormat.MAX_GROUPS) break
            val entry = modes?.optJSONObject(id) ?: continue
            // A version this module cannot read would come back as an empty organization of its own.
            if (id.isBlank() || entry.optInt("version", -1) !in 1..DrawerOrganizationFormat.VERSION) continue
            read[id] = DrawerOrganizationFormat.fromJson(entry)
        }
        return DrawerOrganizations(json.optJSONObject(KEY_DRAWER_EVERYWHERE)?.let(DrawerOrganizationFormat::fromJson) ?: DrawerOrganization.NONE, read)
    }

    /** At a Glance content by source id; a missing or malformed part reads as its default. */
    private fun readGlance(json: JSONObject?): GlanceChoices {
        json ?: return GlanceChoices()
        fun strings(array: JSONArray?) = array?.let { (0 until it.length()).mapNotNull { i -> it.optString(i).takeIf(String::isNotBlank) } }.orEmpty()
        val whens = json.optJSONObject(KEY_GLANCE_WHEN)
        val options = json.optJSONObject(KEY_GLANCE_OPTIONS)
        return GlanceChoices(
            on = strings(json.optJSONArray(KEY_GLANCE_ON)).toSet(),
            whens = whens?.keys()?.asSequence()?.mapNotNull { id -> whens.optString(id).takeIf(String::isNotBlank)?.let { id to it } }?.toMap().orEmpty(),
            order = strings(json.optJSONArray(KEY_GLANCE_ORDER)),
            options = options?.keys()?.asSequence()?.mapNotNull { id ->
                val named = options.optJSONObject(id)?.let { n ->
                    n.keys().asSequence().mapNotNull { name -> n.optString(name).takeIf(String::isNotBlank)?.let { name to it } }.toMap()
                }.orEmpty()
                named.takeIf { it.isNotEmpty() }?.let { id to it }
            }?.toMap().orEmpty(),
        )
    }

    /** Labels by component and kind of profile; the user number stays on the device that wrote it. */
    private fun writeLabels(labels: List<PortableAppLabel>): JSONArray = JSONArray().apply {
        for ((profile, label) in labels.sortedWith(compareBy({ it.profile }, { it.label.packageName }, { it.label.className }))) {
            put(
                JSONObject().apply {
                    put(KEY_OVERRIDE_PACKAGE, label.packageName)
                    put(KEY_OVERRIDE_CLASS, label.className)
                    put(KEY_LABEL_PROFILE, profile)
                    put(KEY_LABEL_NAME, label.name ?: JSONObject.NULL)
                    put(KEY_LABEL_HIDE_HOME, label.hideHome)
                    put(KEY_LABEL_HIDE_DRAWER, label.hideDrawer)
                },
            )
        }
    }

    private fun readLabels(array: JSONArray?): List<PortableAppLabel> {
        if (array == null) return emptyList()
        val read = ArrayList<PortableAppLabel>(array.length())
        for (at in 0 until array.length()) {
            val entry = array.optJSONObject(at) ?: continue
            val packageName = entry.optString(KEY_OVERRIDE_PACKAGE)
            val className = entry.optString(KEY_OVERRIDE_CLASS)
            val profile = entry.optString(KEY_LABEL_PROFILE)
            if (packageName.isBlank() || className.isBlank() || profile.isBlank()) continue
            val label = AppLabel(
                packageName = packageName,
                className = className,
                userId = 0,
                name = if (entry.isNull(KEY_LABEL_NAME)) null else AppLabelFormat.normalize(entry.optString(KEY_LABEL_NAME)),
                hideHome = entry.optBoolean(KEY_LABEL_HIDE_HOME, false),
                hideDrawer = entry.optBoolean(KEY_LABEL_HIDE_DRAWER, false),
            )
            if (label.isCustom) read += PortableAppLabel(profile, label)
        }
        return read
    }

    /**
     * The chosen icons, by component and profile.
     *
     * Symbolic throughout: a package name, a class name, a profile number and a
     * drawable name, so a file read on another phone means what it says and
     * anything missing there falls back rather than failing. A profile number is
     * a device's own, so an override for a work or cloned app is written as one
     * and simply matches nothing on a phone whose profiles are numbered
     * differently; the personal profile is 0 everywhere.
     */
    private fun writeOverrides(overrides: List<IconOverride>): JSONArray =
        JSONArray().apply {
            for (override in overrides.sortedWith(compareBy({ it.userId }, { it.packageName }, { it.className }))) {
                put(
                    JSONObject().apply {
                        put(KEY_OVERRIDE_PACKAGE, override.packageName)
                        put(KEY_OVERRIDE_CLASS, override.className)
                        put(KEY_OVERRIDE_USER, override.userId)
                        put(KEY_OVERRIDE_DRAWABLE, override.drawable ?: JSONObject.NULL)
                        put(KEY_OVERRIDE_PACK, override.pack ?: JSONObject.NULL)
                    },
                )
            }
        }

    private fun readOverrides(array: JSONArray?): List<IconOverride>? {
        if (array == null) return null

        val read = ArrayList<IconOverride>(array.length())
        for (at in 0 until array.length()) {
            val entry = array.optJSONObject(at) ?: continue
            val packageName = entry.optString(KEY_OVERRIDE_PACKAGE)
            val className = entry.optString(KEY_OVERRIDE_CLASS)
            if (packageName.isBlank() || className.isBlank()) continue

            read += IconOverride(
                packageName = packageName,
                className = className,
                userId = entry.optInt(KEY_OVERRIDE_USER, 0),
                drawable = entry.optString(KEY_OVERRIDE_DRAWABLE)
                    .takeIf { !entry.isNull(KEY_OVERRIDE_DRAWABLE) && it.isNotBlank() },
                pack = entry.optString(KEY_OVERRIDE_PACK)
                    .takeIf { !entry.isNull(KEY_OVERRIDE_PACK) && it.isNotBlank() },
            )
        }
        return read
    }

    /** @throws BackupException when [text] is not a settings file this version can read. */
    fun read(text: String): SettingsSnapshot = open(text).snapshot

    /** A backup or a preset. @throws BackupException when [text] is neither, or a newer kind. */
    fun open(text: String): BackupFile {
        val json = try {
            JSONObject(text)
        } catch (error: JSONException) {
            throw BackupException(BackupException.Reason.NOT_A_BACKUP, error)
        } catch (error: StackOverflowError) {
            // The parser recurses: nothing this module writes nests deep enough for that.
            throw BackupException(BackupException.Reason.NOT_A_BACKUP, error)
        }
        val version = json.optInt(KEY_VERSION, -1)
        if (version < 1) throw BackupException(BackupException.Reason.NOT_A_BACKUP)
        val preset = json.optJSONObject(KEY_PRESET)
        if (version > PRESET_VERSION || (version == PRESET_VERSION && preset == null)) {
            throw BackupException(BackupException.Reason.NEWER_VERSION)
        }
        val snapshot = snapshotOf(json)
        if (version == VERSION) return BackupFile(snapshot, null)
        return presetOf(requireNotNull(preset), snapshot).let { BackupFile(it.values, it) }
    }

    /** Only the sections the preset names count, and of those only the ones this module knows. */
    private fun presetOf(json: JSONObject, snapshot: SettingsSnapshot): Preset {
        val named = json.optJSONArray(KEY_PRESET_SECTIONS)
        val sections = (0 until (named?.length() ?: 0)).mapNotNull { BackupSection.of(named?.optString(it)) }.toSet()
        if (sections.isEmpty()) throw BackupException(BackupException.Reason.NOT_A_BACKUP)
        val values = BackupSection.merge(SettingsSnapshot.DEFAULTS, snapshot, sections)
        return Preset(
            Preset.clean(json.optString(KEY_PRESET_NAME), Preset.MAX_NAME),
            Preset.clean(json.optString(KEY_PRESET_NOTE), Preset.MAX_NOTE),
            sections,
            values.copy(drawerOrganization = values.drawerOrganization.copy(modes = emptyMap())),
        )
    }

    private fun snapshotOf(json: JSONObject): SettingsSnapshot {
        val defaults = SettingsSnapshot.DEFAULTS
        val strength = Settings.HOME_BLUR_STRENGTH
        return SettingsSnapshot(
            switches = SWITCHES.entries.associate { (name, setting) -> setting to json.optBoolean(name, setting.default) },
            blurStrength = if (json.has(KEY_BLUR_STRENGTH)) {
                (json.optDouble(KEY_BLUR_STRENGTH, strength.default / PERCENT) * PERCENT).roundToInt().coerceIn(strength.range)
            } else {
                defaults.blurStrength
            },
            // Kept as written: the launcher applies a count only where the grid it
            // meets has room for more, so an impossible one reads as System.
            dockIcons = json.optInt(KEY_DOCK_ICONS, defaults.dockIcons).coerceIn(Settings.DOCK_ICONS.range),
            stackIndicator = json.optInt(KEY_STACK_INDICATOR, defaults.stackIndicator).coerceIn(Settings.WIDGET_STACKS_INDICATOR.range),
            layoutMode = LAYOUT_MODES.entries.firstOrNull { it.value == json.optString(KEY_LAYOUT_MODE) }?.key
                ?: defaults.layoutMode,
            hiddenApps = json.optJSONArray(KEY_HIDDEN_APPS)
                ?.let { array -> (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) } }
                ?.toSet()
                ?: defaults.hiddenApps,
            webSearchApp = json.optString(KEY_WEB_SEARCH_APP).takeIf { !json.isNull(KEY_WEB_SEARCH_APP) && it.isNotBlank() },
            useIconPack = json.optBoolean(KEY_USE_ICON_PACK, defaults.useIconPack),
            iconPack = json.optString(KEY_ICON_PACK).takeIf { !json.isNull(KEY_ICON_PACK) && it.isNotBlank() },
            iconOverrides = readOverrides(json.optJSONArray(KEY_ICON_OVERRIDES)) ?: defaults.iconOverrides,
            // Kept as written, within each setting's range; the import re-fits them to this phone.
            grid = json.optJSONObject(KEY_GRID).let { grid ->
                GRID.entries.associate { (name, setting) -> setting to (grid?.optInt(name, setting.default) ?: setting.default).coerceIn(setting.range) }
            },
            appLabels = readLabels(json.optJSONArray(KEY_APP_LABELS)),
            glance = readGlance(json.optJSONObject(KEY_GLANCE)),
            drawerOrganization = readDrawer(json.optJSONObject(KEY_DRAWER)),
        )
    }

    private const val INDENT = 2
}

/** What a file or a code held. [preset] is null for a full backup. */
data class BackupFile(val snapshot: SettingsSnapshot, val preset: Preset?)

class BackupException(val reason: Reason, cause: Throwable? = null) : Exception(reason.name, cause) {
    enum class Reason { NOT_A_BACKUP, NEWER_VERSION }
}
