package my.github.MrxSiN.pixellauncherevolved.feature.backup

import my.github.MrxSiN.pixellauncherevolved.catalog.BoolSetting
import my.github.MrxSiN.pixellauncherevolved.catalog.FeatureCatalog
import my.github.MrxSiN.pixellauncherevolved.catalog.IntSetting
import my.github.MrxSiN.pixellauncherevolved.catalog.LayoutMode
import my.github.MrxSiN.pixellauncherevolved.catalog.Settings
import my.github.MrxSiN.pixellauncherevolved.feature.apps.HiddenAppsStore
import my.github.MrxSiN.pixellauncherevolved.feature.drawer.DrawerBackup
import my.github.MrxSiN.pixellauncherevolved.feature.drawer.DrawerFolder
import my.github.MrxSiN.pixellauncherevolved.feature.drawer.DrawerOrganization
import my.github.MrxSiN.pixellauncherevolved.feature.drawer.DrawerOrganizationStore
import my.github.MrxSiN.pixellauncherevolved.feature.drawer.DrawerOrganizations
import my.github.MrxSiN.pixellauncherevolved.feature.drawer.DrawerSort
import my.github.MrxSiN.pixellauncherevolved.feature.drawer.DrawerTab
import my.github.MrxSiN.pixellauncherevolved.feature.search.WebSearchAppStore
import my.github.MrxSiN.pixellauncherevolved.icons.FakePreferences
import my.github.MrxSiN.pixellauncherevolved.icons.IconOverride
import my.github.MrxSiN.pixellauncherevolved.icons.IconSourceSettings
import my.github.MrxSiN.pixellauncherevolved.icons.IconOverrideStore
import my.github.MrxSiN.pixellauncherevolved.settings.SettingsStore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsBackupTest {

    private val settings = FakeSettings()
    private val hidden = FakeHiddenApps()
    private val web = FakeWebSearchApp()
    private val preferences = FakePreferences()
    private val icons = IconSourceSettings(preferences)
    private val overrides = IconOverrideStore(preferences)
    private val tweaks = TweakStores(settings, hidden, web, icons, overrides)

    @Test
    fun `every switch in the catalogue has a name in the file`() {
        for (entry in FeatureCatalog.entries) {
            assertTrue("${entry.setting.key} is not written", entry.setting in SettingsBackupFormat.SWITCHES.values)
        }
    }

    @Test
    fun `a snapshot survives being written and read back`() {
        settings.put(Settings.HOME_BLUR_WALLPAPER, true)
        settings.put(Settings.HOME_BLUR_STRENGTH, 73)
        settings.put(Settings.APP_DRAWER_SEARCH_HIDE_WEB, true)
        settings.put(Settings.TASKBAR_ONLY, true)
        settings.put(Settings.DOCK_HIDDEN, true)
        settings.put(Settings.DOCK_ICONS, 3)
        settings.put(Settings.GRID_COLUMNS, 5)
        settings.put(Settings.GRID_ROWS, 7)
        settings.put(Settings.GRID_ICON_SIZE, 115)
        settings.put(Settings.GRID_SPACING_Y, -1)
        settings.put(Settings.APP_DRAWER_COLUMNS, 5)
        hidden.hide(setOf("com.example.b", "com.example.a"))
        web.choose("org.mozilla.firefox")
        settings.put(Settings.ICONS_USE_PACK, true)
        icons.choose("com.example.pack")
        overrides.replace(
            listOf(
                IconOverride("com.example.a", "com.example.a.Main", 0, "a_icon", "com.example.pack"),
                IconOverride("com.example.a", "com.example.a.Main", 10, null),
            ),
        )
        val before = tweaks.snapshot()

        val after = SettingsBackupFormat.read(SettingsBackupFormat.write(before))

        assertEquals(before, after)
        assertEquals(LayoutMode.TASKBAR_ONLY, after.layoutMode)
    }

    @Test
    fun `the file reads the way the settings do`() {
        settings.put(Settings.HOME_BLUR_WALLPAPER, true)

        val text = SettingsBackupFormat.write(tweaks.snapshot())

        assertTrue(text.contains("\"version\": 1"))
        assertTrue(text.contains("\"blur\": true"))
        assertTrue(text.contains("\"blurStrength\": 0.5"))
        assertTrue(text.contains("\"layoutMode\": \"default\""))
    }

    @Test
    fun `a name the file leaves out takes its default`() {
        val snapshot = SettingsBackupFormat.read("""{"version": 1, "hideWebSearch": true, "blurStrength": 0.2}""")

        assertEquals(true, snapshot.switches[Settings.APP_DRAWER_SEARCH_HIDE_WEB])
        assertEquals(Settings.OVERVIEW_BUBBLE_BUTTON.default, snapshot.switches[Settings.OVERVIEW_BUBBLE_BUTTON])
        assertEquals(20, snapshot.blurStrength)
        assertEquals(0, snapshot.dockIcons)
        assertEquals(LayoutMode.DEFAULT, snapshot.layoutMode)
        assertEquals(null, snapshot.webSearchApp)
        // A file from before icon packs leaves icons to the system.
        assertEquals(false, snapshot.useIconPack)
        assertEquals(null, snapshot.iconPack)
        assertEquals(emptyList<IconOverride>(), snapshot.iconOverrides)
        // A file from before Grid & size leaves the grid to the launcher.
        assertEquals(Settings.GRID.associateWith { it.default }, snapshot.grid)
    }

    @Test
    fun `grid values out of range are held to the setting's range`() {
        val snapshot = SettingsBackupFormat.read("""{"version": 1, "grid": {"columns": 99, "spacingX": -7, "iconSize": 115}}""")

        assertEquals(Settings.GRID_COLUMNS.range.last, snapshot.grid[Settings.GRID_COLUMNS])
        assertEquals(-1, snapshot.grid[Settings.GRID_SPACING_X])
        assertEquals(115, snapshot.grid[Settings.GRID_ICON_SIZE])
        assertEquals(0, snapshot.grid[Settings.GRID_ROWS])
    }

    @Test
    fun `restoring icons raises the generation so the launcher redraws them`() {
        val before = icons.generation()

        tweaks.restore(SettingsSnapshot.DEFAULTS.copy(useIconPack = true, iconPack = "com.example.pack"))

        assertTrue(icons.generation() > before)
        assertEquals("com.example.pack", icons.pack())
    }

    private val drawerTweaks = TweakStores(settings, hidden, web, icons, overrides, drawer = DrawerBackup(preferences))
    private val drawerStore = DrawerOrganizationStore(preferences)

    private val everywhere = DrawerOrganization(
        sort = DrawerSort.MANUAL,
        folders = listOf(DrawerFolder("f1", "Work", listOf("com.a", "com.b"), 0xFF336699.toInt()), DrawerFolder("f2", "Dynamic", listOf("com.c"))),
        tabs = listOf(DrawerTab("t1", "Daily", listOf("com.a"))),
        smartCategories = true,
        order = listOf("folder:f1", "com.d"),
        categoryOverrides = mapOf("com.e" to "finance", "com.f" to DrawerOrganization.NO_CATEGORY),
    )
    private val gaming = DrawerOrganization(folders = listOf(DrawerFolder("f1", "Play", listOf("com.g"))))

    @Test
    fun `drawer organizations survive being written and read back, a Mode's own empty one included`() {
        drawerStore.write(everywhere)
        drawerStore.write(gaming, "mode1")
        preferences.edit().putString(DrawerOrganizationStore.keyOf("mode2"), "{\"version\":1}").apply()
        val before = drawerTweaks.snapshot()

        val after = SettingsBackupFormat.read(SettingsBackupFormat.write(before))

        assertEquals(before, after)
        assertEquals(everywhere, after.drawerOrganization.everywhere)
        assertEquals(mapOf("mode1" to gaming, "mode2" to DrawerOrganization.NONE), after.drawerOrganization.modes)
    }

    @Test
    fun `the file keeps drawer organizations under one optional name`() {
        drawerStore.write(everywhere)

        val text = SettingsBackupFormat.write(drawerTweaks.snapshot())

        assertTrue(text.contains("\"drawerOrganization\""))
        assertTrue(text.contains("\"everywhere\""))
        assertTrue(text.contains("\"modes\""))
        assertTrue(text.contains("\"version\": 1"))
    }

    @Test
    fun `a file from before drawer organizations still imports and has none`() {
        val older = org.json.JSONObject(SettingsBackupFormat.write(SettingsSnapshot.DEFAULTS)).apply { remove("drawerOrganization") }
        val snapshot = SettingsBackupFormat.read(older.toString())

        assertEquals(DrawerOrganizations(), snapshot.drawerOrganization)
        assertEquals(DrawerOrganizations(), SettingsBackupFormat.read("""{"version": 1, "hideWebSearch": true}""").drawerOrganization)
    }

    @Test
    fun `a drawer part that is malformed keeps what is readable`() {
        val snapshot = SettingsBackupFormat.read(
            """{"version": 1, "drawerOrganization": {"everywhere": "no", "modes": {"a": 5, "": {"version": 1}, "b": {"version": 9}, "c": {"version": 1, "sort": "usage"}}}}""",
        )

        assertEquals(DrawerOrganization.NONE, snapshot.drawerOrganization.everywhere)
        assertEquals(setOf("c"), snapshot.drawerOrganization.modes.keys)
        assertEquals(DrawerSort.USAGE, snapshot.drawerOrganization.modes.getValue("c").sort)
    }

    @Test
    fun `restoring replaces the organizations that are stored`() {
        drawerStore.write(gaming)
        drawerStore.write(gaming, "old")
        drawerStore.write(gaming, "kept")

        drawerTweaks.restore(
            SettingsSnapshot.DEFAULTS.copy(drawerOrganization = DrawerOrganizations(everywhere, mapOf("kept" to everywhere, "empty" to DrawerOrganization.NONE))),
        )

        assertEquals(everywhere, drawerStore.read())
        assertEquals(setOf("kept", "empty"), drawerStore.modes().keys)
        assertEquals(everywhere, drawerStore.modes().getValue("kept"))
        assertEquals(DrawerOrganization.NONE, drawerStore.modes().getValue("empty"))
    }

    @Test
    fun `reset takes every drawer organization away`() {
        drawerStore.write(everywhere)
        drawerStore.write(gaming, "mode1")

        drawerTweaks.reset()

        assertEquals(DrawerOrganizations(), drawerTweaks.snapshot().drawerOrganization)
        assertEquals(SettingsSnapshot.DEFAULTS, drawerTweaks.snapshot())
    }

    @Test(expected = BackupException::class)
    fun `something that is not JSON is refused`() {
        SettingsBackupFormat.read("not a backup")
    }

    @Test
    fun `a file from a newer format is refused as newer`() {
        val reason = runCatching { SettingsBackupFormat.read("""{"version": 2}""") }
            .exceptionOrNull()
            .let { (it as BackupException).reason }

        assertEquals(BackupException.Reason.NEWER_VERSION, reason)
    }

    @Test
    fun `restoring a layout mode switches the others off`() {
        settings.put(Settings.TABLET_MODE, true)

        tweaks.restore(SettingsSnapshot.DEFAULTS.copy(layoutMode = LayoutMode.OVERVIEW_ONLY))

        assertTrue(settings[Settings.OVERVIEW_ONLY])
        assertFalse(settings[Settings.TABLET_MODE])
    }

    @Test
    fun `reset puts every tweak back`() {
        settings.put(Settings.OVERVIEW_HIDE_SELECT, true)
        settings.put(Settings.HOME_BLUR_STRENGTH, 10)
        hidden.hide(setOf("com.example.a"))
        web.choose("org.mozilla.firefox")
        settings.put(Settings.ICONS_USE_PACK, true)
        icons.choose("com.example.pack")
        overrides.replace(listOf(IconOverride("com.example.a", "com.example.a.Main", 0, null)))
        settings.put(Settings.GRID_ROWS, 7)
        settings.put(Settings.GRID_ICON_SIZE, 85)

        tweaks.reset()

        assertEquals(SettingsSnapshot.DEFAULTS, tweaks.snapshot())
    }
}

internal class FakeSettings : SettingsStore {
    private val values = mutableMapOf<String, Any>()

    override fun get(setting: BoolSetting): Boolean = values[setting.key] as? Boolean ?: setting.default

    override fun get(setting: IntSetting): Int = values[setting.key] as? Int ?: setting.default

    override fun put(setting: BoolSetting, value: Boolean) {
        values[setting.key] = value
    }

    override fun put(setting: IntSetting, value: Int) {
        values[setting.key] = value
    }
}

internal class FakeHiddenApps : HiddenAppsStore {
    private var apps = emptySet<String>()

    override fun hidden(): Set<String> = apps

    override fun hide(packageNames: Set<String>) {
        apps = packageNames
    }
}

internal class FakeWebSearchApp : WebSearchAppStore {
    private var chosen: String? = null

    override fun chosen(): String? = chosen

    override fun choose(packageName: String?) {
        chosen = packageName
    }
}
