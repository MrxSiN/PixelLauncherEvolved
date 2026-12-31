package my.github.MrxSiN.pixellauncherevolved.feature.settings

import android.animation.ValueAnimator
import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.AsyncTask
import android.os.Bundle
import android.provider.Settings as SystemSettings
import android.text.TextUtils
import android.transition.TransitionManager
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

import java.util.Calendar

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.catalog.Settings
import my.github.MrxSiN.pixellauncherevolved.core.ExpressiveMotion
import my.github.MrxSiN.pixellauncherevolved.feature.focus.FocusModeIcons
import my.github.MrxSiN.pixellauncherevolved.feature.focus.FocusPagesDialog
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceRule
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceWhen
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.Cookie
import my.github.MrxSiN.pixellauncherevolved.feature.stacks.StackPlaces
import my.github.MrxSiN.pixellauncherevolved.focus.ProviderFocusSource
import my.github.MrxSiN.pixellauncherevolved.focus.SharedPreferencesFocusStore
import my.github.MrxSiN.pixellauncherevolved.glance.CalendarAccessActivity
import my.github.MrxSiN.pixellauncherevolved.settings.LauncherSettings

/**
 * "When to show" in a source's sheet: what is chosen as a small pile of shapes and a sentence. A tap
 * opens [GlanceWhenPicker] in a dialog of its own, so the sheet stays short.
 */
internal class GlanceWhenCard(private val ui: GlanceUi, stored: String?, private val onChange: (GlanceRule) -> Unit) : LinearLayout(ui.context) {

    private var rule = GlanceRule.parse(stored)
    private val pile = LinearLayout(context)
    private val words = TextView(context)

    /** The picker's icons, read off the main thread and held so the resources keep them, for its first open. */
    @Volatile
    private var icons: List<Drawable?> = emptyList()

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = Surface(context, ExpressiveRole.SURFACE_BRIGHT.of(context), context.dpOf(28f).toFloat()).drawable
        minimumHeight = context.dpOf(80f)
        setPadding(context.dpOf(16f), context.dpOf(14f), context.dpOf(20f), context.dpOf(14f))
        isClickable = true
        isFocusable = true
        addView(pile)
        addView(LinearLayout(context).apply {
            orientation = VERTICAL
            addView(TextView(context).apply {
                text = ui.string(R.string.glance_sheet_when)
                ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.PRIMARY)
            })
            addView(words.apply {
                ExpressiveType.TITLE_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            })
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = context.dpOf(14f) })
        setOnClickListener { open() }
        GlanceMotion.pressable(this, 0.97f)
        draw(animate = false)
        AsyncTask.execute { icons = GlanceWhen.values.map { ui.drawable(WhenLook.icon(it)) } }
    }

    private fun open() {
        val picker = GlanceWhenPicker(ui, rule) { next ->
            rule = next
            onChange(next)
        }
        ExpressiveDialog(context)
            .title(ui.string(R.string.glance_sheet_when))
            .content(picker)
            .dismiss(ui.string(R.string.glance_when_reset)) { picker.clear() }
            .confirm(ui.string(R.string.glance_order_done))
            .show()
            .setOnDismissListener { draw(animate = true) }
        picker.enter()
    }

    private fun draw(animate: Boolean) {
        words.text = GlanceSourceDialog.ruleText(ui, rule)
        pile.removeAllViews()
        val shown: List<String?> = rule.values.take(PILE).ifEmpty { listOf(null) }
        shown.forEachIndexed { index, value ->
            val time = value != null && GlanceWhen.needsClock(value)
            val fill = when {
                value == null -> ExpressiveRole.SECONDARY_CONTAINER
                time -> ExpressiveRole.TERTIARY_CONTAINER
                else -> ExpressiveRole.PRIMARY
            }
            val glyph = when {
                value == null -> ExpressiveRole.ON_SECONDARY_CONTAINER
                time -> ExpressiveRole.ON_TERTIARY_CONTAINER
                else -> ExpressiveRole.ON_PRIMARY
            }
            val badge = FrameLayout(context).apply {
                // Cut out of the one under it by a rim in the card's own colour.
                background = CookieDrawable(WhenLook.lobes(value), fill.of(context)).apply {
                    amount = 1f
                    rim(ExpressiveRole.SURFACE_BRIGHT.of(context), context.dpOf(2f).toFloat())
                }
                addView(ImageView(context).apply {
                    setImageDrawable(WhenLook.drawable(ui, value))
                    imageTintList = ColorStateList.valueOf(glyph.of(context))
                }, FrameLayout.LayoutParams(context.dpOf(22f), context.dpOf(22f), Gravity.CENTER))
            }
            pile.addView(badge, LayoutParams(context.dpOf(48f), context.dpOf(48f)).apply { if (index > 0) marginStart = -context.dpOf(14f) })
            if (animate) {
                badge.scaleX = 0f; badge.scaleY = 0f; badge.rotation = -90f
                badge.animate().scaleX(1f).scaleY(1f).rotation(0f).setStartDelay(index * 60L)
                    .setDuration(GlanceMotion.LONG).setInterpolator(WhenLook.SPRING).start()
            }
        }
    }

    private companion object {
        /** The most shapes piled up; the sentence names the rest. */
        const val PILE = 3
    }
}

/**
 * Picks when a source shows, any number of conditions together ([GlanceRule]): the rule as a sentence,
 * whether any or all have to hold, the day as a landscape whose hours fill up as they are picked
 * ([DayWave]), a custom time, weekdays or weekends, and, in titled sections, the phone's states, Modes
 * and saved places as shapes that morph from a circle. [onChange] hears every change at once. Only the
 * Modes, which are read off the main thread, arrive after the rest.
 */
