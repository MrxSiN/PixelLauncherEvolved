package my.github.MrxSiN.pixellauncherevolved.feature.backup

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.drawer.DrawerUi
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ChipFlow
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveDialog
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressivePage
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveRole
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveShapes
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveType
import my.github.MrxSiN.pixellauncherevolved.feature.settings.GlanceChip
import my.github.MrxSiN.pixellauncherevolved.feature.settings.GlanceMotion
import my.github.MrxSiN.pixellauncherevolved.feature.settings.GlanceUi
import my.github.MrxSiN.pixellauncherevolved.feature.settings.Surface
import my.github.MrxSiN.pixellauncherevolved.feature.settings.dpOf

/**
 * The presets page: a gallery of kept presets, each a picture of the phone it would make.
 *
 * A card grows into its detail, which says what the preset changes compared with now and applies,
 * shares, renames or deletes it. **Save my setup** opens the maker, where the picture follows the
 * chosen parts; **Add from code** takes a pasted code or a file.
 *
 * @param onClose runs as the page is left, told whether the settings or the undo state changed.
 */
internal class PresetsScreen(
    private val ui: GlanceUi,
    private val activity: Activity,
    private val session: TweakSession,
    private val onClose: (changed: Boolean) -> Unit,
) {

    private val context = ui.context
    private val column = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(context.dpOf(16f), 0, context.dpOf(16f), context.dpOf(112f))
    }
    private lateinit var layer: PageLayer
    private lateinit var save: TextView
    private var changed = false
    private var count = 0

    fun show() {
        ExpressivePage(context)
            .title(ui.string(R.string.presets_title))
            .backLabel(ui.string(R.string.app_labels_back))
            .content(column)
            .onClose { onClose(changed) }
            .show()
        layer = PageLayer(ui, column)
        save = pillButton(context, ui.string(R.string.presets_save), ButtonStyle.FILLED, large = true) { make(it) }
        save.visibility = View.GONE
        layer.pin(save)
        reload(animate = true)
    }

    private fun reload(animate: Boolean = false) {
        session.background({ session.presets.list() }) { list ->
            build(list.getOrDefault(emptyList()))
            if (animate) column.enterStaggered()
        }
    }

    // ---- Gallery ------------------------------------------------------------------------------

    private fun build(list: List<PresetStore.Kept>) {
        count = list.size
        column.removeAllViews()
        if (session.undoFile.exists) column.addView(undoCard(), matchWrap(bottom = context.dpOf(16f)))
        save.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        if (list.isEmpty()) {
            empty()
            return
        }
        column.addView(pillButton(context, ui.string(R.string.presets_add)) { add() }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { gravity = Gravity.END; bottomMargin = context.dpOf(12f) })
        val columns = if (context.resources.configuration.fontScale >= LARGE_FONT) 1 else 2
        for (row in list.chunked(columns)) {
            column.addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                isBaselineAligned = false
                for (at in 0 until columns) {
                    val kept = row.getOrNull(at)
                    addView(kept?.let(::card) ?: View(context), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                        if (at > 0) marginStart = context.dpOf(12f)
                    })
                }
            }, matchWrap(bottom = context.dpOf(12f)))
        }
    }

    private fun empty() {
        column.addView(picture(session.current(), ui.string(R.string.presets_default_name)), LinearLayout.LayoutParams(context.dpOf(140f), context.dpOf(280f)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = context.dpOf(8f)
        })
        column.addView(context.text(ui.string(R.string.presets_empty_title), ExpressiveType.HEADLINE_SMALL, ExpressiveRole.ON_SURFACE).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            isAccessibilityHeading = true
        }, matchWrap(top = context.dpOf(24f)))
        column.addView(context.text(ui.string(R.string.presets_empty_body), ExpressiveType.BODY_LARGE, ExpressiveRole.ON_SURFACE_VARIANT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        }, matchWrap(top = context.dpOf(8f), bottom = context.dpOf(24f)))
        fun add(view: View) = column.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = context.dpOf(8f)
        })
        add(pillButton(context, ui.string(R.string.presets_save), ButtonStyle.FILLED, large = true) { make(it) })
        add(pillButton(context, ui.string(R.string.presets_add)) { add() })
    }

    private fun undoCard(): View = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = ExpressiveShapes.rounded(ExpressiveRole.TERTIARY_CONTAINER.of(context), context.dpOf(28f).toFloat())
        setPadding(context.dpOf(20f), context.dpOf(8f), context.dpOf(8f), context.dpOf(8f))
        addView(context.text(ui.string(R.string.backup_undo_title), ExpressiveType.TITLE_MEDIUM, ExpressiveRole.ON_TERTIARY_CONTAINER),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(pillButton(context, ui.string(R.string.backup_undo), ButtonStyle.FILLED) { undo() })
    }

    private fun picture(values: SettingsSnapshot, name: String) = PresetPicture(context).apply { show(values, name) }

    private fun card(kept: PresetStore.Kept): View {
        val preset = kept.preset
        val name = preset.name.ifEmpty { ui.string(R.string.presets_default_name) }
        val parts = preset.sections.sorted().joinToString(", ") { ui.string(it.titleRes) }
        val surface = Surface(context, ExpressiveRole.SURFACE_BRIGHT.of(context), context.dpOf(28f).toFloat())
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = surface.drawable
            setPadding(context.dpOf(12f), context.dpOf(12f), context.dpOf(12f), context.dpOf(16f))
            isClickable = true
            isFocusable = true
            contentDescription = ui.string(R.string.presets_card_description, name, parts)
            GlanceMotion.pressable(this, 0.95f)
            addView(picture(preset.values, preset.name), matchWrap().apply { height = context.dpOf(200f) })
            addView(context.text(name, ExpressiveType.TITLE_MEDIUM, ExpressiveRole.ON_SURFACE).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }, matchWrap(top = context.dpOf(12f)))
            addView(context.text(parts, ExpressiveType.BODY_MEDIUM, ExpressiveRole.ON_SURFACE_VARIANT).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            })
            setOnClickListener { detail(this, kept) }
        }
    }

    // ---- Detail -------------------------------------------------------------------------------

    private fun detail(from: View, kept: PresetStore.Kept) {
        val preset = kept.preset
        // Which apps are missing is asked off the main thread, then the card opens.
        session.background({ RestoreScreen.missingApps(context, preset.values, preset.sections) }) { missing ->
            open(from, kept, missing.getOrDefault(emptyMap()))
        }
    }

    private fun open(from: View, kept: PresetStore.Kept, missing: Map<BackupSection, Int>) {
        if (!from.isAttachedToWindow) return
        val preset = kept.preset
        val name = preset.name.ifEmpty { ui.string(R.string.presets_default_name) }
        val current = session.current()
        val incoming = session.fitted(preset.over(current, session.shareable))
        val changes = BackupSection.changes(current, incoming, preset.sections)

        val content = panelColumn()
        val image = picture(preset.values, preset.name)
        content.addView(image, LinearLayout.LayoutParams(context.dpOf(150f), context.dpOf(300f)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = context.dpOf(16f)
        })
        content.addView(context.text(name, ExpressiveType.HEADLINE_SMALL, ExpressiveRole.ON_SURFACE).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            isAccessibilityHeading = true
        }, matchWrap(top = context.dpOf(16f)))
        if (preset.note.isNotEmpty()) {
            content.addView(context.text(preset.note, ExpressiveType.BODY_LARGE, ExpressiveRole.ON_SURFACE_VARIANT).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }, matchWrap(top = context.dpOf(4f)))
        }
        content.addView(ChipFlow(context, context.dpOf(8f)).apply {
            addView(pillButton(context, ui.string(R.string.presets_share)) { share(preset) })
            addView(pillButton(context, ui.string(R.string.presets_rename)) { rename(kept) })
            addView(pillButton(context, ui.string(R.string.presets_delete)) { delete(kept) })
        }, matchWrap(top = context.dpOf(16f)))
        content.addView(heading(ui.string(if (changes.any { it.count > 0 }) R.string.presets_compared else R.string.presets_already)))

        lateinit var apply: TextView
        val picker = SectionPicker(ui, changes, RestoreScreen.notes(ui, missing), incoming) { label(apply, it) }
        content.addView(picker, matchWrap())
        apply = pillButton(context, "", ButtonStyle.FILLED, large = true) { apply(it, image, name, preset, picker.selected) }
        label(apply, picker.size)

        layer.open(from, name, content, apply)
    }

    private fun label(button: TextView, parts: Int) {
        button.roll(
            if (parts == 0) ui.string(R.string.presets_apply_none)
            else ui.resources.getQuantityString(R.plurals.presets_apply, parts, parts),
        )
        button.usable(parts > 0)
    }

    private fun apply(button: View, image: View, name: String, preset: Preset, sections: Set<BackupSection>) {
        button.usable(false)
        val change = { current: SettingsSnapshot ->
            BackupSection.merge(current, session.fitted(preset.over(current, session.shareable)), sections)
        }
        session.apply(change) { restart ->
            if (restart == null) {
                button.usable(true)
                layer.snackbar(ui.string(R.string.restore_failed), ui.string(android.R.string.ok)) {}
                return@apply
            }
            changed = true
            button.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            // The celebration: the little phone jumps, spins once and lands, then the card folds away.
            image.animate().scaleX(1.15f).scaleY(1.15f).rotationBy(360f).setDuration(GlanceMotion.LONG).setInterpolator(GlanceMotion.SPRING)
                .withEndAction {
                    layer.close {
                        reload()
                        layer.snackbar(ui.string(R.string.presets_applied, name), ui.string(R.string.backup_undo)) { undo() }
                        if (restart) offerRestart()
                    }
                }
                .start()
        }
    }

    private fun undo() {
        session.undo { restart ->
            if (restart == null) {
                layer.snackbar(ui.string(R.string.restore_failed), ui.string(android.R.string.ok)) {}
                return@undo
            }
            changed = true
            column.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            reload()
            if (restart) offerRestart() else tell(ui.string(R.string.backup_undone))
        }
    }

    private fun delete(kept: PresetStore.Kept) {
        session.background({ check(session.presets.delete(kept.id)) }) { deleted ->
            if (deleted.isFailure) return@background tell(ui.string(R.string.presets_write_failed))
            column.performHapticFeedback(HapticFeedbackConstants.REJECT)
            layer.close {
                reload()
                layer.snackbar(ui.string(R.string.presets_deleted), ui.string(R.string.backup_undo)) {
                    session.background({ check(session.presets.put(kept.id, kept.preset)) }) { restored ->
                        if (restored.isFailure) tell(ui.string(R.string.presets_write_failed)) else reload()
                    }
                }
            }
        }
    }

    private fun rename(kept: PresetStore.Kept) {
        val field = field(ui.string(R.string.presets_name_hint), kept.preset.name, Preset.MAX_NAME)
        ExpressiveDialog(context)
            .title(ui.string(R.string.presets_rename))
            .content(padded(field))
            .dismiss(context.getString(android.R.string.cancel))
            .confirm(ui.string(R.string.presets_rename)) {
                val name = Preset.clean(field.text, Preset.MAX_NAME)
                if (name.isEmpty()) return@confirm
                session.background({ check(session.presets.put(kept.id, kept.preset.copy(name = name))) }) { renamed ->
                    if (renamed.isFailure) tell(ui.string(R.string.presets_write_failed))
                    else layer.close { reload() }
                }
            }
            .show()
            .window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }

    // ---- Maker --------------------------------------------------------------------------------

    private fun make(from: View) {
        val current = session.current()
        val chosen = BackupSection.entries.filterTo(LinkedHashSet()) { !it.isPersonal }
        val content = panelColumn()
        val image = PresetPicture(context)
        val name = field(ui.string(R.string.presets_name_hint), ui.string(R.string.presets_default_name), Preset.MAX_NAME)
        val note = field(ui.string(R.string.presets_note_hint), "", Preset.MAX_NOTE)
        lateinit var done: TextView

        fun draw() {
            image.show(BackupSection.merge(SettingsSnapshot.DEFAULTS, current, chosen), name.text.toString())
            done.usable(chosen.isNotEmpty())
        }

        content.addView(image, LinearLayout.LayoutParams(context.dpOf(130f), context.dpOf(260f)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = context.dpOf(16f)
        })
        content.addView(name, matchWrap(top = context.dpOf(16f)))
        content.addView(note, matchWrap(top = context.dpOf(8f)))
        content.addView(heading(ui.string(R.string.presets_include)))
        content.addView(ChipFlow(context, context.dpOf(8f)).apply {
            for (section in BackupSection.entries) {
                addView(GlanceChip(context, ui.string(section.titleRes)).also { chip ->
                    chip.minimumHeight = context.dpOf(48f)
                    chip.accessibilityDelegate = checkable(chip)
                    chip.select(section in chosen, animate = false)
                    chip.setOnClickListener {
                        if (!chosen.remove(section)) chosen += section
                        chip.select(section in chosen)
                        chip.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        image.animate().cancel()
                        image.scaleX = 0.92f
                        image.scaleY = 0.92f
                        image.animate().scaleX(1f).scaleY(1f).setDuration(GlanceMotion.MEDIUM).setInterpolator(GlanceMotion.SPRING).start()
                        draw()
                    }
                })
            }
        }, matchWrap())
        content.addView(context.text(ui.string(R.string.presets_personal_note), ExpressiveType.BODY_MEDIUM, ExpressiveRole.ON_SURFACE_VARIANT), matchWrap(top = context.dpOf(12f)))

        done = pillButton(context, ui.string(R.string.presets_save_confirm), ButtonStyle.FILLED, large = true) { button ->
            button.usable(false)
            val preset = Preset.of(
                current,
                Preset.clean(name.text, Preset.MAX_NAME).ifEmpty { ui.string(R.string.presets_default_name) },
                note.text.toString(),
                chosen.toSet(),
                session.shareable,
            )
            session.background({ session.presets.add(preset) }) { added ->
                if (added.getOrDefault(false)) {
                    button.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(button.windowToken, 0)
                    layer.close { reload() }
                } else {
                    button.usable(true)
                    tell(ui.string(if (count >= PresetStore.MAX) R.string.presets_full else R.string.presets_write_failed, PresetStore.MAX))
                }
            }
        }
        name.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = draw()
        })
        draw()
        layer.open(from, ui.string(R.string.presets_save), content, done)
    }

    private fun checkable(chip: GlanceChip) = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = android.widget.CheckBox::class.java.name
            info.isCheckable = true
            @Suppress("DEPRECATION")
            info.isChecked = chip.selectedChip
        }
    }

    // ---- Adding -------------------------------------------------------------------------------

    private fun add() {
        val field = field(ui.string(R.string.presets_code_hint), "", PresetCode.MAX_BYTES).apply {
            isSingleLine = false
            maxLines = 4
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        lateinit var dialog: android.app.Dialog
        val content = padded(field).apply {
            addView(ChipFlow(context, context.dpOf(8f)).apply {
                // The clipboard is read only when the person asks for it.
                addView(pillButton(context, ui.string(R.string.presets_paste)) {
                    val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
                    val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)
                    if (text.isNullOrBlank()) field.error = ui.string(R.string.presets_nothing_to_paste)
                    else field.setText(text)
                })
                addView(pillButton(context, ui.string(R.string.presets_open_file)) {
                    dialog.dismiss()
                    openFile()
                })
            }, matchWrap(top = context.dpOf(8f)))
        }
        dialog = ExpressiveDialog(context)
            .title(ui.string(R.string.presets_add))
            .content(content)
            .dismiss(context.getString(android.R.string.cancel))
            .confirm(ui.string(R.string.presets_add_confirm)) {
                val text = field.text.toString()
                if (text.isNotBlank()) keep { text }
            }
            .show()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }

    private fun openFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain", "application/octet-stream"))
        DocumentRequests.launch(activity, intent) { uri ->
            uri ?: return@launch
            keep { requireNotNull(activity.contentResolver.openInputStream(uri)).use(BackupInput::read) }
        }
    }

    /** Reads what [text] gives and keeps the preset in it, or says politely why not. */
    private fun keep(text: () -> String) {
        session.background({
            val preset = BackupInput.parse(text()).preset ?: return@background R.string.presets_is_backup
            if (session.presets.add(preset)) 0
            else if (session.presets.list().size >= PresetStore.MAX) R.string.presets_full
            else R.string.presets_write_failed
        }) { result ->
            val message = result.getOrElse { error ->
                if ((error as? BackupException)?.reason == BackupException.Reason.NEWER_VERSION) R.string.presets_newer
                else R.string.presets_not_a_preset.also { session.report(error) }
            }
            if (message != 0) return@background tell(ui.string(message, PresetStore.MAX))
            column.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            reload()
        }
    }

    // ---- Sharing ------------------------------------------------------------------------------

    private fun share(preset: Preset) {
        val rows = DrawerUi(context, ui.resources)
        val name = preset.name.ifEmpty { ui.string(R.string.presets_default_name) }
        lateinit var dialog: android.app.Dialog
        fun row(title: Int, action: () -> Unit) = rows.row(ui.string(title)) {
            dialog.dismiss()
            runCatching(action).onFailure {
                session.report(it)
                tell(ui.string(R.string.presets_share_failed))
            }
        }
        val card = rows.card(listOf(
            row(R.string.presets_share_send) { send(preset, name) },
            row(R.string.presets_share_copy) {
                // The system shows its own note that something was copied.
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(name, code(preset)))
            },
            row(R.string.presets_share_file) { saveFile(preset, name) },
        ))
        val builder = ExpressiveDialog(context)
            .title(ui.string(R.string.presets_share))
            .content(card)
            .dismiss(context.getString(android.R.string.cancel))
        if (preset.sections.any { it.isPersonal }) builder.message(ui.string(R.string.presets_share_personal))
        dialog = builder.show()
    }

    private fun code(preset: Preset) = PresetCode.encode(SettingsBackupFormat.writePreset(preset))

    private fun send(preset: Preset, name: String) {
        val intent = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, ui.string(R.string.presets_share_line, name) + "\n" + code(preset))
        activity.startActivity(Intent.createChooser(intent, null))
    }

    private fun saveFile(preset: Preset, name: String) {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/json")
            .putExtra(Intent.EXTRA_TITLE, name.replace(Regex("[\\\\/:*?\"<>|]"), " ") + ".json")
        DocumentRequests.launch(activity, intent) { uri: Uri? ->
            uri ?: return@launch
            session.background({
                requireNotNull(activity.contentResolver.openOutputStream(uri, "wt"))
                    .use { it.write(SettingsBackupFormat.writePreset(preset).toByteArray()) }
            }) { written ->
                if (written.isFailure) tell(ui.string(R.string.backup_export_failed))
            }
        }
    }

    // ---- Small pieces -------------------------------------------------------------------------

    private fun panelColumn() = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(context.dpOf(16f), 0, context.dpOf(16f), 0)
    }

    private fun heading(text: CharSequence) = context.text(text, ExpressiveType.LABEL_LARGE, ExpressiveRole.PRIMARY).apply {
        isAccessibilityHeading = true
        setPadding(context.dpOf(8f), context.dpOf(24f), context.dpOf(8f), context.dpOf(12f))
    }

    private fun field(hint: CharSequence, initial: String, max: Int) = EditText(context).apply {
        setText(initial)
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        filters = arrayOf(InputFilter.LengthFilter(max))
        this.hint = hint
        ExpressiveType.BODY_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
        setHintTextColor(ExpressiveRole.ON_SURFACE_VARIANT.of(context))
        background = ExpressiveShapes.rounded(ExpressiveRole.SURFACE_BRIGHT.of(context), context.dpOf(16f).toFloat())
        minHeight = context.dpOf(56f)
        setPadding(context.dpOf(16f), context.dpOf(14f), context.dpOf(16f), context.dpOf(14f))
    }

    private fun padded(view: View) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(context.dpOf(24f), 0, context.dpOf(24f), 0)
        addView(view, matchWrap())
    }

    private fun tell(message: CharSequence) {
        if (activity.isDestroyed) return
        ExpressiveDialog(context)
            .message(message)
            .dismiss(context.getString(android.R.string.ok))
            .show()
    }

    private fun offerRestart() {
        if (activity.isDestroyed) return
        ExpressiveDialog(context)
            .message(ui.string(R.string.backup_restart_needed))
            .dismiss(ui.string(R.string.backup_restart_later))
            .confirm(ui.string(R.string.action_restart_launcher_confirm)) { session.restartLauncher() }
            .show()
    }

    private companion object {
        /** From this font scale the gallery is one card a row. */
        const val LARGE_FONT = 1.3f
    }
}
