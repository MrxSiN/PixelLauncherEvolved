package my.github.MrxSiN.pixellauncherevolved.feature.backup

import java.io.File
import java.lang.reflect.Modifier

import my.github.MrxSiN.pixellauncherevolved.catalog.FeatureCatalog
import my.github.MrxSiN.pixellauncherevolved.catalog.LayoutMode
import my.github.MrxSiN.pixellauncherevolved.catalog.Settings
import my.github.MrxSiN.pixellauncherevolved.feature.drawer.DrawerBackup
import my.github.MrxSiN.pixellauncherevolved.feature.drawer.DrawerFolder
import my.github.MrxSiN.pixellauncherevolved.feature.drawer.DrawerOrganization
import my.github.MrxSiN.pixellauncherevolved.feature.drawer.DrawerOrganizations
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceChoices
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlancePrefs
import my.github.MrxSiN.pixellauncherevolved.icons.FakePreferences
import my.github.MrxSiN.pixellauncherevolved.icons.IconOverride
import my.github.MrxSiN.pixellauncherevolved.icons.IconOverrideStore
import my.github.MrxSiN.pixellauncherevolved.icons.IconSourceSettings
import my.github.MrxSiN.pixellauncherevolved.labels.AppLabel
import my.github.MrxSiN.pixellauncherevolved.labels.AppLabelStore

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PresetTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val defaults = SettingsSnapshot.DEFAULTS
    private val shareable: Shareable = { _, option -> option == "unit" }

    private val mine = DrawerOrganization(folders = listOf(DrawerFolder("f1", "Work", listOf("com.work"))))

    /** Differs from the defaults in every value there is. */
    private val different = SettingsSnapshot(
        switches = FeatureCatalog.entries.associate { it.setting to !it.setting.default },
        blurStrength = 7,
        dockIcons = 3,
        layoutMode = LayoutMode.FULL_TABLET,
        hiddenApps = setOf("com.secret"),
        webSearchApp = "com.web",
        useIconPack = true,
        iconPack = "com.pack",
        iconOverrides = listOf(IconOverride("com.a", "com.a.Main", 0, "icon", "com.pack")),
        grid = Settings.GRID.associateWith { it.range.last },
        appLabels = listOf(PortableAppLabel("personal", AppLabel("com.a", "com.a.Main", 0, "Mine", false, false))),
        stackIndicator = 2,
        glance = GlanceChoices(
            on = setOf("note"),
            whens = mapOf("note" to "music"),
            order = listOf("note"),
            options = mapOf("note" to mapOf("text" to "Door code 1234", "unit" to "c")),
        ),
        drawerOrganization = DrawerOrganizations(mine, mapOf("modeSecret" to mine)),
    )

    @Test
    fun `every value belongs to exactly one section`() {
        val fields = SettingsSnapshot::class.java.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }
        for (field in fields) {
            field.isAccessible = true
            assertNotEquals("give ${field.name} a value in different", field.get(defaults), field.get(different))
            // Maps are shared out key by key, checked below.
            if (field.name == "switches" || field.name == "grid") continue
            val owners = BackupSection.entries.filter {
                field.get(BackupSection.merge(defaults, different, setOf(it))) != field.get(defaults)
            }
            assertEquals("${field.name} is in $owners", 1, owners.size)
        }
        for (setting in Settings.GRID) {
            val owners = BackupSection.entries.filter {
                BackupSection.merge(defaults, different, setOf(it)).grid[setting] != defaults.grid[setting]
            }
            assertEquals("${setting.key} is in $owners", listOf(BackupSection.GRID), owners)
        }
        assertEquals(different, BackupSection.merge(defaults, different, BackupSection.entries.toSet()))
    }

    @Test
    fun `every catalogue switch belongs to exactly one section`() {
        for (entry in FeatureCatalog.entries) {
            assertEquals(entry.setting.key, 1, BackupSection.entries.count { entry.setting in it.switches })
        }
        assertEquals(FeatureCatalog.entries.size, BackupSection.entries.sumOf { it.switches.size })
    }

    @Test
    fun `every name in a backup file belongs to exactly one section`() {
        val names = JSONObject(SettingsBackupFormat.write(defaults)).keys().asSequence().filter { it != "version" }.toList()
        for (name in names) assertEquals(name, 1, BackupSection.entries.count { name in it.names })
        assertEquals(names.size, BackupSection.entries.sumOf { it.names.size })
    }

    @Test
    fun `merge replaces only the chosen sections`() {
        val merged = BackupSection.merge(defaults, different, setOf(BackupSection.GRID, BackupSection.HIDDEN_APPS))

        assertEquals(defaults.copy(grid = different.grid, hiddenApps = different.hiddenApps), merged)
    }

    @Test
    fun `changes are counted and named by section`() {
        val changes = BackupSection.changes(defaults, defaults.copy(dockIcons = 3, blurStrength = 7, hiddenApps = setOf("a", "b")))

        assertEquals(BackupSection.entries.toList(), changes.map { it.section })
        assertEquals(2, changes.first { it.section == BackupSection.HOME_SCREEN }.count)
        assertEquals(1, changes.first { it.section == BackupSection.HIDDEN_APPS }.count)
        assertEquals(3, changes.sumOf { it.count })
    }

    @Test
    fun `only a layout mode asks for a restart`() {
        assertFalse(BackupSection.needsRestart(defaults, different.copy(layoutMode = defaults.layoutMode)))
        assertTrue(BackupSection.needsRestart(defaults, different))
    }

    @Test
    fun `a full backup is still version 1, with the same names and defaults`() {
        val golden = javaClass.getResource("/backup-v1-defaults.json")!!.readText()

        fun values(text: String) = JSONObject(text).let { json -> json.keys().asSequence().associateWith { json.get(it).toString() } }

        assertEquals(values(golden), values(SettingsBackupFormat.write(defaults)))
    }

    private fun preset(vararg sections: BackupSection) = Preset.of(different, "Travel", "For trips", sections.toSet(), shareable)

    @Test
    fun `a preset file holds its own sections and is version 2`() {
        val json = JSONObject(SettingsBackupFormat.writePreset(preset(BackupSection.GRID)))

        assertEquals(setOf("version", "preset", "grid"), json.keys().asSequence().toSet())
        assertEquals(2, json.getInt("version"))
    }

    @Test
    fun `a preset never carries unchosen, personal option or Mode data`() {
        val text = SettingsBackupFormat.writePreset(preset(BackupSection.GLANCE, BackupSection.APP_DRAWER))

        assertFalse(text.contains("com.secret"))
        assertFalse(text.contains("Door code"))
        assertFalse(text.contains("modeSecret"))
        assertFalse(text.contains("com.pack"))
        assertTrue(text.contains("com.work"))
    }

    @Test
    fun `a preset leaves out this phone's Modes and places from When to show`() {
        val current = different.copy(
            glance = different.glance.copy(whens = mapOf("note" to "all,mode:z,place:home,music,charging", "date" to "place:home")),
        )
        val carried = Preset.of(current, "Travel", "", setOf(BackupSection.GLANCE), shareable).values.glance.whens

        assertEquals(mapOf("note" to "all,music,charging"), carried)
    }

    @Test
    fun `a preset survives its code, inside a chat message and across line breaks`() {
        val made = preset(*BackupSection.entries.toTypedArray())
        val code = PresetCode.encode(SettingsBackupFormat.writePreset(made))
        val message = "My Pixel Launcher preset. Copy this message.\n" + code.chunked(17).joinToString("\r\n") + "\n\nSent from my phone"

        assertEquals(made, BackupInput.parse(code).preset)
        assertEquals(made, BackupInput.parse(message).preset)
        assertEquals(made, BackupInput.parse("here: $code.").preset)
        assertEquals(made, BackupInput.parse(SettingsBackupFormat.writePreset(made)).preset)
    }

    @Test
    fun `applying a preset keeps each Mode's drawer and At a Glance's personal options`() {
        val current = defaults.copy(
            drawerOrganization = DrawerOrganizations(modes = mapOf("work" to mine)),
            glance = GlanceChoices(options = mapOf("note" to mapOf("text" to "Keep me", "unit" to "f"))),
        )

        val over = preset(BackupSection.GLANCE, BackupSection.APP_DRAWER).over(current, shareable)

        assertEquals(current.drawerOrganization.modes, over.drawerOrganization.modes)
        assertEquals(mine, over.drawerOrganization.everywhere)
        assertEquals(mapOf("note" to mapOf("text" to "Keep me", "unit" to "c")), over.glance.options)
    }

    @Test
    fun `values a preset names no section for are ignored, unknown sections too`() {
        val read = BackupInput.parse(
            """{"version": 2, "hiddenApps": ["com.x"], "grid": {"columns": 99},
                "preset": {"name": "  a\nb  ", "sections": ["grid", "from the future"]}}""",
        )

        assertEquals(setOf(BackupSection.GRID), read.preset!!.sections)
        assertEquals("a b", read.preset!!.name)
        assertEquals(emptySet<String>(), read.snapshot.hiddenApps)
        assertEquals(Settings.GRID_COLUMNS.range.last, read.snapshot.grid[Settings.GRID_COLUMNS])
    }

    private fun refusal(text: String): BackupException.Reason =
        (runCatching { BackupInput.parse(text) }.exceptionOrNull() as BackupException).reason

    @Test
    fun `broken, oversized and hostile input is refused politely`() {
        val code = PresetCode.encode(SettingsBackupFormat.writePreset(preset(BackupSection.GRID)))
        val bad = BackupException.Reason.NOT_A_BACKUP

        assertEquals(bad, refusal("hello"))
        assertEquals(bad, refusal("PLE1:"))
        assertEquals(bad, refusal("PLE1:!!!!"))
        assertEquals(bad, refusal(code.substring(0, code.length / 2)))
        assertEquals(bad, refusal(code.substring(0, 20) + (if (code[20] == 'A') 'B' else 'A') + code.substring(21)))
        // A few kilobytes that inflate past the cap.
        assertEquals(bad, refusal(PresetCode.encode("{" + " ".repeat(4 * PresetCode.MAX_BYTES) + "}")))
        assertEquals(bad, refusal("x".repeat(PresetCode.MAX_BYTES) + code))
        assertEquals(bad, refusal("""{"a":""" + "[".repeat(200_000)))
        // A full backup is not a preset code.
        assertEquals(bad, refusal(PresetCode.encode(SettingsBackupFormat.write(defaults))))
        assertEquals(bad, refusal("""{"version": 2, "preset": {"name": "x", "sections": ["nothing"]}}"""))
        assertEquals(BackupException.Reason.NEWER_VERSION, refusal("PLE2:abcd"))
        assertEquals(BackupException.Reason.NEWER_VERSION, refusal("""{"version": 3, "preset": {}}"""))
    }

    @Test
    fun `presets are kept newest first, a broken file skipped and never more than the most`() {
        val store = PresetStore(folder.newFolder())
        assertTrue(store.add(preset(BackupSection.GRID), now = 1))
        assertTrue(store.add(preset(BackupSection.LAYOUT), now = 1))
        File(folder.root.listFiles()!!.single(), "999999999999999.json").writeText("{ broken")

        val (newest, oldest) = store.list()
        assertEquals(setOf(BackupSection.LAYOUT), newest.preset.sections)

        assertTrue(store.delete(oldest.id))
        assertEquals(1, store.list().size)
        assertTrue(store.put(oldest.id, oldest.preset))
        assertEquals(listOf(newest.id, oldest.id), store.list().map { it.id })

        repeat(PresetStore.MAX - 2) { assertTrue(store.add(preset(BackupSection.GRID))) }
        assertFalse(store.add(preset(BackupSection.GRID)))
        assertEquals(PresetStore.MAX, store.list().size)
    }

    @Test
    fun `undo puts back exactly what was there`() {
        val preferences = FakePreferences()
        val tweaks = TweakStores(
            FakeSettings(), FakeHiddenApps(), FakeWebSearchApp(), IconSourceSettings(preferences), IconOverrideStore(preferences),
            appLabels = AppLabelStore(preferences),
            glance = GlancePrefs(preferences) { listOf("note") },
            drawer = DrawerBackup(preferences),
        )
        val undo = UndoFile(File(folder.newFolder(), "undo.json"))
        assertFalse(undo.exists)
        assertNull(undo.read())
        tweaks.restore(different)
        val before = tweaks.snapshot()

        assertTrue(undo.save(before))
        tweaks.restore(BackupSection.merge(before, defaults, BackupSection.entries.toSet()))
        assertNotEquals(before, tweaks.snapshot())
        tweaks.restore(undo.read()!!)

        assertEquals(before, tweaks.snapshot())
        undo.clear()
        assertFalse(undo.exists)
    }
}