internal class GlanceWhenPicker(private val ui: GlanceUi, initial: GlanceRule, private val onChange: (GlanceRule) -> Unit) : LinearLayout(ui.context) {

    private val chosen = LinkedHashSet(initial.values)
    private var all = initial.all
    private val sentence = TextView(context)
    private val day = DayWave(ui) { toggle(it) }
    private val custom = CustomTimeRow(ui, onEdit = ::editCustom, onClear = { replaceCustom(null) })
    private val week = DayPair(ui) { toggle(it) }
    private val states = StateGrid(ui, inPicker = true) { toggle(it) }
    private val match = GlanceButtonGroup(
        context, listOf(ui.string(R.string.glance_when_any), ui.string(R.string.glance_when_all)), if (all) 1 else 0,
    ) { index ->
        all = index == 1
        performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
        changed()
    }

    init {
        orientation = VERTICAL
        val side = context.dpOf(16f)
        setPadding(side, 0, side, 0)
        addView(sentence.apply {
            ExpressiveType.TITLE_LARGE.applyTo(this, ExpressiveRole.PRIMARY)
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            setAutoSizeTextTypeUniformWithConfiguration(SENTENCE_MIN_SP, SENTENCE_MAX_SP, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            setPadding(context.dpOf(8f), 0, context.dpOf(8f), 0)
        }, LayoutParams(LayoutParams.MATCH_PARENT, context.dpOf(56f)))
        // Above the choices: under them all it would be out of sight.
        addView(match, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dpOf(4f) })
        addView(day, LayoutParams(LayoutParams.MATCH_PARENT, context.dpOf(132f)).apply { topMargin = context.dpOf(12f) })
        addView(custom, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dpOf(8f) })
        addView(week, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dpOf(8f) })
        addView(states, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addScoped()
        draw(animate = false)
    }

    /**
     * The saved places, and the Modes while "Use Mode-specific home screens" is on: the launcher reads
     * which Modes are on for that alone. A chosen one that is gone still has a tile, to take it out.
     */
    private fun addScoped() {
        val preferences = LauncherSettings.preferences(context)
        val places = StackPlaces.parse(preferences.getString(StackPlaces.KEY, null))
            .map { GlanceWhen.PLACE_PREFIX + it.id to it.name as CharSequence }
        fun gone(prefix: String, listed: List<Pair<String, CharSequence>>) = chosen
            .filter { value -> value.startsWith(prefix) && listed.none { it.first == value } }
            .map { it to GlanceSourceDialog.whenText(ui, it) as CharSequence }
        states.section(R.string.glance_when_group_places, places + gone(GlanceWhen.PLACE_PREFIX, places), order = PLACES)

        fun modes(listed: List<Pair<String, CharSequence>>, icons: Map<String, Drawable?> = emptyMap()) =
            states.section(R.string.glance_when_group_modes, listed + gone(GlanceWhen.MODE_PREFIX, listed), order = MODES, icons = icons)
        if (!LauncherSettings.store(context)[Settings.FOCUS_HOME_SCREENS]) return modes(emptyList())
        val source = ProviderFocusSource(context.contentResolver, ui.modulePackage, ui.logger)
        FocusPagesDialog.readThen(context, {
            val snapshot = source.snapshot()
            val listed = snapshot.modes.filter { it.isEnabled }.takeIf { snapshot.isReadable }.orEmpty()
            // Read here as well: they come out of other apps' packages.
            listed to listed.associate { GlanceWhen.MODE_PREFIX + it.id to WhenLook.modeDrawable(ui, it.icon) }
        }) { (listed, icons) ->
            // Kept so the sentence can name it, and its shape draw it, without reading the Modes again.
            SharedPreferencesFocusStore(preferences).remember(listed)
            modes(listed.map { GlanceWhen.MODE_PREFIX + it.id to it.name }, icons)
        }
    }

    /** Plays the arrival: the day rises, the sun travels to now, and the shapes pop in one after another. */
    fun enter() {
        day.enter()
        states.enter()
    }

    /** Back to always. */
    fun clear() {
        chosen.clear()
        changed()
    }

    private fun toggle(value: String) {
        val on = chosen.add(value)
        if (!on) chosen.remove(value)
        performHapticFeedback(if (on) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF)
        changed()
    }

    private fun customTime(): String? = chosen.firstOrNull { GlanceWhen.parseCustom(it) >= 0 }

    private fun editCustom() = GlanceSourceDialog.editCustomTime(ui, customTime()) { replaceCustom(it) }

    private fun replaceCustom(value: String?) {
        chosen.removeAll { GlanceWhen.parseCustom(it) >= 0 }
        if (value != null) chosen += value
        changed()
    }

    private fun changed() {
        onChange(GlanceRule(chosen, all))
        draw(animate = true)
    }

    private fun draw(animate: Boolean) {
        val rule = GlanceRule(chosen, all)
        val text = if (rule.values.isEmpty()) ui.string(R.string.glance_when_hint) else GlanceSourceDialog.ruleText(ui, rule)
        if (sentence.text.toString() != text) {
            sentence.text = text
            if (animate) {
                sentence.animate().cancel()
                sentence.alpha = 0f
                sentence.translationY = context.dpOf(10f).toFloat()
                sentence.animate().alpha(1f).translationY(0f).setDuration(GlanceMotion.LONG).setInterpolator(WhenLook.SPRING).start()
            }
        }
        day.show(chosen, customTime(), animate)
        custom.show(customTime(), animate)
        week.show(chosen, animate)
        states.show(chosen, animate)
        val matters = rule.canMatchAll
        for (i in 0 until match.childCount) match.getChildAt(i).isEnabled = matters
        val alpha = if (matters) 1f else DISABLED_ALPHA
        if (animate) match.animate().alpha(alpha).setDuration(GlanceMotion.MEDIUM).start() else match.alpha = alpha
    }

    private companion object {
        const val SENTENCE_MIN_SP = 12
        const val SENTENCE_MAX_SP = 22
        const val DISABLED_ALPHA = 0.38f

        /** Where these sections stand: after the phone's states. */
        const val MODES = 100
        const val PLACES = 101
    }
}

