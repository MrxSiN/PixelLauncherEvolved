package my.github.MrxSiN.pixellauncherevolved.feature.settings

import android.app.DatePickerDialog
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

import java.time.LocalDate

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.focus.FocusPagesDialog
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceFormats
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOption
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOption.Type
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOptions
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceSource
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceSources
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceWhen
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.RemoteSource
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.more.NotificationPick
import my.github.MrxSiN.pixellauncherevolved.glance.CalendarList
import my.github.MrxSiN.pixellauncherevolved.settings.LauncherSettings

/**
 * One At a Glance source's customization page. The card itself stays in view at the top
 * ([GlanceStage]) while the controls scroll under it: the switch, "When to show", then its options,
 * each as the control its kind calls for, all in place rather than in lists behind lists:
 *
 * - **Set it up**: what the card is about (text, a day, apps, calendars, a widget);
 * - **Style**: how it looks or is written, as buttons or pictured tiles ([ChoiceRail]);
 * - **What it shows**: each part of the card, as a tile that morphs on ([PieceTile]);
 * - **Fine-tune**: numbers, on a slider with its usual stops, a step either way, or typed ([NumberDial]).
 *
 * Every change is stored at once (`glance_option_<id>_<name>`, `glance_when_<id>`; absent is the
 * default) and played on the preview. Reset takes the card back to its defaults and can be undone;
 * tokens and the hosted widget are left alone.
 */
