package my.github.MrxSiN.pixellauncherevolved.feature.settings

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.icu.text.ListFormatter
import android.icu.util.ULocale
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView


import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.focus.FocusPagesDialog
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceFormats
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOption
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOptions
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceRule
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceSource
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceWhen
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.CalendarBridge
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.more.NotificationPick
import my.github.MrxSiN.pixellauncherevolved.feature.stacks.StackPlaces
import my.github.MrxSiN.pixellauncherevolved.focus.SharedPreferencesFocusStore
import my.github.MrxSiN.pixellauncherevolved.glance.CalendarList
import my.github.MrxSiN.pixellauncherevolved.settings.LauncherSettings

/**
 * Opens an At a Glance source's customization page ([GlanceStudio]), says in words what is set for a
 * source, and holds the small dialogs the page and "When to show" share.
 */
internal object GlanceSourceDialog {

    /** Opens [source]'s page as a Settings screen of its own; [onClosed] runs when it is left. Calendar names are read off the main thread first. */
    fun open(ui: GlanceUi, source: GlanceSource, onClosed: () -> Unit) {
        if (source.options.any { it.type == GlanceOption.Type.CALENDAR }) {
            FocusPagesDialog.readThen(ui.context, { CalendarBridge.calendars(ui.context.contentResolver, ui.modulePackage, ui.logger) }) { calendars ->
                show(ui, source, calendars, onClosed)
            }
        } else {
            show(ui, source, null, onClosed)
        }
    }

    private fun show(ui: GlanceUi, source: GlanceSource, calendars: CalendarList?, onClosed: () -> Unit) =
        PageHost.open(ui.context, ui.string(source.titleRes)) { screen ->
            GlanceStudio(GlanceUi(screen, ui.resources, ui.modulePackage, ui.logger), source, calendars, onClosed).show()
        }

    /** What is set for [source] besides the defaults, in a few words: when it shows, then options. */
    fun summary(ui: GlanceUi, source: GlanceSource): String? {
        val preferences = LauncherSettings.preferences(ui.context)
        val set = ArrayList<String>()
        preferences.getString(GlanceWhen.key(source), null)?.let { set += ruleText(ui, GlanceRule.parse(it)) }
        for (option in GlanceOptions.of(source)) {
            val value = preferences.getString(GlanceOptions.key(source.id, option.name), null)?.takeIf { it.isNotEmpty() } ?: continue
            set += when (option.type) {
                GlanceOption.Type.TEXT, GlanceOption.Type.DATE -> value
                GlanceOption.Type.LINES -> value.lines().filter { it.isNotBlank() }.joinToString(", ")
                GlanceOption.Type.SECRET, GlanceOption.Type.TOGGLE -> continue
                GlanceOption.Type.PATTERN -> GlanceFormats.write(value, System.currentTimeMillis()) ?: continue
                GlanceOption.Type.CALENDAR -> ui.string(R.string.glance_option_calendars_one)
                GlanceOption.Type.APPS -> ui.string(R.string.glance_notification_apps_count, NotificationPick.apps(value).size)
                GlanceOption.Type.WIDGET -> GlanceWidgetOption.label(ui.context, value)?.toString()?.substringBefore(" (") ?: continue
                GlanceOption.Type.CHOICE -> choiceText(ui, option, value)?.let { if (option.name == GlanceOptions.HIDE_AFTER) ui.string(R.string.glance_short_hide, it) else it } ?: continue
            }
        }
        return if (set.isEmpty()) null else set.joinToString(" · ")
    }

    /** A whole "When to show" in words: "Always", "Morning or Charging", "Morning or Evening, and Charging". */
    fun ruleText(ui: GlanceUi, rule: GlanceRule): String {
        val or = ListFormatter.getInstance(ULocale.getDefault(), ListFormatter.Type.OR, ListFormatter.Width.WIDE)
        return when {
            rule.values.isEmpty() -> ui.string(R.string.glance_short_always)
            !rule.all || !rule.canMatchAll -> or.format(rule.values.map { whenText(ui, it) })
            else -> ListFormatter.getInstance(ULocale.getDefault(), ListFormatter.Type.AND, ListFormatter.Width.WIDE)
                .format(rule.groups.map { group -> or.format(group.map { whenText(ui, it) }) })
        }
    }