/**
 * The phone's states ([GlanceWhen.stateValues]) as grids of [WhenTile]s in titled sections; [onToggle]
 * hears each tap and [show] draws what is chosen. [inPicker] adds what some of them still wait for
 * ([WhenNeeds]), and leaves the sections that open out of sight, below the dialog's edge, for the frames
 * after its first, one each.
 */
internal class StateGrid(private val ui: GlanceUi, private val inPicker: Boolean = false, private val onToggle: (String) -> Unit) : LinearLayout(ui.context) {

    private val tiles = LinkedHashMap<String, WhenTile>()
    private val look = WhenTile.Look(context)
    private var chosen: Set<String> = emptySet()

    init {
        orientation = VERTICAL
        var room = if (inPicker) ExpressiveDialog.maxHeight(context) - context.dpOf(ABOVE_DP) else Int.MAX_VALUE
        var made = 0
        while (made < STATES.size && room > 0) {
            room -= context.dpOf(TITLE_DP + ROW_DP * ((STATES[made].second.size + COLUMNS - 1) / COLUMNS))
            states(made++)
        }
        if (made < STATES.size) post(object : Runnable {
            override fun run() {
                states(made++)
                if (made < STATES.size) postOnAnimation(this)
            }
        })
    }

    private fun states(index: Int) {
        val (title, values) = STATES[index]
        val footer = if (inPicker && title == R.string.glance_when_group_happening) WhenNeeds(ui) else null
        section(title, values.map { it to ui.string(GlanceSourceDialog.shortLabel(it)) }, index, footer)
    }

    /** A titled grid of [values] and their names, before those of a higher [order]; nothing when there are none. */
    fun section(title: Int, values: List<Pair<String, CharSequence>>, order: Int, footer: View? = null, icons: Map<String, Drawable?> = emptyMap()) {
        if (values.isEmpty()) return
        val at = (0 until childCount).firstOrNull { getChildAt(it).tag as Int > order } ?: childCount
        addView(LinearLayout(context).apply {
            tag = order
            orientation = VERTICAL
            addView(TextView(context).apply {
                text = ui.string(title)
                ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.PRIMARY)
                isAccessibilityHeading = true
                setPadding(context.dpOf(8f), context.dpOf(20f), context.dpOf(8f), 0)
            })
            for (row in values.chunked(COLUMNS)) {
                // A short last row stays centred, its tiles as wide as the others.
                addView(LinearLayout(context).apply {
                    orientation = HORIZONTAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    weightSum = COLUMNS.toFloat()
                    for ((value, name) in row) {
                        val tile = WhenTile(ui, value, name, look, icons[value] ?: WhenLook.drawable(ui, value))
                        tile.set(value in chosen, animate = false)
                        tile.setOnClickListener { onToggle(value) }
                        tiles[value] = tile
                        addView(tile, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                    }
                }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dpOf(10f) })
            }
            if (footer != null) addView(footer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }, at, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    fun show(chosen: Set<String>, animate: Boolean) {
        this.chosen = chosen
        for ((value, tile) in tiles) tile.set(value in chosen, animate)
    }

    /** The shapes pop in one after another; those far enough down to be out of sight together. */
    fun enter() = tiles.values.forEachIndexed { index, tile -> tile.enter(ENTER_AFTER_MS + min(index, ENTER_STEPS) * ENTER_STEP_MS) }

    private companion object {
        const val COLUMNS = 4

        /** The least the picker's part above the grid takes, and a section's title and row: less than drawn builds more at once, never less. */
        const val ABOVE_DP = 340f
        const val TITLE_DP = 36f
        const val ROW_DP = 88f
        const val ENTER_AFTER_MS = 80L
        const val ENTER_STEP_MS = 30L
        const val ENTER_STEPS = 12

        val STATES = listOf(
            R.string.glance_when_group_sound to listOf(
                GlanceWhen.MUSIC, GlanceWhen.HEADPHONES, GlanceWhen.BLUETOOTH, GlanceWhen.SILENT, GlanceWhen.VIBRATE, GlanceWhen.DND,
            ),
            R.string.glance_when_group_power to listOf(
                GlanceWhen.CHARGING, GlanceWhen.UNPLUGGED, GlanceWhen.FULL, GlanceWhen.WIRELESS,
                GlanceWhen.HALF_BATTERY, GlanceWhen.LOW_BATTERY, GlanceWhen.SAVER,
            ),
            R.string.glance_when_group_network to listOf(
                GlanceWhen.WIFI, GlanceWhen.MOBILE, GlanceWhen.OFFLINE, GlanceWhen.SIGN_IN,
                GlanceWhen.ROAMING, GlanceWhen.VPN, GlanceWhen.AIRPLANE,
            ),
            R.string.glance_when_group_phone to listOf(GlanceWhen.HOT, GlanceWhen.TORCH, GlanceWhen.DARK, GlanceWhen.LOW_STORAGE),
            R.string.glance_when_group_happening to listOf(
                GlanceWhen.CALL, GlanceWhen.ALARM, GlanceWhen.EVENT, GlanceWhen.NAVIGATION,
                GlanceWhen.TIMER, GlanceWhen.PROGRESS, GlanceWhen.NOTIFICATION,
            ),
        )
    }
}

/**
 * What the activity conditions still wait for, each as a row that opens where to allow it. A row is there
 * only while its access is missing, and leaves once the person is back from allowing it.
 */
private class WhenNeeds(private val ui: GlanceUi) : LinearLayout(ui.context) {

    private val dots = row(R.drawable.ic_glance_notification, R.string.glance_when_dots_title, R.string.glance_when_dots_summary) {
        // Settings' own page for it, at its switch, as the launcher's Notification dots row opens it.
        Intent(NOTIFICATION_SETTINGS).putExtra(SHOW_KEY, BADGING).putExtra(SHOW_ARGUMENTS, Bundle().apply { putString(SHOW_KEY, BADGING) })
    }
    private val calendar = row(R.drawable.ic_glance_card_calendar, R.string.glance_when_calendar_title, R.string.glance_when_calendar_summary) {
        Intent().setComponent(ComponentName(ui.modulePackage, CalendarAccessActivity::class.java.name))
            .putExtra(CalendarAccessActivity.EXTRA_PERMISSIONS, arrayOf(Manifest.permission.READ_CALENDAR))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    init {
        orientation = VERTICAL
        for (row in listOf(dots, calendar)) {
            addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dpOf(12f) })
        }
        check()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) check()
    }

