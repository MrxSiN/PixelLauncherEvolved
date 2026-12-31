package my.github.MrxSiN.pixellauncherevolved.feature.backup

import android.os.Handler
import android.os.Looper

import java.io.File
import java.util.concurrent.Executors

import my.github.MrxSiN.pixellauncherevolved.feature.apps.SharedPreferencesHiddenAppsStore
import my.github.MrxSiN.pixellauncherevolved.feature.drawer.DrawerBackup
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOption
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOptions
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlancePrefs
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceSources
import my.github.MrxSiN.pixellauncherevolved.feature.search.SharedPreferencesWebSearchAppStore
import my.github.MrxSiN.pixellauncherevolved.feature.settings.DockIconsRow
import my.github.MrxSiN.pixellauncherevolved.feature.settings.GridRows
import my.github.MrxSiN.pixellauncherevolved.feature.settings.RowScope
import my.github.MrxSiN.pixellauncherevolved.focus.ModeOverrides
import my.github.MrxSiN.pixellauncherevolved.icons.IconOverrideStore
import my.github.MrxSiN.pixellauncherevolved.icons.IconSourceSettings
import my.github.MrxSiN.pixellauncherevolved.labels.AppLabelStore
import my.github.MrxSiN.pixellauncherevolved.labels.Profiles
import my.github.MrxSiN.pixellauncherevolved.settings.LauncherSettings

/**
 * Every way the whole setup is replaced from the backup pages: one place that keeps what was there
 * first, so each can be undone. Main thread, but for [background].
 */
internal class TweakSession(val scope: RowScope) {

    private val preferences = LauncherSettings.preferences(scope.context)
    private val profiles = Profiles(scope.context)
    private val tweaks = TweakStores(
        settings = scope.settings,
        hiddenApps = SharedPreferencesHiddenAppsStore(preferences),
        webSearchApp = SharedPreferencesWebSearchAppStore(preferences),
        icons = IconSourceSettings(preferences),
        iconOverrides = IconOverrideStore(preferences),
        appLabels = AppLabelStore(preferences),
        glance = GlancePrefs(preferences),
        drawer = DrawerBackup(preferences),
        kindOf = profiles::kindOf,
        idOf = profiles::idOf,
    )

    private val directory: File = scope.context.createDeviceProtectedStorageContext().filesDir
    val presets = PresetStore(File(directory, "ple-presets"))
    val undoFile = UndoFile(File(directory, "ple-undo.json"))
    private var busy = false

    fun current(): SettingsSnapshot = tweaks.snapshot()

    /** Only plain choices, switches and formats of a source this module has travel in a preset. */
    val shareable: Shareable = { sourceId, name ->
        sourceId == GlancePrefs.STOCK || GlanceSources.entries.firstOrNull { it.id == sourceId }?.source
            ?.let { source -> GlanceOptions.of(source).any { it.name == name && it.type in SHAREABLE } } == true
    }

    /** [incoming] with its grid and dock as this phone can take them. */
    fun fitted(incoming: SettingsSnapshot): SettingsSnapshot =
        incoming.copy(dockIcons = DockIconsRow.fitted(incoming.dockIcons), grid = GridRows.fitted(incoming.grid, scope))

    /**
     * Keeps the current setup for [undo], then replaces it with what [change] makes of it. [done] hears
     * whether the launcher needs a restart, or null when nothing was changed.
     */
    fun apply(change: (SettingsSnapshot) -> SettingsSnapshot, done: (restart: Boolean?) -> Unit) {
        if (busy) return
        busy = true
        val before = current()
        background({ check(undoFile.save(before)) { "The setup could not be kept for Undo" } }) { kept ->
            busy = false
            done(kept.mapCatching { replace(before, change(before)) }.onFailure(::report).getOrNull())
        }
    }

    /** Puts back the setup from before the last change. [done] as for [apply]. */
    fun undo(done: (restart: Boolean?) -> Unit) {
        if (busy) return
        busy = true
        background({ requireNotNull(undoFile.read()) { "Nothing to undo" } }) { read ->
            busy = false
            done(read.mapCatching { previous -> replace(current(), previous).also { undoFile.clear() } }.onFailure(::report).getOrNull())
        }
    }

    private fun replace(before: SettingsSnapshot, after: SettingsSnapshot): Boolean {
        tweaks.restore(after)
        // Which Mode's drawer organization wins is worked out from what is stored.
        ModeOverrides.recompute(preferences)
        return BackupSection.needsRestart(before, after)
    }

    /** Runs [work] off the main thread and hands [then] its result back on it. */
    fun <T> background(work: () -> T, then: (Result<T>) -> Unit) {
        worker.execute {
            val result = runCatching(work)
            // An exception on the main thread would end the launcher.
            main.post { runCatching { then(result) }.onFailure(::report) }
        }
    }

    fun report(error: Throwable) = scope.environment.logger.warn("Backup: a step failed", error)

    fun restartLauncher() = scope.environment.onRestart()

    private companion object {
        val SHAREABLE = setOf(GlanceOption.Type.CHOICE, GlanceOption.Type.TOGGLE, GlanceOption.Type.PATTERN)
        val main = Handler(Looper.getMainLooper())
        val worker by lazy { Executors.newSingleThreadExecutor { Thread(it, "ple-backup").apply { isDaemon = true } } }
    }
}
