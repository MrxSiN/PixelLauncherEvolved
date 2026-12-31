package my.github.MrxSiN.pixellauncherevolved.feature.stacks

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

import java.util.Calendar

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.catalog.Settings
import my.github.MrxSiN.pixellauncherevolved.core.Logger
import my.github.MrxSiN.pixellauncherevolved.feature.focus.FocusPagesDialog
import my.github.MrxSiN.pixellauncherevolved.feature.focus.WidgetPreviewRenderer
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceConditions
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceMoment
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceWhen
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.GlanceWorker
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ChipFlow
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveDialog
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressivePage
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveRole
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveShapes
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveType
import my.github.MrxSiN.pixellauncherevolved.feature.settings.GlanceChip
import my.github.MrxSiN.pixellauncherevolved.feature.settings.GlanceMotion
import my.github.MrxSiN.pixellauncherevolved.feature.settings.GlanceSourceDialog
import my.github.MrxSiN.pixellauncherevolved.feature.settings.GlanceUi
import my.github.MrxSiN.pixellauncherevolved.feature.settings.PageHost
import my.github.MrxSiN.pixellauncherevolved.feature.settings.Surface
import my.github.MrxSiN.pixellauncherevolved.feature.settings.dpOf
import my.github.MrxSiN.pixellauncherevolved.focus.FocusMode
import my.github.MrxSiN.pixellauncherevolved.focus.ModeOverrides
import my.github.MrxSiN.pixellauncherevolved.focus.ProviderFocusSource
import my.github.MrxSiN.pixellauncherevolved.focus.SharedPreferencesFocusStore
import my.github.MrxSiN.pixellauncherevolved.glance.CalendarAccessActivity
import my.github.MrxSiN.pixellauncherevolved.glance.LifeWire
import my.github.MrxSiN.pixellauncherevolved.settings.LauncherSettings
import my.github.MrxSiN.pixellauncherevolved.settings.SettingsStore

/**
 * Smart rotate's page: for each stack, a fanned deck of its widgets, chips for what is happening
 * that move the deck as they are tapped, and a card per widget that says when it comes forward.
 * It opens on the phone's real state, and every change is stored at once.
 */
internal class SmartRotateScreen(private val ui: GlanceUi, private val settings: SettingsStore) {

    private val context = ui.context
    private val preferences = LauncherSettings.preferences(context)
    private val main = Handler(Looper.getMainLooper())
    private var worker: Handler? = null

    private lateinit var column: LinearLayout
    private lateinit var body: LinearLayout
    private lateinit var banner: View

    private var modes: List<FocusMode>? = null
    private var locationAllowed: Boolean? = null

    /** The member a place is being added for, while Location is being asked for; 0 none. */
    private var addingPlaceFor = 0

    /** A member of the stack on show, and the member whose card is open. */
    private var selected = 0
    private var expanded = 0

    /** What the chips say is happening: state values, `mode:` and `place:` values, and one part of the day. */
    private val happening = HashSet<String>()
    private var part = StackRules.PARTS[0]

    // The stack on show, as last built.
    private var members: List<WidgetStacks.Member> = emptyList()
    private var previews: Map<Int, Drawable?> = emptyMap()
    private var deck: SmartRotateDeck? = null
    private var caption: TextView? = null
    private var chips: ChipFlow? = null
    private val summaries = HashMap<Int, TextView>()