    private fun check() {
        val dotsOn = runCatching { SystemSettings.Secure.getInt(context.contentResolver, BADGING, 1) == 1 }.getOrDefault(true)
        val calendarOn = context.packageManager.checkPermission(Manifest.permission.READ_CALENDAR, ui.modulePackage) == PackageManager.PERMISSION_GRANTED
        show(dots, !dotsOn)
        show(calendar, !calendarOn)
    }

    private fun show(row: View, shown: Boolean) {
        if ((row.visibility == View.VISIBLE) == shown) return
        if (isLaidOut) TransitionManager.beginDelayedTransition(rootView as ViewGroup, GlanceMotion.reflow())
        row.visibility = if (shown) View.VISIBLE else View.GONE
    }

    private fun row(icon: Int, title: Int, summary: Int, open: () -> Intent) = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = Surface(context, ExpressiveRole.SURFACE_BRIGHT.of(context), context.dpOf(24f).toFloat()).drawable
        setPadding(context.dpOf(16f), context.dpOf(12f), context.dpOf(16f), context.dpOf(12f))
        isClickable = true
        isFocusable = true
        addView(ImageView(context).apply {
            setImageDrawable(ui.drawable(icon)?.mutate())
            imageTintList = ColorStateList.valueOf(ExpressiveRole.PRIMARY.of(context))
        }, LayoutParams(context.dpOf(24f), context.dpOf(24f)).apply { marginEnd = context.dpOf(16f) })
        addView(LinearLayout(context).apply {
            orientation = VERTICAL
            addView(TextView(context).apply {
                text = ui.string(title)
                ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
            })
            addView(TextView(context).apply {
                text = ui.string(summary)
                ExpressiveType.BODY_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE_VARIANT)
            })
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        setOnClickListener {
            runCatching { context.startActivity(open()) }.onFailure { ui.logger.warn("Could not open the settings a condition needs: $it") }
        }
        GlanceMotion.pressable(this, 0.97f)
    }

    private companion object {
        const val BADGING = "notification_badging"
        const val NOTIFICATION_SETTINGS = "android.settings.NOTIFICATION_SETTINGS"
        const val SHOW_KEY = ":settings:fragment_args_key"
        const val SHOW_ARGUMENTS = ":settings:show_fragment_args"
    }
}

/** Weekdays and weekends side by side, by the time controls: they narrow a time to those days when all must hold. */
private class DayPair(ui: GlanceUi, onToggle: (String) -> Unit) : LinearLayout(ui.context) {

    private class Day(val value: String, val view: TextView, val surface: Surface)

    private val days = GlanceWhen.dayValues.map { value ->
        val surface = Surface(context, ExpressiveRole.SURFACE_BRIGHT.of(context), context.dpOf(24f).toFloat())
        val view = TextView(context).apply {
            text = ui.string(GlanceSourceDialog.shortLabel(value))
            ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
            gravity = Gravity.CENTER
            minHeight = context.dpOf(48f)
            background = surface.drawable
            isClickable = true
            isFocusable = true
            setOnClickListener { onToggle(value) }
        }
        GlanceMotion.pressable(view, 0.95f)
        Day(value, view, surface)
    }

    init {
        orientation = HORIZONTAL
        days.forEachIndexed { index, day ->
            addView(day.view, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { if (index > 0) marginStart = context.dpOf(8f) })
        }
    }

    fun show(chosen: Set<String>, animate: Boolean) {
        for (day in days) {
            val on = day.value in chosen
            // Read out by TalkBack as selected.
            day.view.isSelected = on
            val fill = (if (on) ExpressiveRole.TERTIARY_CONTAINER else ExpressiveRole.SURFACE_BRIGHT).of(context)
            if (animate && day.surface.color != fill) GlanceMotion.color(day.surface.color, fill) { day.surface.color = it } else if (!animate) day.surface.color = fill
            day.view.setTextColor((if (on) ExpressiveRole.ON_TERTIARY_CONTAINER else ExpressiveRole.ON_SURFACE).of(context))
        }
    }
}

