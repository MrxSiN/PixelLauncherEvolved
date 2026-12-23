package my.github.MrxSiN.pixellauncherevolved.feature.backup

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveDialog
import my.github.MrxSiN.pixellauncherevolved.feature.settings.GlanceUi
import my.github.MrxSiN.pixellauncherevolved.feature.settings.PageHost
import my.github.MrxSiN.pixellauncherevolved.feature.settings.RowScope
import my.github.MrxSiN.pixellauncherevolved.feature.settings.SettingsKeys
import my.github.MrxSiN.pixellauncherevolved.feature.settings.SettingsRow
import my.github.MrxSiN.pixellauncherevolved.feature.settings.activityOrNull

/**
 * Presets, Export settings, Import settings, Reset all tweaks and, once something has been replaced,
 * Undo last change.
 *
 * A backup is a JSON file the person picks a place for, through the system file picker, so it can go
 * to Drive or to another phone. Importing opens [RestoreScreen], where the parts to restore are
 * chosen; a restore, a preset and a reset each keep what was there first, so they can be undone.
 */
internal object BackupRows : SettingsRow {

    override fun addTo(group: Any, scope: RowScope) {
        val activity = scope.context.activityOrNull()
        val session = TweakSession(scope)

        fun row(key: String, title: Int, summary: Int, onClick: (Activity) -> Unit) = scope.api.add(
            group,
            scope.link(SettingsKeys.row(key), title, scope.string(summary)) {
                activity?.let { runCatching { onClick(it) }.onFailure(session::report) }
            },
        )

        row("backup_presets", R.string.presets_title, R.string.presets_summary) { presets(it, scope, session) }
        row("backup_export", R.string.backup_export_title, R.string.backup_export_summary) { export(it, scope, session) }
        row("backup_import", R.string.backup_import_title, R.string.backup_import_summary) { import(it, scope, session) }
        row("backup_reset", R.string.backup_reset_title, R.string.backup_reset_summary) { reset(it, scope, session) }
        if (session.undoFile.exists) {
            row("backup_undo", R.string.backup_undo_title, R.string.backup_undo_summary) { undo(it, scope, session) }
        }
    }

    /** A page of this module's own, over Home settings; [opener] is redrawn when it changed something. */
    private fun openPage(opener: Activity, scope: RowScope, title: Int, build: (GlanceUi, Activity, (Boolean) -> Unit) -> Unit) {
        PageHost.open(scope.context, scope.string(title)) { screen ->
            val ui = GlanceUi(screen, scope.resources, scope.environment.modulePackage, scope.environment.logger)
            val own = screen.activityOrNull() ?: return@open
            runCatching { build(ui, own) { changed -> if (changed && !opener.isDestroyed) opener.recreate() } }
                .onFailure { scope.environment.logger.warn("A backup page could not be drawn", it) }
        }
    }

    private fun presets(activity: Activity, scope: RowScope, session: TweakSession) {
        openPage(activity, scope, R.string.presets_title) { ui, own, onClose -> PresetsScreen(ui, own, session, onClose).show() }
    }

    private fun export(activity: Activity, scope: RowScope, session: TweakSession) {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(MIME_JSON)
            .putExtra(Intent.EXTRA_TITLE, FILE_NAME)

        DocumentRequests.launch(activity, intent) { uri ->
            uri ?: return@launch
            val snapshot = session.current()
            session.background({
                requireNotNull(activity.contentResolver.openOutputStream(uri, "wt"))
                    .use { it.write(SettingsBackupFormat.write(snapshot).toByteArray()) }
            }) { written ->
                written.onFailure { scope.environment.logger.warn("Settings could not be exported", it) }
                tell(scope, activity, if (written.isSuccess) R.string.backup_exported else R.string.backup_export_failed)
            }
        }
    }

    private fun import(activity: Activity, scope: RowScope, session: TweakSession) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(MIME_JSON, "text/plain", "application/octet-stream"))

        DocumentRequests.launch(activity, intent) { uri ->
            uri ?: return@launch
            session.background({
                val file = requireNotNull(activity.contentResolver.openInputStream(uri))
                    .use { BackupInput.parse(BackupInput.read(it)) }
                val sections = file.preset?.sections ?: BackupSection.entries.toSet()
                Triple(file, nameOf(activity, uri), RestoreScreen.missingApps(activity, file.snapshot, sections))
            }) { read ->
                read.onSuccess { (file, name, missing) ->
                    openPage(activity, scope, R.string.restore_title) { ui, _, onClose ->
                        RestoreScreen(ui, session, name ?: ui.string(R.string.restore_file), file, missing, onClose).show()
                    }
                }.onFailure { error ->
                    val newer = (error as? BackupException)?.reason == BackupException.Reason.NEWER_VERSION
                    if (error !is BackupException) scope.environment.logger.warn("Settings could not be read", error)
                    tell(scope, activity, if (newer) R.string.backup_import_newer else R.string.backup_import_not_a_backup)
                }
            }
        }
    }

    private fun nameOf(activity: Activity, uri: Uri): String? = runCatching {
        activity.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    private fun reset(activity: Activity, scope: RowScope, session: TweakSession) {
        ExpressiveDialog(activity)
            .title(scope.string(R.string.backup_reset_confirm_title))
            .message(scope.string(R.string.backup_reset_confirm_message))
            .dismiss(activity.getString(android.R.string.cancel))
            .confirm(scope.string(R.string.backup_reset_confirm)) {
                session.apply({ SettingsSnapshot.DEFAULTS }) { restart ->
                    if (restart == null) tell(scope, activity, R.string.restore_failed)
                    else done(activity, scope, session, R.string.backup_reset_done, restart, canUndo = true)
                }
            }
            .show()
    }

    private fun undo(activity: Activity, scope: RowScope, session: TweakSession) {
        session.undo { restart ->
            if (restart == null) tell(scope, activity, R.string.restore_failed)
            else done(activity, scope, session, R.string.backup_undone, restart, canUndo = false)
        }
    }

    /**
     * Says what happened, offers Undo and the restart a layout mode needs, and redraws the settings
     * screen as the dialog goes, so its switches and the Undo row show what is stored now.
     */
    private fun done(activity: Activity, scope: RowScope, session: TweakSession, message: Int, restart: Boolean, canUndo: Boolean) {
        if (activity.isDestroyed) return
        var undoing = false
        val dialog = ExpressiveDialog(activity)
            .message(scope.string(message) + if (restart) " " + scope.string(R.string.backup_restart_needed) else "")
        if (canUndo) {
            dialog.dismiss(scope.string(R.string.backup_undo)) {
                undoing = true
                undo(activity, scope, session)
            }
        } else if (restart) {
            dialog.dismiss(scope.string(R.string.backup_restart_later))
        }
        if (restart) dialog.confirm(scope.string(R.string.action_restart_launcher_confirm)) { session.restartLauncher() }
        else dialog.confirm(scope.string(R.string.backup_done))
        // The undo redraws the screen itself, once it has happened.
        dialog.show().setOnDismissListener { if (!undoing && !activity.isDestroyed) activity.recreate() }
    }

    private fun tell(scope: RowScope, activity: Activity, message: Int) {
        if (activity.isDestroyed) return
        ExpressiveDialog(activity)
            .message(scope.string(message))
            .dismiss(activity.getString(android.R.string.ok))
            .show()
    }

    private const val MIME_JSON = "application/json"
    private const val FILE_NAME = "pixel-launcher-evolved-settings.json"
}