    /** One "When to show" value as shown: a word or two, a Mode or place by name, or a custom time's range and days. */
    fun whenText(ui: GlanceUi, value: String?): String {
        if (value != null && value.startsWith(GlanceWhen.MODE_PREFIX)) {
            val name = SharedPreferencesFocusStore(LauncherSettings.preferences(ui.context)).nameOf(value.removePrefix(GlanceWhen.MODE_PREFIX))
            return if (name == null) ui.string(R.string.widget_stacks_a_mode) else ui.string(R.string.glance_when_mode, name)
        }
        if (value != null && value.startsWith(GlanceWhen.PLACE_PREFIX)) {
            val name = StackPlaces.parse(LauncherSettings.preferences(ui.context).getString(StackPlaces.KEY, null))
                .firstOrNull { GlanceWhen.PLACE_PREFIX + it.id == value }?.name
            return if (name == null) ui.string(R.string.glance_when_place_gone) else ui.string(R.string.glance_when_at, name)
        }
        val custom = GlanceWhen.parseCustom(value)
        if (custom < 0) return ui.string(shortLabel(value))
        val range = ui.string(R.string.glance_custom_range, clock(ui.context, GlanceWhen.customStart(custom)), clock(ui.context, GlanceWhen.customEnd(custom) % (24 * 60)))
        val days = daysText(ui, GlanceWhen.customDays(custom)) ?: return range
        return ui.string(R.string.glance_custom_range_days, range, days)
    }