/** How each condition looks: its icon, and the shape it takes when chosen. */
private object WhenLook {
    val SPRING = ExpressiveMotion.spatialSpring(GlanceMotion.LONG)

    fun drawable(ui: GlanceUi, value: String?): Drawable? {
        val mode = value?.takeIf { it.startsWith(GlanceWhen.MODE_PREFIX) }?.removePrefix(GlanceWhen.MODE_PREFIX)
            ?: return ui.drawable(icon(value))?.mutate()
        return modeDrawable(ui, SharedPreferencesFocusStore(LauncherSettings.preferences(ui.context)).iconOf(mode))
    }

    /** The icon Settings shows beside a Mode, by its [name]. */
    fun modeDrawable(ui: GlanceUi, name: String?): Drawable? =
        (FocusModeIcons.load(ui.context, name) ?: ui.drawable(R.drawable.ic_when_mode))?.mutate()

    fun icon(value: String?): Int = when (value) {
        null -> R.drawable.ic_glance_check
        GlanceWhen.MUSIC -> R.drawable.ic_glance_music
        GlanceWhen.HEADPHONES -> R.drawable.ic_glance_headphones
        GlanceWhen.CHARGING -> R.drawable.ic_glance_extra_battery_charging
        GlanceWhen.WIFI -> R.drawable.ic_when_wifi
        GlanceWhen.MOBILE -> R.drawable.ic_when_mobile
        GlanceWhen.LOW_BATTERY -> R.drawable.ic_when_low
        GlanceWhen.SAVER -> R.drawable.ic_when_saver
        GlanceWhen.OFFLINE -> R.drawable.ic_glance_cloud_off
        GlanceWhen.VPN -> R.drawable.ic_when_vpn
        GlanceWhen.AIRPLANE -> R.drawable.ic_when_airplane
        GlanceWhen.DND -> R.drawable.ic_when_dnd
        GlanceWhen.MORNING -> R.drawable.ic_when_morning
        GlanceWhen.AFTERNOON -> R.drawable.ic_when_afternoon
        GlanceWhen.EVENING -> R.drawable.ic_when_evening
        GlanceWhen.NIGHT -> R.drawable.ic_when_night
        GlanceWhen.UNPLUGGED -> R.drawable.ic_when_unplugged
        GlanceWhen.FULL -> R.drawable.ic_when_full
        GlanceWhen.WIRELESS -> R.drawable.ic_when_wireless
        GlanceWhen.HALF_BATTERY -> R.drawable.ic_when_half
        GlanceWhen.HOT -> R.drawable.ic_glance_thermostat
        GlanceWhen.BLUETOOTH -> R.drawable.ic_when_bluetooth
        GlanceWhen.CALL -> R.drawable.ic_when_call
        GlanceWhen.SILENT -> R.drawable.ic_when_silent
        GlanceWhen.VIBRATE -> R.drawable.ic_when_vibrate
        GlanceWhen.TORCH -> R.drawable.ic_glance_torch
        GlanceWhen.DARK -> R.drawable.ic_when_dark
        GlanceWhen.LOW_STORAGE -> R.drawable.ic_glance_storage
        GlanceWhen.SIGN_IN -> R.drawable.ic_when_sign_in
        GlanceWhen.ROAMING -> R.drawable.ic_glance_world
        GlanceWhen.ALARM -> R.drawable.ic_glance_alarm
        GlanceWhen.EVENT -> R.drawable.ic_glance_card_calendar
        GlanceWhen.NOTIFICATION -> R.drawable.ic_glance_notification
        GlanceWhen.NAVIGATION -> R.drawable.ic_glance_directions
        GlanceWhen.TIMER -> R.drawable.ic_glance_hourglass
        GlanceWhen.PROGRESS -> R.drawable.ic_when_download
        GlanceWhen.WEEKDAYS, GlanceWhen.WEEKENDS -> R.drawable.ic_glance_card_date
        else -> when {
            value.startsWith(GlanceWhen.PLACE_PREFIX) -> R.drawable.ic_when_place
            else -> R.drawable.ic_glance_card_clock
        }
    }

    /** Lobes round the edge: four is a clover, six to nine a cookie, twelve a sun. */
    fun lobes(value: String?): Int = when (value) {
        GlanceWhen.MUSIC, GlanceWhen.WIFI, GlanceWhen.AIRPLANE, GlanceWhen.FULL, GlanceWhen.CALL, GlanceWhen.DARK, GlanceWhen.TIMER -> 4
        GlanceWhen.CHARGING, GlanceWhen.OFFLINE, GlanceWhen.AFTERNOON, GlanceWhen.HOT, GlanceWhen.TORCH, GlanceWhen.ALARM, GlanceWhen.WIRELESS -> 12
        GlanceWhen.HEADPHONES, GlanceWhen.SAVER, GlanceWhen.VPN, GlanceWhen.EVENING, GlanceWhen.BLUETOOTH, GlanceWhen.SIGN_IN, GlanceWhen.EVENT -> 6
        GlanceWhen.DND, GlanceWhen.MOBILE, GlanceWhen.NIGHT, GlanceWhen.VIBRATE, GlanceWhen.ROAMING, GlanceWhen.PROGRESS -> 9
        else -> 7
    }
}