internal class GlanceStudio(
    private val ui: GlanceUi,
    private val source: GlanceSource,
    private val calendars: CalendarList?,
    private val onClosed: () -> Unit,
) {
    private val context = ui.context
    private val preferences = LauncherSettings.preferences(context)
    private val options = GlanceOptions.of(source)
    private val switchKey = GlanceSources.key(source)
    private val stage = GlanceStage(ui, source) { preferences.getBoolean(switchKey, false) }
    private val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val fields = ArrayList<InlineField>()

    /** What Reset took away, until the next change. */
    private var undo: Map<String, String>? = null
    private lateinit var reset: TextView

    fun show() {
        build()
        ExpressivePage(context)
            .title(ui.string(source.titleRes))
            .description(ui.string(source.descriptionRes))
            .backLabel(ui.string(R.string.action_navigate_up))
            .header(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16f), dp(4f), dp(16f), dp(4f))
                addView(stage, wide())
            })
            .content(body)
            .onClose {
                fields.forEach(InlineField::flush)
                onClosed()
            }
            .show()
    }

    // ---- Storing -----------------------------------------------------------------------------

    private fun key(option: GlanceOption) = GlanceOptions.key(source.id, option.name)

    private fun current(option: GlanceOption): String? = preferences.getString(key(option), null)?.takeIf { it.isNotEmpty() }

    private fun store(option: GlanceOption, value: String?) = put(key(option), value, option)

    private fun put(key: String, value: String?, option: GlanceOption? = null) {
        preferences.edit().apply { if (value.isNullOrEmpty()) remove(key) else putString(key, value) }.apply()
        undo = null
        drawReset()
        stage.touched(option)
    }

    // ---- The page ----------------------------------------------------------------------------

    private fun build() {
        fields.clear()
        body.removeAllViews()
        body.isFocusableInTouchMode = true
        body.setPadding(dp(16f), 0, dp(16f), 0)
        body.addView(GlanceSourceDialog.mainSwitch(ui, preferences.getBoolean(switchKey, false)) { on ->
            preferences.edit().putBoolean(switchKey, on).apply()
            stage.touched()
        }, wide())
        body.addView(
            GlanceWhenCard(ui, preferences.getString(GlanceWhen.key(source), null)) { rule -> put(GlanceWhen.key(source), rule.format()) },
            wide(8f),
        )
        section(R.string.studio_setup, options.filter { it.type in SETUP })
        section(R.string.studio_style, options.filter { it.type == Type.PATTERN || it.type == Type.CHOICE && it.customRes == 0 })
        pieces(options.filter { it.type == Type.TOGGLE })
        section(R.string.studio_limits, options.filter { it.type == Type.CHOICE && it.customRes != 0 })
        reset = TextView(context).apply {
            ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.ON_SECONDARY_CONTAINER)
            gravity = Gravity.CENTER
            minHeight = dp(56f)
            setPadding(dp(28f), 0, dp(28f), 0)
            background = Surface(context, ExpressiveRole.SECONDARY_CONTAINER.of(context), dp(28f).toFloat()).drawable
            isClickable = true
            isFocusable = true
            setOnClickListener { reset() }
            GlanceMotion.pressable(this, 0.94f)
        }
        body.addView(reset, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(32f)
            gravity = Gravity.CENTER_HORIZONTAL
        })
        drawReset()
    }

    private fun section(title: Int, listed: List<GlanceOption>) {
        if (listed.isEmpty()) return
        body.addView(heading(title))
        listed.forEachIndexed { index, option -> body.addView(control(option), wide(if (index == 0) 0f else 8f)) }
    }

    private fun heading(title: Int) = TextView(context).apply {
        text = ui.string(title)
        ExpressiveType.TITLE_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
        isAccessibilityHeading = true
        setPadding(dp(8f), dp(28f), dp(8f), dp(12f))
    }

    /** The card's parts, two tiles to a row; a last one alone takes the whole row. */
    private fun pieces(listed: List<GlanceOption>) {
        if (listed.isEmpty()) return
        body.addView(heading(R.string.studio_pieces))
        listed.chunked(2).forEachIndexed { row, pair ->
            body.addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                isBaselineAligned = false
                pair.forEachIndexed { index, option ->
                    val tile = PieceTile(ui, ui.string(option.titleRes), LOBES[(row * 2 + index) % LOBES.size], GlanceOptions.isOn(option, current(option))) { on ->
                        store(option, if (on == option.on) null else if (on) GlanceOptions.ON else GlanceOptions.OFF)
                    }
                    addView(tile, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { if (index > 0) marginStart = dp(8f) })
                }
            }, wide(if (row == 0) 0f else 8f))
        }
    }

    private fun control(option: GlanceOption): View = when (option.type) {
        Type.TEXT, Type.LINES, Type.SECRET ->
            // A source that asks a server waits until the typing has settled, so half a name is never looked up.
            InlineField(ui, option, current(option), if (source is RemoteSource) ASK_MS else TYPE_MS) { store(option, it) }.also { fields += it }
        Type.PATTERN -> formats(option)
        Type.CHOICE -> if (option.customRes != 0) NumberDial(ui, option, current(option)) { store(option, it) } else choices(option)
        Type.DATE -> day(option)
        Type.WIDGET -> PickCard(ui, ui.string(option.titleRes)).apply {
            fun draw(animate: Boolean) = show(GlanceWidgetOption.label(context, current(option)) ?: ui.string(option.defaultRes), listOf(ui.drawable(R.drawable.ic_glance_widget)), true, animate)
            draw(false)
            setOnClickListener { GlanceWidgetOption.choose(ui, option, current(option)) { store(option, it); draw(true) } }
        }
        Type.CALENDAR -> PickCard(ui, ui.string(option.titleRes)).apply {
            fun draw(animate: Boolean) = show(GlanceSourceDialog.calendarsText(ui, option, current(option), calendars), listOf(ui.drawable(R.drawable.ic_glance_card_calendar)), true, animate)
            draw(false)
            setOnClickListener { GlanceSourceDialog.pickCalendars(ui, option, calendars, current(option)) { store(option, it); draw(true) } }
        }
        Type.APPS -> apps(option)
        Type.TOGGLE -> View(context)
    }

    private fun choices(option: GlanceOption): View {
        val values = listOf<String?>(null) + option.choices.map { it.value }
        val labels = listOf(ui.string(option.defaultRes)) + option.choices.map { ui.string(it.labelRes) }
        val pictures = values.map { StudioArt.of(ui, source.id, option.name, it) }
        val chosen = values.indexOf(current(option)).coerceAtLeast(0)
        val picker = if (pictures.all { it == null } && values.size <= GROUP_MOST && labels.all { it.length <= GROUP_LETTERS / values.size }) {
            GlanceButtonGroup(context, labels, chosen) { store(option, values[it]) }
        } else {
            ChoiceRail(context, labels.mapIndexed { i, label -> ChoiceRail.Entry(label, pictures[i]) }, chosen) { store(option, values[it]) }
        }
        return ControlCard(ui, ui.string(option.titleRes), picker, bleed = picker is ChoiceRail)
    }

    /** Dates and times as they would read now, then the person's own way of writing them. */
    private fun formats(option: GlanceOption): View {
        val holder = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        fun draw() {
            val now = System.currentTimeMillis()
            val listed = option.choices.map { it.value }
            val set = current(option)
            val own = set?.takeIf { it !in listed }
            val phone = if (listed.first().contains('m')) GlanceFormats.clock(context, null, now) else android.text.format.DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), if (source.kind == GlanceSource.Kind.CARD) "EEEEMMMMd" else "MMMd")
                .let { GlanceFormats.write(it, now) }.orEmpty()
            val entries = listOf(ChoiceRail.Entry(phone, null, ui.string(R.string.studio_format_phone))) +
                listed.map { ChoiceRail.Entry(GlanceFormats.write(it, now) ?: it) } +
                ChoiceRail.Entry(GlanceFormats.write(own, now) ?: ui.string(R.string.studio_format_own), ui.drawable(R.drawable.ic_edit_icon))
            holder.removeAllViews()
            holder.addView(ChoiceRail(context, entries, if (own != null) entries.lastIndex else listed.indexOf(set) + 1, again = true) { index ->
                when (index) {
                    0 -> store(option, null)
                    entries.lastIndex -> GlanceSourceDialog.editPattern(ui, option, set ?: listed.first(), onDone = { store(option, it); draw() }, onClosed = { draw() })
                    else -> store(option, listed[index - 1])
                }
            }, wide())
        }
        draw()
        return ControlCard(ui, ui.string(option.titleRes), holder, bleed = true)
    }

    private fun day(option: GlanceOption): View = DayCard(ui, ui.string(option.titleRes)).apply {
        fun stored() = runCatching { LocalDate.parse(current(option)) }.getOrNull()
        show(stored(), animate = false)
        setOnClickListener {
            val day = stored() ?: LocalDate.now()
            DatePickerDialog(context, { _, year, month, dayOfMonth ->
                store(option, LocalDate.of(year, month + 1, dayOfMonth).toString())
                show(stored(), animate = true)
            }, day.year, day.monthValue - 1, day.dayOfMonth).show()
        }
    }

    /** The apps picked, by their icons; none is what the option says it is without any. */
    private fun apps(option: GlanceOption): View = PickCard(ui, ui.string(option.titleRes)).apply {
        fun draw(animate: Boolean) {
            val chosen = NotificationPick.apps(current(option)).toList()
            val manager = context.packageManager
            val icons = chosen.mapNotNull { runCatching { manager.getApplicationIcon(it) }.getOrNull() }
            val words = if (chosen.isEmpty()) ui.string(option.defaultRes) else if (chosen.size == 1) runCatching { manager.getApplicationInfo(chosen[0], 0).loadLabel(manager) }.getOrDefault(chosen[0])
            else ui.string(R.string.glance_notification_apps_count, chosen.size)
            show(words, icons.ifEmpty { listOf<Drawable?>(ui.drawable(R.drawable.ic_drawer_menu_apps)) }, icons.isEmpty(), animate)
        }
        draw(false)
        setOnClickListener {
            FocusPagesDialog.readThen(context, { GlanceSourceDialog.launchableApps(context) }) { apps ->
                GlanceSourceDialog.pickMany(ui, option, apps, NotificationPick.apps(current(option)), icons = true) { store(option, it); draw(true) }
            }
        }
    }

    // ---- Reset -------------------------------------------------------------------------------

    /** What Reset clears: a token is never shown again, and a widget's id would be left behind. */
    private fun resettable(): Map<String, String> =
        (options.filter { it.type != Type.SECRET && it.type != Type.WIDGET }.map(::key) + GlanceWhen.key(source))
            .mapNotNull { key -> preferences.getString(key, null)?.takeIf { it.isNotEmpty() }?.let { key to it } }.toMap()

    private fun drawReset() {
        val possible = undo != null || resettable().isNotEmpty()
        reset.text = ui.string(if (undo != null) R.string.studio_undo else R.string.studio_reset)
        reset.isEnabled = possible
        reset.animate().alpha(if (possible) 1f else 0.38f).setDuration(GlanceMotion.SHORT).start()
    }

    private fun reset() {
        fields.forEach(InlineField::flush)
        val back = undo
        val taken = if (back == null) resettable() else null
        preferences.edit().apply {
            back?.forEach { (key, value) -> putString(key, value) }
            taken?.keys?.forEach(::remove)
        }.apply()
        body.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        // The controls are made again from what is stored now; the way back stays until the next change.
        body.animate().alpha(0f).setDuration(GlanceMotion.SHORT).withEndAction {
            build()
            undo = taken
            drawReset()
            body.animate().alpha(1f).setDuration(GlanceMotion.MEDIUM).start()
        }.start()
        stage.touched()
    }

    private fun wide(top: Float = 0f) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }

    private fun dp(value: Float): Int = context.dpOf(value)

    private companion object {
        val SETUP = setOf(Type.TEXT, Type.LINES, Type.SECRET, Type.DATE, Type.APPS, Type.CALENDAR, Type.WIDGET)

        /** The shapes the parts' tiles turn into, one after another. */
        val LOBES = intArrayOf(8, 4, 12, 6, 10, 5, 9)
        const val GROUP_MOST = 3
        const val GROUP_LETTERS = 42
        const val TYPE_MS = 250L
        const val ASK_MS = 800L
    }
}