    /** A minute of the day in the phone's 12- or 24-hour format. */
    fun clock(context: Context, minute: Int): String {
        val time = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, minute / 60)
            set(java.util.Calendar.MINUTE, minute % 60)
        }
        return android.text.format.DateFormat.getTimeFormat(context).format(time.time)
    }

    /** Days as words: null for every day, "Weekdays", "Weekends", or the short day names. */
    private fun daysText(ui: GlanceUi, days: Int): String? = when (days) {
        GlanceWhen.EVERY_DAY -> null
        WEEKDAYS -> ui.string(R.string.glance_days_weekdays)
        WEEKENDS -> ui.string(R.string.glance_days_weekends)
        else -> (0 until 7).filter { days and (1 shl it) != 0 }.joinToString(", ") { dayName(it, short = true) }
    }

    private fun dayName(day: Int, short: Boolean): String {
        val symbols = java.text.DateFormatSymbols.getInstance()
        return (if (short) symbols.shortWeekdays else symbols.weekdays)[java.util.Calendar.SUNDAY + day]
    }

    /** A choice's words: its label, or the custom number read through its plural. */
    fun choiceText(ui: GlanceUi, option: GlanceOption, value: String?): String? {
        if (value == null) return null
        option.choices.firstOrNull { it.value == value }?.let { return ui.string(it.labelRes) }
        val number = value.toIntOrNull()?.takeIf { it > 0 && option.customRes != 0 } ?: return null
        return ui.resources.getQuantityString(option.customRes, number, number)
    }

    /** A "When to show" value in a word or two, for chips and tiles. */
    fun shortLabel(value: String?): Int = when (value) {
        null -> R.string.glance_short_always
        GlanceWhen.MUSIC -> R.string.glance_short_music
        GlanceWhen.CHARGING -> R.string.glance_short_charging
        GlanceWhen.WIFI -> R.string.glance_short_wifi
        GlanceWhen.MOBILE -> R.string.glance_short_mobile
        GlanceWhen.HEADPHONES -> R.string.glance_short_headphones
        GlanceWhen.LOW_BATTERY -> R.string.glance_short_low_battery
        GlanceWhen.SAVER -> R.string.glance_short_saver
        GlanceWhen.OFFLINE -> R.string.glance_short_offline
        GlanceWhen.VPN -> R.string.glance_short_vpn
        GlanceWhen.AIRPLANE -> R.string.glance_short_airplane
        GlanceWhen.DND -> R.string.glance_short_dnd
        GlanceWhen.UNPLUGGED -> R.string.glance_short_unplugged
        GlanceWhen.FULL -> R.string.glance_short_full
        GlanceWhen.WIRELESS -> R.string.glance_short_wireless_charging
        GlanceWhen.HALF_BATTERY -> R.string.glance_short_half_battery
        GlanceWhen.HOT -> R.string.glance_short_hot
        GlanceWhen.BLUETOOTH -> R.string.glance_short_bluetooth
        GlanceWhen.CALL -> R.string.glance_short_call
        GlanceWhen.SILENT -> R.string.glance_short_silent
        GlanceWhen.VIBRATE -> R.string.glance_short_vibrate
        GlanceWhen.TORCH -> R.string.glance_short_torch
        GlanceWhen.DARK -> R.string.glance_short_dark
        GlanceWhen.LOW_STORAGE -> R.string.glance_short_low_storage
        GlanceWhen.SIGN_IN -> R.string.glance_short_sign_in
        GlanceWhen.ROAMING -> R.string.glance_short_roaming
        GlanceWhen.ALARM -> R.string.glance_short_alarm
        GlanceWhen.EVENT -> R.string.glance_short_event
        GlanceWhen.NOTIFICATION -> R.string.glance_short_notification
        GlanceWhen.NAVIGATION -> R.string.glance_short_navigation
        GlanceWhen.TIMER -> R.string.glance_short_timer
        GlanceWhen.PROGRESS -> R.string.glance_short_progress
        GlanceWhen.WEEKDAYS -> R.string.glance_days_weekdays
        GlanceWhen.WEEKENDS -> R.string.glance_days_weekends
        GlanceWhen.MORNING -> R.string.glance_short_morning
        GlanceWhen.AFTERNOON -> R.string.glance_short_afternoon
        GlanceWhen.EVENING -> R.string.glance_short_evening
        GlanceWhen.NIGHT -> R.string.glance_short_night
        else -> R.string.glance_short_always
    }

    /** The calendars chosen, in words. */
    fun calendarsText(ui: GlanceUi, option: GlanceOption, value: String?, calendars: CalendarList?): CharSequence {
        val ids = NotificationPick.apps(value)
        return when (ids.size) {
            0 -> ui.string(option.defaultRes)
            1 -> calendarChoices(ui, calendars).firstOrNull { it.first == ids.first() }?.second ?: ui.string(R.string.glance_option_calendars_one)
            else -> ui.string(R.string.glance_option_calendars_many, ids.size)
        }
    }

    /** Several calendars at once; none ticked reads every calendar. */
    fun pickCalendars(ui: GlanceUi, option: GlanceOption, calendars: CalendarList?, value: String?, onDone: (String?) -> Unit) =
        pickMany(ui, option, calendarChoices(ui, calendars), NotificationPick.apps(value), icons = false, onDone)

    /** A date or time pattern of the person's own, read as it would be now while they type; one that says nothing is not kept. */
    fun editPattern(ui: GlanceUi, option: GlanceOption, current: String?, onDone: (String) -> Unit, onClosed: () -> Unit) {
        val context = ui.context
        val preview = TextView(context)
        fun read(text: String?) {
            preview.text = GlanceFormats.write(text, System.currentTimeMillis()) ?: ui.string(R.string.glance_option_format_wrong)
        }
        val input = EditText(context).apply {
            setText(current.orEmpty())
            setSelection(text.length)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setSingleLine()
            ExpressiveType.BODY_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: android.text.Editable?) = read(s?.toString())
            })
        }
        read(current)
        val side = context.dpOf(24f)
        ExpressiveDialog(context)
            .title(ui.string(option.titleRes))
            .message(ui.string(R.string.glance_option_format_help))
            .content(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(side, 0, side, 0)
                addView(preview.apply { ExpressiveType.HEADLINE_SMALL.applyTo(this, ExpressiveRole.PRIMARY) })
                addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            })
            .confirm(ui.string(R.string.glance_order_done)) { input.text.toString().trim().takeIf { GlanceFormats.write(it, System.currentTimeMillis()) != null }?.let(onDone) }
            .dismiss(context.getString(android.R.string.cancel))
            .show()
            .setOnDismissListener { onClosed() }
        input.requestFocus()
    }

    /** A large pill with a switch, as Settings puts at the top of a page: primary container when on. */
    fun mainSwitch(ui: GlanceUi, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val context = ui.context
        val surface = Surface(context, 0, context.dpOf(28f).toFloat())
        val label = TextView(context)
        val toggle = Switch(context)
        fun paint(on: Boolean, animate: Boolean) {
            val fill = if (on) ExpressiveRole.PRIMARY_CONTAINER.of(context) else ExpressiveRole.SURFACE_CONTAINER_HIGHEST.of(context)
            if (animate) GlanceMotion.color(surface.color, fill) { surface.color = it } else surface.color = fill
            label.text = ui.string(if (on) R.string.glance_sheet_on else R.string.glance_sheet_off)
            label.setTextColor(if (on) ExpressiveRole.ON_PRIMARY_CONTAINER.of(context) else ExpressiveRole.ON_SURFACE.of(context))
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = surface.drawable
            minimumHeight = context.dpOf(72f)
            setPadding(context.dpOf(24f), 0, context.dpOf(20f), 0)
            isClickable = true
            addView(label.apply { ExpressiveType.TITLE_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(toggle.apply {
                isChecked = checked
                setOnCheckedChangeListener { _, on -> paint(on, animate = true); onChange(on) }
            })
            setOnClickListener { toggle.toggle() }
            GlanceMotion.pressable(this, 0.97f)
            paint(checked, animate = false)
        }
    }

    /** Each visible calendar by name and account; none when they could not be read. */
    private fun calendarChoices(ui: GlanceUi, calendars: CalendarList?): List<Pair<String, CharSequence>> =
        calendars?.ids?.indices?.map { i -> calendars.ids[i].toString() to ui.string(R.string.glance_option_calendars_choice, calendars.names[i], calendars.accounts[i]) }.orEmpty()

    /** Every app with a launcher icon, by name; read off the main thread. */
    fun launchableApps(context: Context): List<Pair<String, CharSequence>> {
        val manager = context.packageManager
        val probe = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return runCatching { manager.queryIntentActivities(probe, PackageManager.MATCH_ALL) }.getOrDefault(emptyList())
            .map { it.activityInfo.packageName to it.activityInfo.applicationInfo.loadLabel(manager) }
            .distinctBy { it.first }
            .sortedBy { it.second.toString().lowercase() }
    }

    /**
     * A row per item (apps with their [icons], calendars), the ticked ones first; Done stores the ticked
     * ones, none ticked meaning what the option says it does.
     */
    fun pickMany(ui: GlanceUi, option: GlanceOption, items: List<Pair<String, CharSequence>>, chosen: Set<String>, icons: Boolean, onDone: (String?) -> Unit) {
        val context = ui.context
        val listed = items.sortedBy { it.first !in chosen }
        val ticked = HashSet(chosen)
        val boxes = listed.map { (name, _) -> CheckBox(context).apply { isChecked = name in ticked; isClickable = false; isFocusable = false } }
        val pictures = listed.map { ImageView(context) }
        val rows = listed.mapIndexed { index, (_, label) ->
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(context.dpOf(16f), context.dpOf(8f), context.dpOf(20f), context.dpOf(8f))
                if (icons) addView(pictures[index], LinearLayout.LayoutParams(context.dpOf(36f), context.dpOf(36f)).apply { marginEnd = context.dpOf(16f) })
                addView(TextView(context).apply {
                    text = label
                    ExpressiveType.TITLE_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(boxes[index])
            }
        }
        val list = ExpressiveCardList.build(context, rows) { index ->
            val name = listed[index].first
            if (!ticked.remove(name)) ticked.add(name)
            boxes[index].isChecked = name in ticked
        }
        val dialog = ExpressiveDialog(context)
            .title(ui.string(option.titleRes))
            .content(ScrollView(context).apply { addView(list) })
            .confirm(ui.string(R.string.glance_order_done)) { onDone(NotificationPick.encode(ticked).ifEmpty { null }) }
            .dismiss(context.getString(android.R.string.cancel))
            .show()
        // Icons are read one by one off the main thread and appear as they come, while the list is open.
        if (icons) Thread({
            for ((index, item) in listed.withIndex()) {
                if (!dialog.isShowing) return@Thread
                val icon = runCatching { context.packageManager.getApplicationIcon(item.first) }.getOrNull() ?: continue
                pictures[index].post { pictures[index].setImageDrawable(icon) }
            }
        }, "ple-glance-icons").start()
    }

    /**
     * A custom time: two big time buttons (each opens the clock picker) and the days of the week as
     * round toggles, with Weekdays, Weekends and Every day as shortcuts. Done hands back the value.
     */
    fun editCustomTime(ui: GlanceUi, current: String?, onDone: (String) -> Unit) {
        val context = ui.context
        val packed = GlanceWhen.parseCustom(current)
        var start = if (packed >= 0) GlanceWhen.customStart(packed) else DEFAULT_START
        var end = if (packed >= 0) GlanceWhen.customEnd(packed) % (24 * 60) else DEFAULT_END
        var days = if (packed >= 0) GlanceWhen.customDays(packed) else GlanceWhen.EVERY_DAY
        val dp = { v: Float -> context.dpOf(v) }

        fun timeButton(label: Int, minute: () -> Int, onPick: (Int) -> Unit): LinearLayout {
            val surface = Surface(context, ExpressiveRole.PRIMARY_CONTAINER.of(context), dp(24f).toFloat())
            val value = TextView(context)
            return LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = surface.drawable
                setPadding(dp(12f), dp(16f), dp(12f), dp(16f))
                isClickable = true
                addView(TextView(context).apply {
                    text = ui.string(label)
                    ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
                    setTextColor(ExpressiveRole.ON_PRIMARY_CONTAINER.of(context))
                })
                addView(value.apply {
                    text = clock(context, minute())
                    ExpressiveType.HEADLINE_SMALL.applyTo(this, ExpressiveRole.ON_SURFACE)
                    setTextColor(ExpressiveRole.ON_PRIMARY_CONTAINER.of(context))
                })
                setOnClickListener {
                    android.app.TimePickerDialog(context, { _, hour, min ->
                        onPick(hour * 60 + min)
                        value.text = clock(context, minute())
                        value.scaleX = 0.8f; value.scaleY = 0.8f
                        value.animate().scaleX(1f).scaleY(1f).setDuration(GlanceMotion.MEDIUM).setInterpolator(GlanceMotion.SPRING).start()
                    }, minute() / 60, minute() % 60, android.text.format.DateFormat.is24HourFormat(context)).show()
                }
                GlanceMotion.pressable(this, 0.95f)
            }
        }

        val times = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(16f), 0, dp(16f), 0)
            addView(timeButton(R.string.glance_custom_from, { start }) { start = it }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(timeButton(R.string.glance_custom_to, { end }) { end = it }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(8f) })
        }

        // One round toggle per day, in the locale's first-day order.
        val first = java.util.Calendar.getInstance().firstDayOfWeek - java.util.Calendar.SUNDAY
        val dayViews = HashMap<Int, TextView>()
        fun paintDays() {
            for ((day, view) in dayViews) {
                val on = days and (1 shl day) != 0
                (view.background as? android.graphics.drawable.GradientDrawable)?.setColor(
                    if (on) ExpressiveRole.PRIMARY.of(context) else ExpressiveRole.SURFACE_CONTAINER_HIGHEST.of(context),
                )
                view.setTextColor(if (on) ExpressiveRole.ON_PRIMARY.of(context) else ExpressiveRole.ON_SURFACE.of(context))
            }
        }
        val week = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(12f), dp(16f), dp(12f), 0)
            for (i in 0 until 7) {
                val day = (first + i) % 7
                val view = TextView(context).apply {
                    text = dayName(day, short = true).take(1)
                    contentDescription = dayName(day, short = false)
                    gravity = Gravity.CENTER
                    ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
                    background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL }
                    isClickable = true
                    setOnClickListener {
                        val next = days xor (1 shl day)
                        if (next != 0) days = next
                        paintDays()
                        animate().scaleX(1.15f).scaleY(1.15f).setDuration(GlanceMotion.SHORT).withEndAction {
                            animate().scaleX(1f).scaleY(1f).setDuration(GlanceMotion.MEDIUM).setInterpolator(GlanceMotion.SPRING).start()
                        }.start()
                    }
                }
                dayViews[day] = view
                addView(view, LinearLayout.LayoutParams(dp(40f), dp(40f)).apply { marginStart = dp(3f); marginEnd = dp(3f) })
            }
        }
        val shortcuts = ChipFlow(context, dp(8f)).apply {
            setPadding(dp(24f), dp(16f), dp(24f), 0)
            for ((label, mask) in listOf(R.string.glance_days_every to GlanceWhen.EVERY_DAY, R.string.glance_days_weekdays to WEEKDAYS, R.string.glance_days_weekends to WEEKENDS)) {
                addView(GlanceChip(context, ui.string(label)).apply {
                    setOnClickListener {
                        days = mask
                        paintDays()
                    }
                })
            }
        }
        paintDays()

        ExpressiveDialog(context)
            .title(ui.string(R.string.glance_when_custom_title))
            .content(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(times)
                addView(week)
                addView(shortcuts)
            })
            .confirm(ui.string(R.string.glance_order_done)) { onDone(GlanceWhen.custom(start, if (end == 0) 24 * 60 else end, days)) }
            .dismiss(context.getString(android.R.string.cancel))
            .show()
    }

    /** A whole number for an option, read through its plural as it is typed. */
    fun editNumber(ui: GlanceUi, option: GlanceOption, current: Int?, onDone: (Int) -> Unit) {
        val context = ui.context
        val preview = TextView(context)
        val input = EditText(context).apply {
            setText(current?.toString().orEmpty())
            setSelection(text.length)
            hint = ui.string(R.string.glance_option_custom_hint)
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine()
            ExpressiveType.HEADLINE_SMALL.applyTo(this, ExpressiveRole.ON_SURFACE)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: android.text.Editable?) {
                    val number = s?.toString()?.toIntOrNull()?.takeIf { it in 1..DialSteps.MOST }
                    preview.text = if (number == null) "" else ui.resources.getQuantityString(option.customRes, number, number)
                }
            })
        }
        val holder = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val side = context.dpOf(24f)
            setPadding(side, 0, side, 0)
            addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(preview.apply { ExpressiveType.BODY_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE_VARIANT) })
        }
        ExpressiveDialog(context)
            .title(ui.string(option.titleRes))
            .content(holder as View)
            .confirm(ui.string(R.string.glance_order_done)) { input.text.toString().toIntOrNull()?.takeIf { it in 1..DialSteps.MOST }?.let(onDone) }
            .dismiss(context.getString(android.R.string.cancel))
            .show()
        input.requestFocus()
    }

    private const val DEFAULT_START = 9 * 60
    private const val DEFAULT_END = 17 * 60
    private const val WEEKDAYS = 0b0111110
    private const val WEEKENDS = 0b1000001
}