/** A shape between a circle ([amount] 0) and a cookie of [lobes] (1), past which a spring may carry it. */
internal class CookieDrawable(private val lobes: Int, color: Int) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private var rim: Paint? = null
    private var rimWidth = 0f
    private val path = Path()
    var amount = 0f
        set(value) {
            field = value
            invalidateSelf()
        }

    /** In radians. */
    var turn = 0f
        set(value) {
            field = value
            invalidateSelf()
        }

    var color: Int
        get() = paint.color
        set(value) {
            paint.color = value
            invalidateSelf()
        }

    fun rim(color: Int, width: Float) {
        rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        rimWidth = width
    }

    override fun draw(canvas: Canvas) {
        val radius = min(bounds.width(), bounds.height()) / 2f
        rim?.let { canvas.drawPath(outline(radius), it) }
        canvas.drawPath(outline(radius - rimWidth), paint)
    }

    private fun outline(radius: Float): Path {
        Cookie.path(path, bounds.exactCenterX(), bounds.exactCenterY(), radius, lobes, amount, turn)
        return path
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** One state of the phone: an icon on a circle that turns into its own shape and fills when chosen. */
private class WhenTile(ui: GlanceUi, value: String, name: CharSequence, private val look: Look, drawable: Drawable?) : LinearLayout(ui.context) {

    /** A grid's colours, read once for all its tiles. */
    class Look(context: Context) {
        val off = ExpressiveRole.SURFACE_BRIGHT.of(context)
        val on = ExpressiveRole.PRIMARY.of(context)
        val inkOff: ColorStateList = ColorStateList.valueOf(ExpressiveRole.ON_SURFACE_VARIANT.of(context))
        val inkOn: ColorStateList = ColorStateList.valueOf(ExpressiveRole.ON_PRIMARY.of(context))
    }

    private val shape = CookieDrawable(WhenLook.lobes(value), look.off)
    private val icon = ImageView(context)
    private var running: ValueAnimator? = null
    private var chosen = false

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        isClickable = true
        isFocusable = true
        addView(FrameLayout(context).apply {
            background = shape
            addView(icon.apply { setImageDrawable(drawable) },
                FrameLayout.LayoutParams(context.dpOf(24f), context.dpOf(24f), Gravity.CENTER))
        }, LayoutParams(context.dpOf(60f), context.dpOf(60f)))
        addView(TextView(context).apply {
            text = name
            ExpressiveType.LABEL_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
            gravity = Gravity.CENTER_HORIZONTAL
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dpOf(4f) })
        GlanceMotion.pressable(this, 0.88f)
        paint()
    }

    fun enter(delay: Long) {
        val badge = getChildAt(0)
        badge.scaleX = 0.4f; badge.scaleY = 0.4f; badge.alpha = 0f
        badge.animate().scaleX(1f).scaleY(1f).alpha(1f).setStartDelay(delay).setDuration(GlanceMotion.LONG).setInterpolator(WhenLook.SPRING)
            .withEndAction { badge.animate().startDelay = 0L }.start()
    }

    fun set(chosen: Boolean, animate: Boolean) {
        if (chosen == this.chosen) return
        this.chosen = chosen
        running?.cancel()
        paint()
        val amount = if (chosen) 1f else 0f
        val fill = if (chosen) look.on else look.off
        if (!animate) {
            shape.amount = amount
            shape.color = fill
            return
        }
        GlanceMotion.color(shape.color, fill) { shape.color = it }
        val from = shape.amount
        val turned = shape.turn
        running = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = GlanceMotion.LONG
            interpolator = WhenLook.SPRING
            addUpdateListener {
                val t = it.animatedValue as Float
                shape.amount = from + (amount - from) * t
                shape.turn = turned + (if (chosen) TURN else -TURN) * t
            }
            start()
        }
        icon.scaleX = 0.6f; icon.scaleY = 0.6f
        icon.animate().scaleX(1f).scaleY(1f).setDuration(GlanceMotion.LONG).setInterpolator(WhenLook.SPRING).start()
    }

    private fun paint() {
        // Read out by TalkBack as selected.
        isSelected = chosen
        icon.imageTintList = if (chosen) look.inkOn else look.inkOff
    }

    private companion object {
        const val TURN = (PI / 2).toFloat()
    }
}

/** The custom time: a pill that opens its editor, and once a time is set names it and can take it away again. */
private class CustomTimeRow(private val ui: GlanceUi, onEdit: () -> Unit, onClear: () -> Unit) : LinearLayout(ui.context) {

    private val surface = Surface(context, ExpressiveRole.SURFACE_BRIGHT.of(context), context.dpOf(24f).toFloat())
    private val icon = ImageView(context)
    private val label = TextView(context)
    private val clear = ImageView(context)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = surface.drawable
        minimumHeight = context.dpOf(48f)
        setPadding(context.dpOf(16f), 0, context.dpOf(4f), 0)
        isClickable = true
        isFocusable = true
        setOnClickListener { onEdit() }
        addView(icon.apply { setImageDrawable(ui.drawable(R.drawable.ic_glance_card_clock)?.mutate()) }, LayoutParams(context.dpOf(20f), context.dpOf(20f)))
        addView(label.apply {
            ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = context.dpOf(12f) })
        addView(clear.apply {
            setImageDrawable(ui.drawable(R.drawable.ic_glance_close)?.mutate())
            contentDescription = ui.string(R.string.glance_when_custom_clear)
            background = Surface(context, 0, context.dpOf(24f).toFloat()).drawable
            val inset = context.dpOf(14f)
            setPadding(inset, inset, inset, inset)
            setOnClickListener { onClear() }
        }, LayoutParams(context.dpOf(48f), context.dpOf(48f)))
        GlanceMotion.pressable(this, 0.97f)
    }

    fun show(value: String?, animate: Boolean) {
        val set = value != null
        isSelected = set
        label.text = if (set) GlanceSourceDialog.whenText(ui, value) else ui.string(R.string.glance_when_custom)
        val fill = (if (set) ExpressiveRole.TERTIARY_CONTAINER else ExpressiveRole.SURFACE_BRIGHT).of(context)
        if (animate && surface.color != fill) GlanceMotion.color(surface.color, fill) { surface.color = it } else if (!animate) surface.color = fill
        val text = (if (set) ExpressiveRole.ON_TERTIARY_CONTAINER else ExpressiveRole.ON_SURFACE).of(context)
        label.setTextColor(text)
        icon.imageTintList = ColorStateList.valueOf(text)
        clear.imageTintList = ColorStateList.valueOf(text)
        clear.visibility = if (set) View.VISIBLE else View.INVISIBLE
    }
}

