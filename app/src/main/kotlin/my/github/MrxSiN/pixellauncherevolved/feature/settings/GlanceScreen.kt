package my.github.MrxSiN.pixellauncherevolved.feature.settings

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

import androidx.annotation.StringRes

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.catalog.FeatureCatalog
import my.github.MrxSiN.pixellauncherevolved.core.Logger
import my.github.MrxSiN.pixellauncherevolved.feature.focus.FocusPagesDialog
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOptions
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlancePrefs
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceSource
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceSources
import my.github.MrxSiN.pixellauncherevolved.glance.CalendarAccessActivity
import my.github.MrxSiN.pixellauncherevolved.settings.LauncherSettings
import my.github.MrxSiN.pixellauncherevolved.settings.SettingsStore

/** What the At a Glance screen and its sheets need: a themed activity context and this module's strings. */
internal class GlanceUi(val context: Context, val resources: Resources, val modulePackage: String, val logger: Logger) {
    /** Formatted only with [args]: a plain text ("At 10% free or less") may hold a percent sign. */
    fun string(@StringRes id: Int, vararg args: Any): String = if (args.isEmpty()) resources.getString(id) else resources.getString(id, *args)

    fun drawable(id: Int): Drawable? = runCatching { resources.getDrawable(id, context.theme) }.getOrNull()
}

/**
 * At a Glance's settings, built the way Android's Material 3 Expressive settings are:
 *
 * - a live, swipeable preview at the top, with **Live** and **Try** ([GlancePreviewView]);
 * - **Cards** and **Extras**: the ones switched on, as tiles two to a row, each with its icon and a
 *   short state ("On", "Charging"). A tap opens its customization page ([GlanceStudio]): its switch,
 *   when it shows and its options; switched off there, the tile leaves. Touch and hold a tile to drag
 *   it into place ([DragGrid]). Cards hold one more tile, **Pixel's At a Glance**, the launcher's own
 *   pages, to drag among them. **Add** beside each heading opens the rest in a sheet ([GlanceAddSheet]);
 * - **Every home screen**, the placement switch, as a card of its own;
 * - a calendar note only while a calendar source is on and this module's app cannot read it.
 *
 * Every change is stored at once, the content feature applies it live, and the preview follows.
 * Opened from Home settings and from **Customize** in the menu a long press on At a Glance opens.
 */
internal class GlanceScreen(private val ui: GlanceUi, private val settings: SettingsStore) {

    private val context = ui.context
    private val preferences = LauncherSettings.preferences(context)
    private lateinit var column: LinearLayout
    private lateinit var calendarNote: View
    private val counters = HashMap<GlanceSource.Kind, TextView>()
    private lateinit var preview: GlancePreviewView

    /** The preview inside a strip as wide as the screen, which is what pins and what the band fills. */
    private lateinit var holder: android.widget.FrameLayout

