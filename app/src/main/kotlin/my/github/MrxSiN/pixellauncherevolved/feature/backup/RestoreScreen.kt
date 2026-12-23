package my.github.MrxSiN.pixellauncherevolved.feature.backup

import android.animation.ValueAnimator
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressivePage
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveRole
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveType
import my.github.MrxSiN.pixellauncherevolved.feature.settings.GlanceMotion
import my.github.MrxSiN.pixellauncherevolved.feature.settings.GlanceUi
import my.github.MrxSiN.pixellauncherevolved.feature.settings.PageHandle
import my.github.MrxSiN.pixellauncherevolved.feature.settings.Surface
import my.github.MrxSiN.pixellauncherevolved.feature.settings.dpOf

/**
 * Restore, part by part: what the file would change, one card a section, all chosen to start with,
 * and one button that restores the chosen ones. Afterwards the page says so and offers Undo.
 *
 * @param missing per section, how many apps the file names that this phone does not have.
 * @param onClose runs as the page is left, told whether anything was changed.
 */
internal class RestoreScreen(
    private val ui: GlanceUi,
    private val session: TweakSession,
    private val fileName: String,
    private val file: BackupFile,
    private val missing: Map<BackupSection, Int>,
    private val onClose: (changed: Boolean) -> Unit,
) {

    private val context = ui.context
    private val column = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(context.dpOf(16f), 0, context.dpOf(16f), context.dpOf(112f))
    }
    private lateinit var layer: PageLayer
    private var page: PageHandle? = null
    private var button: TextView? = null
    private var changed = false

    /** The file's values as they would be applied here, and the parts it may replace. */
    private fun incoming(current: SettingsSnapshot): SettingsSnapshot =
        session.fitted(file.preset?.over(current, session.shareable) ?: file.snapshot)

    fun show() {
        val current = session.current()
        val sections = file.preset?.sections ?: BackupSection.entries.toSet()
        val values = incoming(current)
        val changes = BackupSection.changes(current, values, sections)
        val total = changes.sumOf { it.count }

        column.addView(context.text(fileName, ExpressiveType.HEADLINE_SMALL, ExpressiveRole.ON_SURFACE).apply {
            isAccessibilityHeading = true
            setPadding(context.dpOf(8f), context.dpOf(8f), context.dpOf(8f), 0)
        })
        column.addView(context.text(
            if (total == 0) ui.string(R.string.restore_nothing) else ui.resources.getQuantityString(R.plurals.backup_changes, total, total),
            ExpressiveType.TITLE_LARGE,
            ExpressiveRole.PRIMARY,
        ).apply { setPadding(context.dpOf(8f), context.dpOf(4f), context.dpOf(8f), 0) })
        column.addView(context.text(
            ui.string(
                when {
                    total == 0 -> R.string.restore_nothing_hint
                    file.preset != null -> R.string.restore_preset_hint
                    else -> R.string.restore_hint
                },
            ),
            ExpressiveType.BODY_MEDIUM,
            ExpressiveRole.ON_SURFACE_VARIANT,
        ).apply { setPadding(context.dpOf(8f), context.dpOf(4f), context.dpOf(8f), context.dpOf(16f)) })

        var picker: SectionPicker? = null
        if (total > 0) {
            lateinit var toggle: TextView
            val cards = SectionPicker(ui, changes, notes(ui, missing), values) { count ->
                label(count)
                toggle.text = ui.string(if (count == picker?.size) R.string.backup_select_none else R.string.backup_select_all)
            }
            picker = cards
            toggle = pillButton(context, ui.string(R.string.backup_select_none), ButtonStyle.PLAIN) {
                cards.selectAll(cards.selected.size != cards.size)
                it.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            }
            column.addView(toggle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.END
            })
            column.addView(cards, matchWrap(top = context.dpOf(8f)))
        }

        page = ExpressivePage(context)
            .title(ui.string(R.string.restore_title))
            .backLabel(ui.string(R.string.app_labels_back))
            .content(column)
            .onClose { onClose(changed) }
            .show()
        layer = PageLayer(ui, column)
        column.enterStaggered()

        val cards = picker
        val main = pillButton(context, "", ButtonStyle.FILLED, large = true) { view ->
            if (cards == null) page?.dismiss() else restore(view, cards.selected)
        }
        button = main
        if (cards == null) main.text = ui.string(R.string.backup_done) else label(cards.size)
        layer.pin(main)
    }

    private fun label(count: Int) {
        val main = button ?: return
        main.roll(
            if (count == 0) ui.string(R.string.restore_button_none)
            else ui.resources.getQuantityString(R.plurals.restore_button, count, count),
        )
        main.usable(count > 0)
    }

    private fun restore(view: View, sections: Set<BackupSection>) {
        view.usable(false)
        session.apply({ current -> BackupSection.merge(current, incoming(current), sections) }) { restart ->
            if (restart == null) {
                view.usable(true)
                layer.snackbar(ui.string(R.string.restore_failed), ui.string(android.R.string.ok)) {}
                return@apply
            }
            changed = true
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            (view.parent as? ViewGroup)?.removeView(view)
            result(ui.resources.getQuantityString(R.plurals.restore_done, sections.size, sections.size), restart, canUndo = true)
        }
    }

    /** The page after restoring: a shape that pops in, what happened, and what is left to do. */
    private fun result(message: String, restart: Boolean, canUndo: Boolean) {
        column.removeAllViews()
        column.addView(celebration(), LinearLayout.LayoutParams(context.dpOf(160f), context.dpOf(160f)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = context.dpOf(32f)
        })
        column.addView(context.text(message, ExpressiveType.HEADLINE_SMALL, ExpressiveRole.ON_SURFACE).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            isAccessibilityHeading = true
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }, matchWrap(top = context.dpOf(24f)))
        if (restart) {
            column.addView(context.text(ui.string(R.string.backup_restart_needed), ExpressiveType.BODY_MEDIUM, ExpressiveRole.ON_SURFACE_VARIANT).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }, matchWrap(top = context.dpOf(8f)))
        }
        fun add(view: View, top: Float) = column.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = context.dpOf(top)
        })
        if (restart) add(pillButton(context, ui.string(R.string.action_restart_launcher), ButtonStyle.FILLED, large = true) { session.restartLauncher() }, 32f)
        add(pillButton(context, ui.string(R.string.backup_done), if (restart) ButtonStyle.TONAL else ButtonStyle.FILLED, large = !restart) { page?.dismiss() }, if (restart) 8f else 32f)
        if (canUndo) {
            add(pillButton(context, ui.string(R.string.backup_undo), ButtonStyle.PLAIN) { view ->
                view.usable(false)
                session.undo { restartAfter ->
                    if (restartAfter == null) {
                        view.usable(true)
                        layer.snackbar(ui.string(R.string.restore_failed), ui.string(android.R.string.ok)) {}
                    } else {
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        result(ui.string(R.string.backup_undone), restartAfter, canUndo = false)
                    }
                }
            }, 8f)
        }
        column.enterStaggered(from = 1)
    }

    /** A tick on a shape that spins and settles from a circle into a soft square. */
    private fun celebration(): View {
        val surface = Surface(context, ExpressiveRole.PRIMARY_CONTAINER.of(context), context.dpOf(80f).toFloat())
        val shape = View(context).apply { background = surface.fill }
        val tick = context.text("✓", ExpressiveType.HEADLINE_SMALL, ExpressiveRole.ON_PRIMARY_CONTAINER).apply {
            textSize = 64f
            gravity = Gravity.CENTER
        }
        return FrameLayout(context).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            clipChildren = false
            addView(shape, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(tick, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            scaleX = 0.2f
            scaleY = 0.2f
            animate().scaleX(1f).scaleY(1f).setDuration(GlanceMotion.LONG).setInterpolator(GlanceMotion.SPRING).start()
            shape.rotation = -90f
            shape.animate().rotation(0f).setDuration(GlanceMotion.LONG * 2).setInterpolator(GlanceMotion.MOVE).start()
            ValueAnimator.ofFloat(context.dpOf(80f).toFloat(), context.dpOf(48f).toFloat()).apply {
                duration = GlanceMotion.LONG * 2
                interpolator = GlanceMotion.MOVE
                addUpdateListener { surface.fill.cornerRadius = it.animatedValue as Float }
                start()
            }
        }
    }

    companion object {
        /** The warning under each section that names apps this phone does not have. */
        fun notes(ui: GlanceUi, missing: Map<BackupSection, Int>): Map<BackupSection, CharSequence> =
            missing.filterValues { it > 0 }.mapValues { (_, count) -> ui.resources.getQuantityString(R.plurals.backup_apps_missing, count, count) }

        /** How many of each section's apps are not installed. Asks the package manager, so off the main thread. */
        fun missingApps(context: android.content.Context, snapshot: SettingsSnapshot, sections: Set<BackupSection>): Map<BackupSection, Int> =
            sections.associateWith { section ->
                section.packagesIn(snapshot).count { runCatching { context.packageManager.getPackageInfo(it, 0) }.isFailure }
            }
    }
}