/**
 * The day as a landscape, from five in the morning to five the next: a hill as high as the sun is, cut
 * into the four parts of the day at their real hours. A part fills from the ground up when picked and
 * drains when not; the custom time is a line along the ridge; the sun, a moon at night, stands at now.
 *
 * Each part is a view of its own laid over its hours, so touch and TalkBack need nothing special.
 * With [onScrub] (Demo) the sun can also be dragged along the hill, answering the minute it is at.
 */
internal class DayWave(ui: GlanceUi, private val onScrub: ((Int) -> Unit)? = null, private val onToggle: (String) -> Unit) : LinearLayout(ui.context) {

    private class Part(val value: String, val from: Float, val to: Float) {
        var chosen = false
        var level = 0f
        var running: ValueAnimator? = null
        lateinit var icon: ImageView
        lateinit var label: TextView
        lateinit var view: View
    }

    private val parts = listOf(
        Part(GlanceWhen.MORNING, 0f, 7f / 24),
        Part(GlanceWhen.AFTERNOON, 7f / 24, 12f / 24),
        Part(GlanceWhen.EVENING, 12f / 24, 17f / 24),
        Part(GlanceWhen.NIGHT, 17f / 24, 1f),
    )

    private val ground = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ExpressiveRole.SURFACE_BRIGHT.of(context) }
    private val water = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ExpressiveRole.TERTIARY_CONTAINER.of(context) }
    private val ridge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ExpressiveRole.TERTIARY.of(context)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = context.dpOf(5f).toFloat()
    }
    private val path = Path()
    private val clip = Path()
    private val sun = CookieDrawable(8, ExpressiveRole.PRIMARY.of(context)).apply {
        // Kept apart from a filled part of the day by a rim in the dialog's colour.
        rim(ExpressiveRole.SURFACE_CONTAINER_HIGH.of(context), context.dpOf(3f).toFloat())
    }
    private var now = fractionOf(Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) })
    private var sunAt = now

    /** How far the hill has risen as the picker opens. */
    private var risen = 1f
    private var customFrom = -1f
    private var customTo = -1f
    private var customDrawn = 0f

    init {
        orientation = HORIZONTAL
        setWillNotDraw(false)
        for (part in parts) {
            part.icon = ImageView(context).apply { setImageDrawable(WhenLook.drawable(ui, part.value)) }
            part.label = TextView(context).apply {
                text = ui.string(GlanceSourceDialog.shortLabel(part.value))
                ExpressiveType.LABEL_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
                gravity = Gravity.CENTER
                maxLines = 1
                setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            }
            part.view = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                setPadding(context.dpOf(4f), 0, context.dpOf(4f), context.dpOf(12f))
                isClickable = true
                isFocusable = true
                addView(part.icon, LayoutParams(context.dpOf(24f), context.dpOf(24f)))
                addView(part.label, LayoutParams(LayoutParams.MATCH_PARENT, context.dpOf(18f)).apply { topMargin = context.dpOf(2f) })
                setOnClickListener { onToggle(part.value) }
            }
            addView(part.view, LayoutParams(0, LayoutParams.MATCH_PARENT, part.to - part.from))
            paint(part)
        }
    }

    fun show(chosen: Set<String>, custom: String?, animate: Boolean) {
        for (part in parts) {
            val on = part.value in chosen
            if (on == part.chosen) continue
            part.chosen = on
            paint(part)
            part.running?.cancel()
            val to = if (on) 1f else 0f
            if (!animate) {
                part.level = to
                continue
            }
            val from = part.level
            part.running = run(GlanceMotion.LONG) { part.level = from + (to - from) * it }
            part.icon.scaleX = 0.6f; part.icon.scaleY = 0.6f
            part.icon.animate().scaleX(1f).scaleY(1f).setDuration(GlanceMotion.LONG).setInterpolator(WhenLook.SPRING).start()
        }
        val packed = GlanceWhen.parseCustom(custom)
        val from = if (packed < 0) -1f else fractionOf(GlanceWhen.customStart(packed))
        val to = if (packed < 0) -1f else fractionOf(GlanceWhen.customEnd(packed))
        if (from != customFrom || to != customTo) {
            customFrom = from
            customTo = to
            if (animate && from >= 0f) run(GlanceMotion.LONG) { customDrawn = it.coerceIn(0f, 1f) } else customDrawn = 1f
        }
        invalidate()
    }

    fun enter() {
        risen = 0f
        sunAt = 0f
        run(GlanceMotion.LONG) { risen = it }
        travel(SUN_MS)
    }

    /** Sends the sun to [minute] of the day. */
    fun sunTo(minute: Int) {
        now = fractionOf(minute)
        travel(GlanceMotion.LONG)
    }

    private var travelling: ValueAnimator? = null

    private fun travel(length: Long) {
        travelling?.cancel()
        travelling = ValueAnimator.ofFloat(sunAt, now).apply {
            duration = length
            interpolator = GlanceMotion.ENTER
            addUpdateListener { sunAt = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private var downX = 0f
    private var dragging = false

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (onScrub == null) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = event.x; dragging = false }
            MotionEvent.ACTION_MOVE -> if (abs(event.x - downX) > ViewConfiguration.get(context).scaledTouchSlop) {
                dragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
            }
        }
        return dragging
    }

    @SuppressLint("ClickableViewAccessibility") // Every part of the day is a view TalkBack can press.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val scrub = onScrub ?: return super.onTouchEvent(event)
        if (event.actionMasked != MotionEvent.ACTION_MOVE || !dragging || width == 0) return dragging
        travelling?.cancel()
        val along = (event.x / width).coerceIn(0f, LAST)
        sunAt = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) LAST - along else along
        now = sunAt
        // Quarters of an hour, so a drag asks for a new preview at most 96 times across the day.
        val minute = ((sunAt * DAY / STEP_MINUTES).toInt() * STEP_MINUTES + DAY_START) % DAY
        if (minute != scrubbed) {
            scrubbed = minute
            performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
            scrub(minute)
        }
        invalidate()
        return true
    }

    private var scrubbed = -1

    private fun run(length: Long, onFrame: (Float) -> Unit): ValueAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = length
        interpolator = WhenLook.SPRING
        addUpdateListener { onFrame(it.animatedValue as Float); invalidate() }
        start()
    }

    private fun paint(part: Part) {
        part.view.isSelected = part.chosen
        val color = (if (part.chosen) ExpressiveRole.ON_TERTIARY_CONTAINER else ExpressiveRole.ON_SURFACE_VARIANT).of(context)
        part.icon.imageTintList = ColorStateList.valueOf(color)
        part.label.setTextColor(color)
    }

    /** Where a minute of the day is along the view, 0 at five in the morning. */
    private fun fractionOf(minute: Int): Float = ((minute - DAY_START + DAY) % DAY) / DAY.toFloat()

    private fun xOf(at: Float): Float = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) width * (1f - at) else width * at

    /** The hill's height at [at]: highest at half past one in the afternoon, when the sun is. */
    private fun yOf(at: Float): Float {
        val middle = height * RIDGE_MIDDLE
        val swing = height * RIDGE_SWING
        val top = middle - swing * cos((at - NOON) * 2 * PI.toFloat())
        return height - (height - top) * risen
    }

    /** The land from [from] to [to], up to [level] of the ridge; the surface ripples while it moves. */
    private fun land(from: Float, to: Float, level: Float): Path {
        path.rewind()
        val gap = GAP_DP * resources.displayMetrics.density / 2 / width
        val a = if (from == 0f) from else from + gap
        val b = if (to == 1f) to else to - gap
        val ripple = height * RIPPLE * (1f - level).coerceIn(0f, 1f)
        path.moveTo(xOf(a), height.toFloat())
        for (i in 0..STEPS) {
            val at = a + (b - a) * i / STEPS
            val y = height - (height - yOf(at)) * level + ripple * sin(at * RIPPLES + level * RIPPLES)
            path.lineTo(xOf(at), y)
        }
        path.lineTo(xOf(b), height.toFloat())
        path.close()
        return path
    }

    override fun onDraw(canvas: Canvas) {
        if (width == 0) return
        val radius = context.dpOf(28f).toFloat()
        clip.rewind()
        clip.addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, Path.Direction.CW)
        val saved = canvas.save()
        canvas.clipPath(clip)
        for (part in parts) {
            canvas.drawPath(land(part.from, part.to, 1f), ground)
            if (part.level > 0f) canvas.drawPath(land(part.from, part.to, part.level), water)
        }
        canvas.restoreToCount(saved)
        if (customFrom >= 0f) {
            // Past five in the morning the line goes on from the other end.
            if (customTo > customFrom) line(canvas, customFrom, customTo) else {
                line(canvas, customFrom, 1f)
                if (customTo > 0f) line(canvas, 0f, customTo)
            }
        }
        val size = context.dpOf(15f)
        val x = xOf(sunAt).coerceIn(size.toFloat(), (width - size).toFloat()).toInt()
        val y = yOf(sunAt).toInt()
        sun.amount = if (sunAt < SUNSET) 1f else 0f
        sun.turn = sunAt * SUN_TURNS
        sun.setBounds(x - size, y - size, x + size, y + size)
        sun.draw(canvas)
    }

    private fun line(canvas: Canvas, from: Float, to: Float) {
        path.rewind()
        val end = from + (to - from) * customDrawn
        for (i in 0..STEPS) {
            val at = from + (end - from) * i / STEPS
            if (i == 0) path.moveTo(xOf(at), yOf(at)) else path.lineTo(xOf(at), yOf(at))
        }
        canvas.drawPath(path, ridge)
    }

    private companion object {
        const val DAY = 24 * 60
        const val DAY_START = 5 * 60
        const val NOON = 8.5f / 24
        const val SUNSET = 14f / 24
        const val RIDGE_MIDDLE = 0.33f
        const val RIDGE_SWING = 0.18f
        const val RIPPLE = 0.05f
        const val RIPPLES = 40f
        const val GAP_DP = 3f
        const val STEPS = 28
        const val SUN_MS = 1100L
        const val LAST = 0.9999f
        const val STEP_MINUTES = 15
        const val SUN_TURNS = 12f
    }
}