    fun show() {
        column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), 0, dp(16f), 0)
            preview = GlancePreviewView(ui)
            holder = android.widget.FrameLayout(context).apply {
                setPadding(dp(16f), 0, dp(16f), 0)
                // Drawn above the rows it is pinned over while the screen scrolls.
                translationZ = dp(4f).toFloat()
                addView(preview)
            }
            preview.bandOn(holder)
            // Out over this column's side padding, so the strip spans the screen: children are
            // clipped to the padding unless told otherwise.
            clipChildren = false
            clipToPadding = false
            addView(holder, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = -dp(16f)
                marginEnd = -dp(16f)
            })
            calendarNote = buildCalendarNote()
            addView(calendarNote, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16f) })
            section(this, GlanceSource.Kind.CARD, R.string.glance_section_cards)
            section(this, GlanceSource.Kind.EXTRA, R.string.glance_section_extras)
            addView(heading(R.string.glance_section_plugins, null))
            addView(pluginsCard())
            addView(heading(R.string.glance_section_where, null))
            addView(placementCard())
            addView(resetButton(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(28f)
            })
        }
        updateCalendarNote(animate = false)

        ExpressivePage(context)
            .title(ui.string(R.string.settings_page_glance))
            .backLabel(ui.string(R.string.app_labels_back))
            .content(column)
            .show()
        // Back from the permission screens: the note leaves, and the cards read again at once. Health
        // Connect finishes a grant a moment after its screen closes, so it is looked at once more.
        column.viewTreeObserver.addOnWindowFocusChangeListener { focused ->
            if (!focused || calendarNote.visibility != View.VISIBLE) return@addOnWindowFocusChangeListener
            recheckAccess()
            column.postDelayed(::recheckAccess, LATE_GRANT_MS)
        }
        enter()
        pinPreview()
    }

    /**
     * Keeps the preview's panel in view while the screen scrolls: once its top would pass under the
     * status bar, it is moved down by as much, so the tiles scroll beneath it and every change can be
     * watched as it is made. It lets go again when scrolled back up.
     */
    private fun pinPreview() {
        var scroll: View? = column
        while (scroll != null && scroll !is android.widget.ScrollView) scroll = scroll.parent as? View
        val pager = scroll as? android.widget.ScrollView ?: return
        pager.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            runCatching {
                var top = 0
                var at: View? = holder
                while (at != null && at !== pager) {
                    top += at.top
                    at = at.parent as? View
                }
                val edge = scrollY + pager.paddingTop
                // Never past the end of the screen's own column.
                val room = (column.height - holder.top - preview.panelHeight).coerceAtLeast(0)
                val shift = (edge - top).coerceIn(0, room)
                holder.translationY = shift.toFloat()
                preview.setPinned(shift > 0)
            }.onFailure { ui.logger.warn("The At a Glance preview could not stay in view", it) }
        }
    }

    /** "Reset At a Glance": every card and extra off, every choice back to its default, after asking. */
    private fun resetButton(): View = TextView(context).apply {
        text = ui.string(R.string.glance_reset)
        ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.PRIMARY)
        gravity = Gravity.CENTER
        minHeight = dp(48f)
        setPadding(dp(24f), 0, dp(24f), 0)
        background = Surface(context, 0, dp(24f).toFloat(), ExpressiveRole.OUTLINE_VARIANT.of(context)).drawable
        isClickable = true
        isFocusable = true
        GlanceMotion.pressable(this, 0.95f)
        setOnClickListener {
            ExpressiveDialog(context)
                .icon(ui.drawable(R.drawable.ic_glance_tune))
                .title(ui.string(R.string.glance_reset_title))
                .message(ui.string(R.string.glance_reset_message))
                .confirm(ui.string(R.string.glance_reset_confirm)) {
                    GlancePrefs(preferences).replace(my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceChoices())
                    GlancePrefs(preferences).forgetPrivate()
                    performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
                    rebuild(GlanceSource.Kind.CARD)
                    rebuild(GlanceSource.Kind.EXTRA)
                    updateCalendarNote(animate = true)
                }
                .dismiss(context.getString(android.R.string.cancel))
                .show()
        }
    }

    /** Each block rises into place one after another as the screen opens. */
    private fun enter() {
        for (i in 0 until column.childCount) {
            val child = column.getChildAt(i)
            child.alpha = 0f
            if (child !== holder) child.translationY = dp(28f).toFloat()
            child.animate().alpha(1f).apply { if (child !== holder) translationY(0f) }.setStartDelay(120L + i * 45L)
                .setDuration(GlanceMotion.LONG).setInterpolator(GlanceMotion.ENTER).start()
        }
    }

    // ---- Sections ----------------------------------------------------------------------------

    private fun heading(@StringRes title: Int, kind: GlanceSource.Kind?): View = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(8f), dp(28f), 0, dp(12f))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply {
                text = ui.string(title)
                ExpressiveType.TITLE_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
            })
            if (kind != null) {
                addView(TextView(context).apply {
                    ExpressiveType.BODY_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE_VARIANT)
                    counters[kind] = this
                })
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (kind != null) addView(addButton(kind))
    }

    /** A tonal pill: icon and "Add". */
    private fun addButton(kind: GlanceSource.Kind): View {
        val surface = Surface(context, ExpressiveRole.SECONDARY_CONTAINER.of(context), dp(20f).toFloat())
        val ink = ExpressiveRole.ON_SECONDARY_CONTAINER.of(context)
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = surface.drawable
            setPadding(dp(14f), 0, dp(18f), 0)
            minimumHeight = dp(40f)
            isClickable = true
            isFocusable = true
            addView(ImageView(context).apply {
                setImageDrawable(ui.drawable(R.drawable.ic_glance_add)?.mutate())
                imageTintList = ColorStateList.valueOf(ink)
            }, LinearLayout.LayoutParams(dp(18f), dp(18f)).apply { marginEnd = dp(8f) })
            addView(TextView(context).apply {
                text = ui.string(R.string.glance_add)
                ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
                setTextColor(ink)
            })
            setOnClickListener { add(kind) }
            GlanceMotion.pressable(this, 0.94f)
        }
    }

    private fun section(column: LinearLayout, kind: GlanceSource.Kind, @StringRes title: Int) {
        column.addView(heading(title, kind))
        column.addView(grid(kind))
        count(kind)
    }

    private fun isOn(source: GlanceSource): Boolean = preferences.getBoolean(GlanceSources.key(source), false)

    /** Every id in the order settings shows them: cards with [GlancePrefs.STOCK] among them, then extras. */
    private fun shownOrder(): List<String> {
        val order = GlancePrefs(preferences).order()
        val ids = GlancePrefs.ordered(GlanceSources.all, order) { it.id }
        return GlancePrefs.withStock(ids.filter { it.kind == GlanceSource.Kind.CARD }.map { it.id }, order) +
            ids.filter { it.kind == GlanceSource.Kind.EXTRA }.map { it.id }
    }

    /** The ids [kind]'s grid shows, in order: those switched on, and for cards the launcher's own. */
    private fun shownIds(kind: GlanceSource.Kind): List<String> {
        val byId = GlanceSources.all.associateBy { it.id }
        return shownOrder().filter { id ->
            if (id == GlancePrefs.STOCK) kind == GlanceSource.Kind.CARD else byId[id]?.let { it.kind == kind && isOn(it) } == true
        }
    }

    /** [kind]'s tiles, dragged into order; a finished drag stores `glance_order` at once. */
    private fun grid(kind: GlanceSource.Kind): View {
        val ids = shownIds(kind).toMutableList()
        val byId = GlanceSources.all.associateBy { it.id }
        val tiles = ids.map { id -> if (id == GlancePrefs.STOCK) stockTile() else tile(byId.getValue(id)) }
        return DragGrid(context, tiles, ui.string(R.string.glance_order_up), ui.string(R.string.glance_order_down)) { from, to ->
            ids.add(to, ids.removeAt(from))
            GlancePrefs(preferences).setOrder(GlancePrefs.reorder(shownOrder(), ids))
        }
    }

    private fun count(kind: GlanceSource.Kind) {
        val on = GlanceSources.all.count { it.kind == kind && isOn(it) }
        val shown = on + if (kind == GlanceSource.Kind.CARD) 1 else 0
        val text = if (on == 0) ui.string(R.string.glance_count_none) else ui.resources.getQuantityString(R.plurals.glance_count_on, on, on)
        counters[kind]?.text = if (shown >= 2) ui.string(R.string.glance_count_and_hint, text) else text
    }

    /** The launcher's own At a Glance pages, as a tile that is always on and moves; a tap chooses whether your cards hide them. */
    private fun stockTile(): GlanceTile = GlanceTile(context, ui.drawable(R.drawable.ic_glance_card_date), ui.string(R.string.glance_stock_title), null).apply {
        val key = GlanceOptions.key(GlancePrefs.STOCK, GlancePrefs.STOCK_HIDE)
        fun status() = ui.string(
            if (preferences.getString(key, null) == GlancePrefs.HIDE_WITH_CARDS) R.string.glance_stock_status_hidden else R.string.glance_stock_status,
        )
        set(true, status(), animate = false)
        setOnClickListener {
            FocusPagesDialog.choose(
                context, ui.resources, ui.string(R.string.glance_stock_title),
                listOf(null to ui.string(R.string.glance_stock_hide_never), GlancePrefs.HIDE_WITH_CARDS to ui.string(R.string.glance_stock_hide_cards)),
                preferences.getString(key, null),
            ) { value, _ ->
                preferences.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
                set(true, status(), animate = true)
            }
        }
    }

    /** A source's tile: tap turns it on or off, the sliders open its sheet. */
    private fun tile(source: GlanceSource): GlanceTile {
        val key = GlanceSources.key(source)
        // Shown but unavailable when Pixel Launcher lacks what the source reads.
        val allowed = source.permission?.let { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED } ?: true
        val icon = ui.drawable(iconOf(source.id))
        lateinit var tile: GlanceTile

        fun status(on: Boolean): CharSequence = when {
            !allowed -> ui.string(R.string.glance_tile_unavailable)
            !on -> ui.string(R.string.glance_sheet_off)
            else -> GlanceSourceDialog.summary(ui, source) ?: ui.string(R.string.glance_sheet_on)
        }

        fun refresh(animate: Boolean) {
            val on = allowed && preferences.getBoolean(key, false)
            // Switched off in its sheet: it leaves the grid, and Add lists it again.
            if (!preferences.getBoolean(key, false)) {
                rebuild(source.kind)
                updateCalendarNote(animate)
                return
            }
            tile.set(on, status(on), animate)
            count(source.kind)
            updateCalendarNote(animate)
        }

        val open = { GlanceSourceDialog.open(ui, source) { refresh(animate = true) } }
        tile = GlanceTile(context, icon, ui.string(source.titleRes), open)
        tile.tuneIcon(ui.drawable(R.drawable.ic_glance_tune), ui.string(R.string.glance_tile_settings, ui.string(source.titleRes)))
        tile.setOnClickListener { open() }
        if (!allowed) tile.alpha = UNAVAILABLE
        tile.set(allowed && preferences.getBoolean(key, false), status(allowed && preferences.getBoolean(key, false)), animate = false)
        return tile
    }

    /** The way into plugins: what they are, on a card in the tertiary colour. */
    private fun pluginsCard(): View {
        val ink = ExpressiveRole.ON_TERTIARY_CONTAINER.of(context)
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Surface(context, ExpressiveRole.TERTIARY_CONTAINER.of(context), dp(28f).toFloat()).drawable
            setPadding(dp(16f), dp(18f), dp(20f), dp(18f))
            isClickable = true
            isFocusable = true
            addView(android.widget.FrameLayout(context).apply {
                background = CookieDrawable(12, ink).apply { amount = 1f }
                addView(ImageView(context).apply {
                    setImageDrawable(ui.drawable(R.drawable.ic_scene_plugin)?.mutate())
                    imageTintList = ColorStateList.valueOf(ExpressiveRole.TERTIARY_CONTAINER.of(context))
                }, android.widget.FrameLayout.LayoutParams(dp(24f), dp(24f), Gravity.CENTER))
            }, LinearLayout.LayoutParams(dp(52f), dp(52f)).apply { marginEnd = dp(16f) })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply {
                    text = ui.string(R.string.glance_plugins_title)
                    ExpressiveType.TITLE_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
                    setTextColor(ink)
                })
                addView(TextView(context).apply {
                    text = ui.string(R.string.glance_plugins_summary)
                    ExpressiveType.BODY_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
                    setTextColor(ink)
                })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            setOnClickListener { GlancePluginsSheet(ui, isOn = { id -> preferences.getBoolean(GlanceSources.KEY_PREFIX + id, false) }).show() }
            GlanceMotion.pressable(this, 0.97f)
        }
    }

    /** "Every home screen": the placement switch, as a card with a short line under its name. */
    private fun placementCard(): View {
        val entry = FeatureCatalog.GLANCE_ALL_SCREENS
        val surface = Surface(context, ExpressiveRole.SURFACE_BRIGHT.of(context), dp(28f).toFloat())
        val toggle = Switch(context)
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = surface.drawable
            setPadding(dp(20f), dp(18f), dp(16f), dp(18f))
            isClickable = true
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply {
                    text = ui.string(R.string.glance_where_all_title)
                    ExpressiveType.TITLE_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
                })
                addView(TextView(context).apply {
                    text = ui.string(R.string.glance_where_all_summary)
                    ExpressiveType.BODY_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE_VARIANT)
                })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(toggle.apply {
                isChecked = entry.shown(settings[entry.setting])
                setOnCheckedChangeListener { _, on -> settings.put(entry.setting, entry.stored(on)) }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(12f) })
            setOnClickListener { toggle.toggle() }
            GlanceMotion.pressable(this, 0.98f)
        }
    }

    // ---- Calendar ----------------------------------------------------------------------------

    /** A tertiary note, shown only while a source on needs a permission the module's app does not hold yet ([GlanceSource.moduleAccess]). */
    private fun buildCalendarNote(): View {
        val surface = Surface(context, ExpressiveRole.TERTIARY_CONTAINER.of(context), dp(28f).toFloat())
        val ink = ExpressiveRole.ON_TERTIARY_CONTAINER.of(context)
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = surface.drawable
            setPadding(dp(20f), dp(16f), dp(20f), dp(16f))
            isClickable = true
            addView(ImageView(context).apply {
                setImageDrawable(ui.drawable(R.drawable.ic_glance_card_calendar)?.mutate())
                imageTintList = ColorStateList.valueOf(ink)
            }, LinearLayout.LayoutParams(dp(24f), dp(24f)).apply { marginEnd = dp(16f) })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply {
                    text = ui.string(R.string.glance_calendar_note_title)
                    ExpressiveType.TITLE_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
                    setTextColor(ink)
                })
                addView(TextView(context).apply {
                    calendarNoteText = this
                    ExpressiveType.BODY_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
                    setTextColor(ink)
                })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            setOnClickListener {
                context.startActivity(
                    Intent().setComponent(ComponentName(ui.modulePackage, CalendarAccessActivity::class.java.name))
                        .putExtra(CalendarAccessActivity.EXTRA_PERMISSIONS, missingAccess().toTypedArray())
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            GlanceMotion.pressable(this, 0.97f)
        }
    }

    private lateinit var calendarNoteText: TextView

    /** What was missing when the note was last brought up to date. */
    private var missing: Set<String> = emptySet()

    private fun recheckAccess() {
        val before = missing
        updateCalendarNote(animate = true)
        val granted = before - missing
        if (granted.isNotEmpty()) GlanceSources.all.filter { isOn(it) && it.moduleAccess.any(granted::contains) }.forEach { it.onOptionsChanged() }
    }

    private fun updateCalendarNote(animate: Boolean) {
        if (!::calendarNote.isInitialized) return
        missing = missingAccess()
        val shown = missing.isNotEmpty()
        // Which cards still wait, so an answer to one of several shows as progress.
        val waiting = GlanceSources.all.filter { isOn(it) && it.moduleAccess.any(missing::contains) }.map { ui.string(it.titleRes) }
        if (shown) calendarNoteText.text = ui.string(R.string.glance_calendar_note_for, android.icu.text.ListFormatter.getInstance().format(waiting))
        if ((calendarNote.visibility == View.VISIBLE) == shown) return
        if (animate) TransitionManager.beginDelayedTransition(column, AutoTransition().setDuration(GlanceMotion.MEDIUM).setInterpolator(GlanceMotion.MOVE))
        calendarNote.visibility = if (shown) View.VISIBLE else View.GONE
    }

    /** The module-app permissions that sources switched on need and the module's app does not hold. */
    private fun missingAccess(): Set<String> = GlanceSources.all.filter(::isOn).flatMapTo(LinkedHashSet()) { it.moduleAccess }
        .filterTo(LinkedHashSet()) { context.packageManager.checkPermission(it, ui.modulePackage) != PackageManager.PERMISSION_GRANTED }

    // ---- Add -------------------------------------------------------------------------------

    /** The sources of [kind] not switched on, in the Add sheet ([GlanceAddSheet]). */
    private fun add(kind: GlanceSource.Kind) {
        val off = GlanceSources.all.filter { it.kind == kind && !isOn(it) }
        GlanceAddSheet(ui, kind, off, ::switchOn).show()
    }

    /**
     * Switches [source] on, last among those shown, and answers true; one Pixel Launcher cannot run
     * yet opens its sheet instead, which says why, and answers false.
     */
    private fun switchOn(source: GlanceSource): Boolean {
        val allowed = source.permission?.let { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED } ?: true
        if (!allowed) {
            GlanceSourceDialog.open(ui, source) { rebuild(source.kind) }
            return false
        }
        // Last among those shown, wherever an earlier order put it.
        GlancePrefs(preferences).setOrder(GlancePrefs.reorder(shownOrder(), shownIds(source.kind) + source.id))
        preferences.edit().putBoolean(GlanceSources.key(source), true).apply()
        rebuild(source.kind)
        updateCalendarNote(animate = true)
        return true
    }

    /** Lays [kind]'s tiles out again from what is stored, sliding them into their new places. */
    private fun rebuild(kind: GlanceSource.Kind) {
        val heading = counters[kind]?.parent?.parent as? View ?: return
        val at = column.indexOfChild(heading) + 1
        TransitionManager.beginDelayedTransition(column, AutoTransition().setDuration(GlanceMotion.MEDIUM).setInterpolator(GlanceMotion.MOVE))
        column.removeViewAt(at)
        column.addView(grid(kind), at)
        count(kind)
    }

    private fun dp(value: Float): Int = context.dpOf(value)

    companion object {
        private const val UNAVAILABLE = 0.55f
        private const val LATE_GRANT_MS = 1_500L

        /** Each source's tile icon, by its stable id; a source without one shows the date icon. */
        fun iconOf(id: String): Int = when (id) {
            "torch" -> R.drawable.ic_glance_torch
            "calendar", "calendar_next" -> R.drawable.ic_glance_card_calendar
            "date", "date_short" -> R.drawable.ic_glance_card_date
            "clock", "time" -> R.drawable.ic_glance_card_clock
            "greeting" -> R.drawable.ic_glance_greeting
            "notifications" -> R.drawable.ic_glance_notification
            "widget" -> R.drawable.ic_glance_widget
            "alarm" -> R.drawable.ic_glance_alarm
            "battery", "charging", "charging_speed" -> R.drawable.ic_glance_extra_battery
            "heat" -> R.drawable.ic_glance_thermostat
            "storage" -> R.drawable.ic_glance_storage
            "connectivity" -> R.drawable.ic_glance_cloud_off
            "now_playing", "music", "resume", "ambient_music" -> R.drawable.ic_glance_music
            "live" -> R.drawable.ic_glance_live
            "weather" -> R.drawable.ic_glance_weather
            "sun" -> R.drawable.ic_glance_greeting
            "birthdays" -> R.drawable.ic_glance_cake
            "countdown" -> R.drawable.ic_glance_card_calendar
            "commute" -> R.drawable.ic_glance_directions
            "world_clock" -> R.drawable.ic_glance_world
            "new_app" -> R.drawable.ic_glance_new_app
            "app_time" -> R.drawable.ic_glance_hourglass
            "note" -> R.drawable.ic_glance_note
            "headphone_battery" -> R.drawable.ic_glance_headphones
            "smart_home" -> R.drawable.ic_scene_home
            "steps" -> R.drawable.ic_scene_steps
            "travel" -> R.drawable.ic_when_airplane
            "delivery" -> R.drawable.ic_scene_parcel
            "todo" -> R.drawable.ic_scene_todo
            "devices" -> R.drawable.ic_scene_devices
            "rates" -> R.drawable.ic_scene_rates
            "automation" -> R.drawable.ic_scene_bolt
            "air" -> R.drawable.ic_scene_air
            "moon" -> R.drawable.ic_when_night
            "time_left" -> R.drawable.ic_glance_hourglass
            "water" -> R.drawable.ic_scene_water
            "focus" -> R.drawable.ic_scene_focus
            else -> if (id.startsWith("wellbeing")) R.drawable.ic_glance_more_wellbeing else R.drawable.ic_glance_card_date
        }
    }
}