    fun show(focus: Int, onClose: () -> Unit) {
        selected = focus
        expanded = focus
        worker = GlanceWorker.acquire()
        rightNow()
        column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), 0, dp(16f), dp(16f))
        }
        banner = banner()
        body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
        }
        column.addView(masterSwitch())
        column.addView(banner, params(top = 12f))
        column.addView(body)
        build()

        ExpressivePage(context)
            .title(ui.string(R.string.widget_stacks_smart_page))
            .description(ui.string(R.string.widget_stacks_smart_description))
            .backLabel(ui.string(R.string.app_labels_back))
            .content(column)
            .onClose {
                GlanceWorker.release(this)
                worker = null
                onClose()
            }
            .show()
        enter()

        // Back from the permission dialog or Settings: look again.
        column.viewTreeObserver.addOnWindowFocusChangeListener(
            ViewTreeObserver.OnWindowFocusChangeListener { focused -> if (focused && locationAllowed == false) checkLocation() },
        )
        checkLocation()
        val source = ProviderFocusSource(context.contentResolver, ui.modulePackage, ui.logger)
        FocusPagesDialog.readThen(context, source::snapshot) { snapshot ->
            modes = snapshot.modes.filter { it.isEnabled }.takeIf { snapshot.isReadable }.orEmpty()
            build()
        }
    }

    /** The real state of the phone, the chips' starting point. */
    private fun rightNow() {
        val moment = GlanceConditions(context, main, ui.modulePackage, ui.logger) {}.moment()
        happening.clear()
        GlanceWhen.stateValues.filterTo(happening) { moment.has(it) }
        for (id in ModeOverrides.activeModes) happening += StackRules.MODE + id
        for (id in WidgetStacks.inside) happening += StackRules.PLACE + id
        part = partNow()
    }

    private fun partNow(): String = StackRules.PARTS[StackGraph.Slot.at(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) - 1]

    /** Whether [value] holds in the moment the chips describe; a custom time is read at a minute of the chosen part. */
    private fun holds(value: String): Boolean {
        val custom = GlanceWhen.parseCustom(value)
        if (custom < 0) return value == part || value in happening
        val now = Calendar.getInstance()
        val minute = if (part == partNow()) now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE) else GlanceMoment.minuteOf(part) ?: 0
        return GlanceWhen.holdsCustom(custom, minute, now.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY)
    }

    // ---- Page --------------------------------------------------------------------------------

    private fun masterSwitch(): View {
        val surface = Surface(context, ExpressiveRole.SURFACE_BRIGHT.of(context), dp(28f).toFloat())
        val toggle = Switch(context)
        val title = TextView(context).apply {
            text = ui.string(R.string.feature_widget_stacks_smart_rotate_title)
            ExpressiveType.TITLE_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
        }
        fun paint(on: Boolean, animate: Boolean) {
            val fill = if (on) ExpressiveRole.PRIMARY_CONTAINER.of(context) else ExpressiveRole.SURFACE_BRIGHT.of(context)
            val radius = dp(if (on) 40f else 28f).toFloat()
            title.setTextColor((if (on) ExpressiveRole.ON_PRIMARY_CONTAINER else ExpressiveRole.ON_SURFACE).of(context))
            if (animate) {
                GlanceMotion.color(surface.color, fill) { surface.color = it }
                android.animation.ValueAnimator.ofFloat(surface.fill.cornerRadius, radius).apply {
                    duration = GlanceMotion.LONG
                    interpolator = GlanceMotion.SPRING
                    addUpdateListener { surface.fill.cornerRadius = it.animatedValue as Float }
                    start()
                }
            } else {
                surface.color = fill
                surface.fill.cornerRadius = radius
            }
        }
        toggle.isChecked = settings[Settings.WIDGET_STACKS_SMART_ROTATE]
        paint(toggle.isChecked, animate = false)
        toggle.setOnCheckedChangeListener { view, on ->
            settings.put(Settings.WIDGET_STACKS_SMART_ROTATE, on)
            view.performHapticFeedback(if (on) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF)
            paint(on, animate = true)
            dim(animate = true)
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = surface.drawable
            minimumHeight = dp(80f)
            setPadding(dp(24f), dp(16f), dp(20f), dp(16f))
            addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(toggle.apply { contentDescription = title.text }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(12f) })
            setOnClickListener { toggle.toggle() }
            GlanceMotion.pressable(this, 0.98f)
        }
    }

    /** Shown while a rule names a place and Location is not allowed. */
    private fun banner(): View {
        val ink = ExpressiveRole.ON_TERTIARY_CONTAINER.of(context)
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = ExpressiveShapes.rounded(ExpressiveRole.TERTIARY_CONTAINER.of(context), dp(28f).toFloat())
            setPadding(dp(20f), dp(16f), dp(20f), dp(8f))
            visibility = View.GONE
            addView(TextView(context).apply {
                text = ui.string(R.string.widget_stacks_location_missing)
                ExpressiveType.BODY_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
                setTextColor(ink)
            })
            addView(TextView(context).apply {
                text = ui.string(R.string.widget_stacks_location_allow)
                ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.PRIMARY)
                setTextColor(ink)
                gravity = Gravity.CENTER_VERTICAL or Gravity.END
                minHeight = dp(48f)
                isClickable = true
                isFocusable = true
                setOnClickListener { askForLocation() }
                GlanceMotion.pressable(this)
            })
        }
    }

    private fun updateBanner() {
        val used = WidgetStacks.graph.stacks.any { stack -> stack.rules.any { rule -> rule.any { it.startsWith(StackRules.PLACE) } } }
        banner.visibility = if (used && locationAllowed == false) View.VISIBLE else View.GONE
    }

    /** Everything under the switch, built again. */
    private fun build() {
        body.removeAllViews()
        summaries.clear()
        deck = null
        updateBanner()
        val stacks = WidgetStacks.graph.stacks
        if (stacks.isEmpty()) {
            body.addView(empty(R.string.widget_stacks_smart_empty_title, R.string.widget_stacks_smart_empty))
            return
        }
        val stack = WidgetStacks.graph.stackOf(selected) ?: stacks[0]
        selected = stack.members[0]
        val read = WidgetStacks.member
        members = stack.members.toList().mapNotNull { read?.invoke(it) }
        if (members.size != stack.members.size) {
            body.addView(empty(R.string.widget_stacks_smart_unavailable_title, R.string.widget_stacks_restore_unavailable))
            return
        }
        if (stacks.size > 1) body.addView(stackChooser(stacks, stack), params(top = 16f))
        previews = members.associate { it.id to preview(it) }

        val (width, height) = cardSize(members[stack.shown])
        val deck = SmartRotateDeck(context, members.map { previews[it.id] }, members.map(::name), width, height)
        this.deck = deck
        body.addView(deck, params(top = 16f))
        val caption = TextView(context).apply {
            ExpressiveType.TITLE_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
            gravity = Gravity.CENTER
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        this.caption = caption
        body.addView(caption, params(top = 4f))

        body.addView(heading(R.string.widget_stacks_happening))
        val chips = ChipFlow(context, dp(8f))
        this.chips = chips
        body.addView(chips)
        happeningChips()

        body.addView(heading(R.string.widget_stacks_widgets))
        for (member in members) body.addView(card(member), params(top = if (member === members[0]) 0f else 8f))
        dim(animate = false)
        update(animate = false)
    }

    private fun empty(title: Int, message: Int): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(24f), dp(48f), dp(24f), dp(48f))
        addView(TextView(context).apply {
            text = ui.string(title)
            ExpressiveType.HEADLINE_SMALL.applyTo(this, ExpressiveRole.ON_SURFACE)
            gravity = Gravity.CENTER
            isAccessibilityHeading = true
        })
        addView(TextView(context).apply {
            text = ui.string(message)
            ExpressiveType.BODY_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE_VARIANT)
            gravity = Gravity.CENTER
        }, params(top = 12f))
    }

    private fun stackChooser(stacks: List<StackGraph.Stack>, current: StackGraph.Stack): View = ChipFlow(context, dp(8f)).apply {
        keepForNewContent(this)
        stacks.forEachIndexed { index, stack ->
            val first = WidgetStacks.member?.invoke(stack.members[0])
            addChip(ui.string(R.string.widget_stacks_stack_name, index + 1, first?.let(::name).orEmpty()), stack === current) {
                if (stack === current) return@addChip false
                selected = stack.members[0]
                expanded = 0
                main.post {
                    build()
                    enter()
                }
                true
            }
        }
    }

    private fun heading(title: Int) = TextView(context).apply {
        text = ui.string(title)
        ExpressiveType.TITLE_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
        isAccessibilityHeading = true
        setPadding(dp(8f), dp(28f), dp(8f), dp(12f))
    }

    // ---- What is happening -------------------------------------------------------------------

    private fun stack(): StackGraph.Stack? = WidgetStacks.graph.stackOf(selected)

    private fun happeningChips() {
        val flow = chips ?: return
        flow.removeAllViews()
        val named = stack()?.rules?.flatten()?.toSet().orEmpty()
        fun toggle(value: String, label: CharSequence) = flow.addChip(label, value in happening) {
            if (!happening.remove(value)) happening += value
            update(animate = true)
            true
        }
        val always = listOf(GlanceWhen.MUSIC, GlanceWhen.HEADPHONES, GlanceWhen.CHARGING, GlanceWhen.LOW_BATTERY)
        for (value in always + GlanceWhen.stateValues.filter { it !in always && it in named }) {
            toggle(value, ui.string(GlanceSourceDialog.shortLabel(value)))
        }
        val times = StackRules.PARTS.map { value ->
            value to flow.addChip(ui.string(GlanceSourceDialog.shortLabel(value)), value == part) { false }
        }
        for ((value, chip) in times) {
            chip.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
                part = value
                for ((other, view) in times) view.select(other == value)
                update(animate = true)
            }
        }
        for (value in named) {
            if (value.startsWith(StackRules.MODE)) toggle(value, modeName(value.removePrefix(StackRules.MODE)) ?: ui.string(R.string.widget_stacks_a_mode))
            if (value.startsWith(StackRules.PLACE)) placeName(value.removePrefix(StackRules.PLACE))?.let { toggle(value, it) }
        }
        flow.addChip(ui.string(R.string.widget_stacks_right_now), false) {
            rightNow()
            main.post {
                happeningChips()
                update(animate = true)
            }
            false
        }
    }

    /** The deck, its caption and each card's summary, as the rules and the chips now say. */
    private fun update(animate: Boolean) {
        val stack = stack() ?: return
        val pick = StackRotation.pick(stack, smart = true, promoted = 0, holds = ::holds)
        val words = words()
        val shared = if (pick == null && stack.isUnconditioned) stack.shareOfDay(StackRules.PARTS.indexOf(part) + 1) else -1
        val front = pick?.index ?: shared.takeIf { it >= 0 } ?: stack.shown
        val label = members.getOrNull(front)?.let(::name).orEmpty()
        val text = when {
            pick != null -> ui.string(R.string.widget_stacks_why, label, words.phrase(pick.value).orEmpty())
            shared >= 0 -> ui.string(R.string.widget_stacks_why_turn, label, words.phrase(part).orEmpty())
            else -> ui.string(R.string.widget_stacks_why_nothing, label)
        }
        deck?.show(front, animate)
        caption?.let { view ->
            if (view.text.toString() == text) return@let
            view.text = text
            if (animate) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                view.alpha = 0f
                view.translationY = dp(8f).toFloat()
                view.animate().alpha(1f).translationY(0f).setDuration(GlanceMotion.MEDIUM).setInterpolator(GlanceMotion.ENTER).start()
            }
        }
        for ((id, view) in summaries) {
            val index = stack.indexOf(id)
            if (index < 0) continue
            view.text = words.summary(stack.rules[index]) ?: ui.string(
                if (stack.isUnconditioned) R.string.widget_stacks_summary_turns else R.string.widget_stacks_summary_swipe,
            )
        }
    }

    // ---- Widget cards ------------------------------------------------------------------------

    private fun card(member: WidgetStacks.Member): View {
        val surface = Surface(context, ExpressiveRole.SURFACE_BRIGHT.of(context), dp(28f).toFloat())
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = ExpressiveShapes.rounded(ExpressiveRole.SURFACE_BRIGHT.of(context), dp(28f).toFloat())
        }
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), 0, dp(16f), dp(16f))
            visibility = if (member.id == expanded) View.VISIBLE else View.GONE
        }
        val chevron = TextView(context).apply {
            text = "⌄"
            ExpressiveType.HEADLINE_SMALL.applyTo(this, ExpressiveRole.ON_SURFACE_VARIANT)
            gravity = Gravity.CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            rotation = if (member.id == expanded) 180f else 0f
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = surface.drawable
            minimumHeight = dp(80f)
            setPadding(dp(16f), dp(12f), dp(12f), dp(12f))
            isClickable = true
            isFocusable = true
            addView(ImageView(context).apply {
                previews[member.id]?.let { setImageDrawable(it.constantState?.newDrawable() ?: it) }
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(56f), dp(56f)).apply { marginEnd = dp(16f) })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply {
                    text = name(member)
                    ExpressiveType.TITLE_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
                })
                addView(TextView(context).apply {
                    ExpressiveType.BODY_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE_VARIANT)
                    summaries[member.id] = this
                })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(chevron, LinearLayout.LayoutParams(dp(40f), dp(48f)))
        }
        keepForNewContent(header)
        fun state(open: Boolean) {
            header.stateDescription = ui.string(if (open) R.string.widget_stacks_expanded else R.string.widget_stacks_collapsed)
        }
        state(member.id == expanded)
        header.setOnClickListener {
            val open = content.visibility != View.VISIBLE
            TransitionManager.beginDelayedTransition(column, AutoTransition().setDuration(GlanceMotion.MEDIUM).setInterpolator(GlanceMotion.MOVE))
            if (open && content.childCount == 0) conditions(content, member.id)
            content.visibility = if (open) View.VISIBLE else View.GONE
            expanded = if (open) member.id else 0
            chevron.animate().rotation(if (open) 180f else 0f).setDuration(GlanceMotion.MEDIUM).setInterpolator(GlanceMotion.SPRING).start()
            it.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            state(open)
            dim(animate = false)
        }
        card.addView(header)
        card.addView(content)
        if (member.id == expanded) {
            conditions(content, member.id)
            // Opened on this widget from Edit stack: bring it into view.
            card.post { card.requestRectangleOnScreen(Rect(0, 0, card.width, card.height), false) }
        }
        return card
    }

    /** Member [id]'s condition chips, grouped, and its new content switch. */
    private fun conditions(into: LinearLayout, id: Int) {
        into.removeAllViews()
        val stack = stack() ?: return
        val rule = stack.rules.getOrNull(stack.indexOf(id)) ?: return
        fun group(title: Int): ChipFlow {
            into.addView(TextView(context).apply {
                text = ui.string(title)
                ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.PRIMARY)
                isAccessibilityHeading = true
                setPadding(dp(4f), dp(12f), 0, dp(8f))
            })
            return ChipFlow(context, dp(8f)).also { into.addView(it) }
        }
        fun ChipFlow.value(value: String, label: CharSequence) = addChip(label, value in rule) {
            change(id) { if (value in it) it - value else it + value }
            true
        }

        val time = group(R.string.widget_stacks_group_time)
        for (value in StackRules.PARTS) time.value(value, ui.string(GlanceSourceDialog.shortLabel(value)))
        for (value in rule) if (GlanceWhen.parseCustom(value) >= 0) time.value(value, GlanceSourceDialog.whenText(ui, value))
        time.addChip(ui.string(R.string.widget_stacks_custom_time), false) {
            GlanceSourceDialog.editCustomTime(ui, null) { value ->
                change(id) { it + value }
                conditions(into, id)
            }
            false
        }

        val phone = group(R.string.widget_stacks_group_phone)
        for (value in GlanceWhen.stateValues) phone.value(value, ui.string(GlanceSourceDialog.shortLabel(value)))

        val modeChips = group(R.string.widget_stacks_group_modes)
        val known = modes.orEmpty()
        for (mode in known) modeChips.value(StackRules.MODE + mode.id, mode.name)
        // A Mode named in the rule that cannot be listed can still be taken out.
        for (value in rule) {
            if (value.startsWith(StackRules.MODE) && known.none { StackRules.MODE + it.id == value }) {
                modeChips.value(value, modeName(value.removePrefix(StackRules.MODE)) ?: ui.string(R.string.widget_stacks_a_mode))
            }
        }
        if (modeChips.childCount == 0) {
            into.addView(note(if (modes == null) R.string.widget_stacks_modes_reading else R.string.widget_stacks_modes_none))
        }

        val places = group(R.string.widget_stacks_group_places)
        val saved = places()
        for (place in saved) places.value(StackRules.PLACE + place.id, place.name)
        places.addChip(ui.string(R.string.widget_stacks_add_place), false) {
            addPlace(id)
            false
        }
        if (saved.isNotEmpty()) {
            places.addChip(ui.string(R.string.widget_stacks_remove_places), false) {
                removePlaces()
                false
            }
        }

        if (settings[Settings.WIDGET_STACKS_PROMOTE]) into.addView(quietSwitch(id, StackRules.QUIET in rule), params(top = 12f))
    }

    private fun quietSwitch(id: Int, on: Boolean): View = Switch(context).apply {
        text = ui.string(R.string.widget_stacks_never_new)
        ExpressiveType.BODY_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
        minHeight = dp(48f)
        isChecked = on
        // Works while Smart rotate is off, as new content does.
        tag = KEEP_ENABLED
        setOnCheckedChangeListener { view, checked ->
            view.performHapticFeedback(if (checked) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF)
            change(id) { if (checked) it + StackRules.QUIET else it - StackRules.QUIET }
        }
    }

    private fun note(message: Int) = TextView(context).apply {
        text = ui.string(message)
        ExpressiveType.BODY_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE_VARIANT)
        setPadding(dp(4f), 0, dp(4f), 0)
    }

    /** Stores member [id]'s rule as [edit] makes it, and moves the deck. */
    private fun change(id: Int, edit: (List<String>) -> List<String>) {
        val stack = WidgetStacks.graph.stackOf(id) ?: return
        val index = stack.indexOf(id)
        store(stack, stack.withRule(index, edit(stack.rules[index])))
        updateBanner()
        happeningChips()
        dim(animate = false)
        update(animate = true)
    }

    /** With new content brought forward, a widget's card can be opened while Smart rotate is off. */
    private fun keepForNewContent(view: View) {
        if (settings[Settings.WIDGET_STACKS_PROMOTE]) view.tag = KEEP_ENABLED
    }

    private fun store(old: StackGraph.Stack, new: StackGraph.Stack) =
        WidgetStacks.store(WidgetStacks.graph.replace(old, new), WidgetStacks.hiddenScreens, WidgetStacks.anchors)

    // ---- Places ------------------------------------------------------------------------------

    private fun places(): List<StackPlace> = StackPlaces.parse(preferences.getString(StackPlaces.KEY, null))

    /** Asks the module's app, on the worker, whether it may read the location. */
    private fun checkLocation() {
        worker?.post {
            val answer = runCatching {
                context.contentResolver.call(LifeWire.authority(ui.modulePackage), LifeWire.METHOD_INSIDE, null, null)
            }.getOrNull()
            val allowed = answer?.getBoolean(LifeWire.GRANTED) == true
            main.post {
                // The page was left meanwhile: no dialog can open on it.
                if (worker == null) return@post
                locationAllowed = allowed
                updateBanner()
                val id = addingPlaceFor
                if (allowed && id != 0) {
                    addingPlaceFor = 0
                    placeDialog(id)
                }
            }
        }
    }

    private fun addPlace(id: Int) {
        if (locationAllowed == true) {
            placeDialog(id)
            return
        }
        ExpressiveDialog(context)
            .title(ui.string(R.string.widget_stacks_location_title))
            .message(ui.string(R.string.widget_stacks_location_explain))
            .confirm(ui.string(R.string.widget_stacks_location_continue)) {
                addingPlaceFor = id
                askForLocation()
            }
            .dismiss(context.getString(android.R.string.cancel))
            .show()
    }

    private fun askForLocation() {
        locationAllowed = false
        runCatching {
            context.startActivity(
                Intent().setComponent(ComponentName(ui.modulePackage, CalendarAccessActivity::class.java.name))
                    .putExtra(CalendarAccessActivity.EXTRA_PERMISSIONS, CalendarAccessActivity.LOCATION.toTypedArray())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { ui.logger.warn("Widget stacks: Location could not be asked for", it) }
    }

    /** A new place's name and size, saved where the phone is now. */
    private fun placeDialog(member: Int) {
        val number = places().size + 1
        val input = EditText(context).apply {
            hint = ui.string(R.string.widget_stacks_place_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            setSingleLine()
            ExpressiveType.BODY_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
        }
        var radius = StackPlaces.RADII[1]
        val sizes = ChipFlow(context, dp(8f))
        val views = ArrayList<Pair<Int, GlanceChip>>()
        for (size in StackPlaces.RADII) {
            val label = if (size < 1000) ui.string(R.string.widget_stacks_radius_m, size) else ui.string(R.string.widget_stacks_radius_km, size / 1000)
            val chip = sizes.addChip(label, size == radius) { false }
            views += size to chip
            chip.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
                radius = size
                for ((other, view) in views) view.select(other == size)
            }
        }
        ExpressiveDialog(context)
            .title(ui.string(R.string.widget_stacks_add_place))
            .content(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(24f), 0, dp(24f), 0)
                addView(input)
                addView(sizes, params(top = 16f))
            })
            .confirm(ui.string(R.string.widget_stacks_use_here)) {
                val name = input.text.toString().trim().ifEmpty { ui.string(R.string.widget_stacks_place_default, number) }
                savePlace(member, name, radius)
            }
            .dismiss(context.getString(android.R.string.cancel))
            .show()
    }

    private fun savePlace(member: Int, name: String, radius: Int) {
        worker?.post {
            val answer = runCatching {
                context.contentResolver.call(LifeWire.authority(ui.modulePackage), LifeWire.METHOD_HERE, null, null)
            }.getOrNull()
            val here = LifeWire.ok(answer)
            main.post {
                if (here == null) {
                    if (worker == null) return@post
                    ExpressiveDialog(context)
                        .title(ui.string(R.string.widget_stacks_add_place))
                        .message(ui.string(R.string.widget_stacks_place_failed))
                        .dismiss(context.getString(android.R.string.ok))
                        .show()
                    return@post
                }
                val place = StackPlace(
                    System.currentTimeMillis().toString(36), name,
                    here.getDouble(LifeWire.LATITUDE), here.getDouble(LifeWire.LONGITUDE), radius,
                )
                preferences.edit().putString(StackPlaces.KEY, StackPlaces.format(places() + place)).apply()
                // Saved where the phone is, so it is in it now.
                WidgetStacks.inside = WidgetStacks.inside + place.id
                happening += StackRules.PLACE + place.id
                change(member) { it + (StackRules.PLACE + place.id) }
                column.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                build()
            }
        }
    }

    private fun removePlaces() {
        var dialog: android.app.Dialog? = null
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), 0, dp(16f), 0)
        }
        for (place in places()) {
            list.addView(TextView(context).apply {
                text = ui.string(R.string.widget_stacks_remove_place, place.name)
                ExpressiveType.BODY_LARGE.applyTo(this, ExpressiveRole.ERROR)
                gravity = Gravity.CENTER_VERTICAL
                minHeight = dp(56f)
                setPadding(dp(16f), dp(8f), dp(16f), dp(8f))
                background = Surface(context, 0, dp(16f).toFloat()).drawable
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    dialog?.dismiss()
                    removePlace(place)
                }
            })
        }
        dialog = ExpressiveDialog(context)
            .title(ui.string(R.string.widget_stacks_remove_places))
            .content(list)
            .dismiss(context.getString(android.R.string.cancel))
            .show()
    }

    private fun removePlace(place: StackPlace) {
        preferences.edit().putString(StackPlaces.KEY, StackPlaces.format(places().filter { it.id != place.id })).apply()
        val value = StackRules.PLACE + place.id
        for (stack in WidgetStacks.graph.stacks) {
            if (stack.rules.none { value in it }) continue
            var next: StackGraph.Stack = stack
            for (index in stack.members.indices) next = next.withRule(index, next.rules[index] - value)
            store(stack, next)
        }
        happening -= value
        build()
    }

    // ---- Words and pictures ------------------------------------------------------------------

    private fun words() = StackRuleText(context, ui.resources, ::modeName, ::placeName)

    private fun modeName(id: String): String? =
        modes?.firstOrNull { it.id == id }?.name ?: SharedPreferencesFocusStore(preferences).nameOf(id)

    private fun placeName(id: String): String? = places().firstOrNull { it.id == id }?.name

    private fun name(member: WidgetStacks.Member): String =
        member.info?.loadLabel(context.packageManager) ?: ui.string(R.string.widget_stacks_unnamed)

    /** The preview the launcher's picker would show, else the app's icon. */
    private fun preview(member: WidgetStacks.Member): Drawable? {
        val info = member.info ?: return null
        return WidgetPreviewRenderer(context).render(info, member.spanX * dp(CELL_WIDTH_DP), member.spanY * dp(CELL_HEIGHT_DP))
            ?: runCatching { info.loadIcon(context, context.resources.displayMetrics.densityDpi) }.getOrNull()
    }

    /** A deck card in the widget's shape, as large as the screen leaves room for. */
    private fun cardSize(member: WidgetStacks.Member): Pair<Int, Int> {
        val width = (member.spanX.coerceAtLeast(1) * dp(CELL_WIDTH_DP)).toFloat()
        val height = (member.spanY.coerceAtLeast(1) * dp(CELL_HEIGHT_DP)).toFloat()
        val scale = minOf(context.resources.displayMetrics.widthPixels * 0.6f / width, dp(200f) / height)
        return (width * scale).toInt() to (height * scale).toInt()
    }

    // ---- Motion and state --------------------------------------------------------------------

    /** With Smart rotate off, everything under its switch is dimmed and does nothing. */
    private fun dim(animate: Boolean) {
        val on = settings[Settings.WIDGET_STACKS_SMART_ROTATE]
        enable(body, on)
        // The empty states stay readable: there is nothing in them to switch off.
        val alpha = if (on || deck == null) 1f else DISABLED_ALPHA
        if (animate) body.animate().alpha(alpha).setDuration(GlanceMotion.MEDIUM).start() else body.alpha = alpha
    }

    private fun enable(view: View, on: Boolean) {
        if (view.tag === KEEP_ENABLED) return
        if (view !== body) view.isEnabled = on
        if (view is ViewGroup) for (i in 0 until view.childCount) enable(view.getChildAt(i), on)
    }

    /** Each block rises into place one after another. */
    private fun enter() {
        var order = 0
        for (parent in listOf(column, body)) {
            for (i in 0 until parent.childCount) {
                val child = parent.getChildAt(i)
                if (child === body || child.visibility != View.VISIBLE) continue
                child.alpha = 0f
                child.translationY = dp(28f).toFloat()
                child.animate().alpha(1f).translationY(0f).setStartDelay(80L + order++ * 45L)
                    .setDuration(GlanceMotion.LONG).setInterpolator(GlanceMotion.ENTER).start()
            }
        }
    }

    /** A chip that shows [on]; [tap] answers whether to flip it. */
    private fun ChipFlow.addChip(label: CharSequence, on: Boolean, tap: () -> Boolean): GlanceChip {
        val chip = GlanceChip(context, label)
        chip.minimumHeight = dp(48f)
        chip.select(on, animate = false)
        chip.setOnClickListener {
            if (!tap()) return@setOnClickListener
            it.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
            chip.select(!chip.selectedChip)
        }
        addView(chip)
        return chip
    }

    private fun params(top: Float) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }

    private fun dp(value: Float): Int = context.dpOf(value)

    companion object {
        /** Opens the page as a Settings screen, on member [focus]'s card when not 0. */
        fun open(from: Context, strings: Resources, modulePackage: String, logger: Logger, focus: Int = 0, onClose: () -> Unit = {}) {
            PageHost.open(from, strings.getString(R.string.widget_stacks_smart_page)) { screen ->
                SmartRotateScreen(GlanceUi(screen, strings, modulePackage, logger), LauncherSettings.store(screen)).show(focus, onClose)
            }
        }

        private val KEEP_ENABLED = Any()
        private const val CELL_WIDTH_DP = 88f
        private const val CELL_HEIGHT_DP = 100f
        private const val DISABLED_ALPHA = 0.38f
    }
}
