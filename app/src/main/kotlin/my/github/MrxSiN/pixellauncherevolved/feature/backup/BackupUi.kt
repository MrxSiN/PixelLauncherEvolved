package my.github.MrxSiN.pixellauncherevolved.feature.backup

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedDispatcher

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.core.SpringInterpolator
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveRole
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveShapes
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveType
import my.github.MrxSiN.pixellauncherevolved.feature.settings.GlanceMotion
import my.github.MrxSiN.pixellauncherevolved.feature.settings.GlanceUi
import my.github.MrxSiN.pixellauncherevolved.feature.settings.Surface
import my.github.MrxSiN.pixellauncherevolved.feature.settings.dpOf

/** The pieces the restore page and the presets page are both made of. */

internal fun Context.text(value: CharSequence, type: ExpressiveType, role: ExpressiveRole) = TextView(this).apply {
    text = value
    type.applyTo(this, role)
}

internal fun matchWrap(top: Int = 0, bottom: Int = 0) =
    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = top
        bottomMargin = bottom
    }

internal enum class ButtonStyle { FILLED, TONAL, PLAIN }

/** A pill button that squeezes while held. [large] is the page's one main action. */
internal fun pillButton(
    context: Context,
    label: CharSequence,
    style: ButtonStyle = ButtonStyle.TONAL,
    large: Boolean = false,
    onClick: (View) -> Unit,
) = TextView(context).apply {
    text = label
    ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.PRIMARY)
    if (large) textSize = 16f
    val (fill, ink) = when (style) {
        ButtonStyle.FILLED -> ExpressiveRole.PRIMARY.of(context) to ExpressiveRole.ON_PRIMARY.of(context)
        ButtonStyle.TONAL -> ExpressiveRole.SECONDARY_CONTAINER.of(context) to ExpressiveRole.ON_SECONDARY_CONTAINER.of(context)
        ButtonStyle.PLAIN -> 0 to ExpressiveRole.PRIMARY.of(context)
    }
    setTextColor(ink)
    gravity = Gravity.CENTER
    minHeight = context.dpOf(if (large) 56f else 48f)
    minWidth = context.dpOf(64f)
    val side = context.dpOf(if (large) 32f else 20f)
    setPadding(side, context.dpOf(8f), side, context.dpOf(8f))
    background = ExpressiveShapes.pill(context, fill)
    isClickable = true
    isFocusable = true
    GlanceMotion.pressable(this, 0.94f)
    setOnClickListener(onClick)
}

/** Enabled or not. Dimmed with the page's color rather than faded, so text it floats over does not show through. */
internal fun View.usable(value: Boolean) {
    isEnabled = value
    foreground = if (value) null else ExpressiveShapes.rounded(
        ExpressiveRole.SURFACE_CONTAINER.of(context) and 0xFFFFFF or DIMMED,
        context.dpOf(100f).toFloat(),
    )
}

/** 62% of the page's color, which leaves 38% of the button, as Material shows a disabled one. */
private const val DIMMED = 0x9E000000.toInt()

/** The text leaves upwards and the new one arrives from below, as a counter rolls. */
internal fun TextView.roll(value: CharSequence) {
    // A roll still on its way is dropped first, or it would bring back what it was rolling to.
    animate().cancel()
    if (text.toString() == value.toString() || !isLaidOut || !ValueAnimator.areAnimatorsEnabled()) {
        text = value
        translationY = 0f
        alpha = 1f
        return
    }
    val travel = height * 0.35f
    animate().translationY(-travel).alpha(0f).setDuration(90L).withEndAction {
        text = value
        translationY = travel
        animate().translationY(0f).alpha(1f).setDuration(GlanceMotion.MEDIUM).setInterpolator(GlanceMotion.SPRING).start()
    }.start()
}

/** Each child rises into place one after another. */
internal fun ViewGroup.enterStaggered(from: Int = 0) {
    for (i in from until childCount) {
        val child = getChildAt(i)
        child.alpha = 0f
        child.translationY = context.dpOf(32f).toFloat()
        child.animate().alpha(1f).translationY(0f).setStartDelay(60L + (i - from).coerceAtMost(12) * 45L)
            .setDuration(GlanceMotion.LONG).setInterpolator(GlanceMotion.ENTER).start()
    }
}

/**
 * A card a person picks: an icon whose badge morphs from a circle to a squircle, a title, the number
 * of changes and what they are, and a tick. Reads to a screen reader as a checkbox.
 */
internal class SectionCard(
    ui: GlanceUi,
    icon: Int,
    title: CharSequence,
    count: CharSequence,
    description: CharSequence,
    note: CharSequence?,
    checked: Boolean,
    private val onToggle: () -> Unit,
) : LinearLayout(ui.context) {

    private val surface = Surface(context, ExpressiveRole.SURFACE_BRIGHT.of(context), context.dpOf(20f).toFloat())
    private val badge = Surface(context, ExpressiveRole.SURFACE_CONTAINER_HIGHEST.of(context), context.dpOf(24f).toFloat())
    private val image = ImageView(context)
    private val tick = context.text("✓", ExpressiveType.TITLE_MEDIUM, ExpressiveRole.ON_PRIMARY)
    private val tickBox = Surface(context, 0, context.dpOf(14f).toFloat(), ExpressiveRole.OUTLINE_VARIANT.of(context))
    private val lines: List<TextView>

    var checked: Boolean = checked
        private set

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = surface.drawable
        setPadding(context.dpOf(16f), context.dpOf(16f), context.dpOf(16f), context.dpOf(16f))
        isClickable = true
        isFocusable = true
        image.setImageDrawable(ui.drawable(icon)?.mutate())
        image.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(FrameLayout(context).apply {
            background = badge.drawable
            addView(image, FrameLayout.LayoutParams(context.dpOf(24f), context.dpOf(24f), Gravity.CENTER))
        }, LayoutParams(context.dpOf(48f), context.dpOf(48f)).apply { marginEnd = context.dpOf(16f) })
        lines = listOfNotNull(
            context.text(title, ExpressiveType.TITLE_MEDIUM, ExpressiveRole.ON_SURFACE),
            context.text(count, ExpressiveType.LABEL_LARGE, ExpressiveRole.PRIMARY),
            context.text(description, ExpressiveType.BODY_MEDIUM, ExpressiveRole.ON_SURFACE_VARIANT),
            note?.let { context.text(it, ExpressiveType.BODY_MEDIUM, ExpressiveRole.ERROR) },
        )
        addView(LinearLayout(context).apply {
            orientation = VERTICAL
            lines.forEach { addView(it) }
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        tick.gravity = Gravity.CENTER
        tick.background = tickBox.drawable
        tick.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(tick, LayoutParams(context.dpOf(28f), context.dpOf(28f)).apply { marginStart = context.dpOf(12f) })
        GlanceMotion.pressable(this, 0.97f)
        setOnClickListener {
            set(!this.checked, animate = true)
            performHapticFeedback(if (this.checked) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF)
            onToggle()
        }
        set(checked, animate = false)
    }

    fun set(value: Boolean, animate: Boolean) {
        val changed = value != checked
        checked = value
        val fill = (if (value) ExpressiveRole.PRIMARY_CONTAINER else ExpressiveRole.SURFACE_BRIGHT).of(context)
        val circle = (if (value) ExpressiveRole.PRIMARY else ExpressiveRole.SURFACE_CONTAINER_HIGHEST).of(context)
        val ink = (if (value) ExpressiveRole.ON_PRIMARY_CONTAINER else ExpressiveRole.ON_SURFACE).of(context)
        val corner = context.dpOf(if (value) 32f else 20f).toFloat()
        val badgeCorner = context.dpOf(if (value) 14f else 24f).toFloat()
        image.imageTintList = ColorStateList.valueOf((if (value) ExpressiveRole.ON_PRIMARY else ExpressiveRole.ON_SURFACE_VARIANT).of(context))
        lines[0].setTextColor(ink)
        lines[2].setTextColor(if (value) ink else ExpressiveRole.ON_SURFACE_VARIANT.of(context))
        tickBox.color = if (value) ExpressiveRole.PRIMARY.of(context) else 0
        tickBox.fill.setStroke(context.dpOf(2f), (if (value) ExpressiveRole.PRIMARY else ExpressiveRole.OUTLINE_VARIANT).of(context))
        tick.setTextColor(if (value) ExpressiveRole.ON_PRIMARY.of(context) else 0)
        if (animate && changed) {
            GlanceMotion.color(surface.color, fill) { surface.color = it }
            GlanceMotion.color(badge.color, circle) { badge.color = it }
            morph(surface.fill, corner)
            morph(badge.fill, badgeCorner)
            tick.scaleX = 0.4f
            tick.scaleY = 0.4f
            tick.animate().scaleX(1f).scaleY(1f).setDuration(GlanceMotion.MEDIUM).setInterpolator(GlanceMotion.SPRING).start()
        } else {
            surface.color = fill
            badge.color = circle
            surface.fill.cornerRadius = corner
            badge.fill.cornerRadius = badgeCorner
        }
    }

    private fun morph(shape: GradientDrawable, to: Float) {
        ValueAnimator.ofFloat(shape.cornerRadius, to).apply {
            duration = GlanceMotion.MEDIUM
            interpolator = GlanceMotion.SPRING
            addUpdateListener { shape.cornerRadius = it.animatedValue as Float }
            start()
        }
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = CheckBox::class.java.name
        info.isCheckable = true
        @Suppress("DEPRECATION")
        info.isChecked = checked
    }
}

/**
 * One card for each section with changes, all chosen to start with, then the unchanged ones named
 * quietly. [notes] add a plain warning under a section, such as apps this phone does not have.
 */
internal class SectionPicker(
    private val ui: GlanceUi,
    changes: List<BackupSection.Changes>,
    notes: Map<BackupSection, CharSequence>,
    incoming: SettingsSnapshot,
    private val onSelection: (Int) -> Unit,
) : LinearLayout(ui.context) {

    private val cards = ArrayList<Pair<BackupSection, SectionCard>>()

    val selected: Set<BackupSection> get() = cards.filter { it.second.checked }.mapTo(LinkedHashSet()) { it.first }
    val size: Int get() = cards.size

    init {
        orientation = VERTICAL
        val resources = ui.resources
        for (change in changes.filter { it.count > 0 }) {
            val names = change.items.map { ui.string(it) }
            val description =
                if (change.section == BackupSection.HIDDEN_APPS) resources.getQuantityString(R.plurals.backup_hidden_count, incoming.hiddenApps.size, incoming.hiddenApps.size)
                else if (names.size <= SHOWN) names.joinToString(", ")
                else resources.getQuantityString(R.plurals.backup_and_more, names.size - SHOWN, names.take(SHOWN).joinToString(", "), names.size - SHOWN)
            val card = SectionCard(
                ui,
                iconOf(change.section),
                ui.string(change.section.titleRes),
                resources.getQuantityString(R.plurals.backup_changes, change.count, change.count),
                description,
                notes[change.section],
                checked = true,
            ) { onSelection(selected.size) }
            cards += change.section to card
            addView(card, matchWrap(bottom = context.dpOf(8f)))
        }
        val same = changes.filter { it.count == 0 }
        if (same.isNotEmpty()) {
            addView(context.text(ui.string(R.string.backup_same_as_now), ExpressiveType.LABEL_LARGE, ExpressiveRole.ON_SURFACE_VARIANT).apply {
                isAccessibilityHeading = true
                setPadding(context.dpOf(16f), context.dpOf(16f), context.dpOf(16f), context.dpOf(4f))
            })
            addView(context.text(same.joinToString(", ") { ui.string(it.section.titleRes) }, ExpressiveType.BODY_MEDIUM, ExpressiveRole.ON_SURFACE_VARIANT).apply {
                setPadding(context.dpOf(16f), 0, context.dpOf(16f), context.dpOf(8f))
            })
        }
    }

    fun selectAll(value: Boolean) {
        cards.forEach { it.second.set(value, animate = true) }
        onSelection(selected.size)
    }

    private companion object {
        const val SHOWN = 3

        fun iconOf(section: BackupSection): Int = when (section) {
            BackupSection.HOME_SCREEN -> R.drawable.ic_mode_home
            BackupSection.GRID -> R.drawable.ic_grid_icon_size
            BackupSection.WIDGET_STACKS -> R.drawable.ic_glance_widget
            BackupSection.GLANCE -> R.drawable.ic_glance_card_date
            BackupSection.ICONS_AND_LABELS -> R.drawable.ic_mode_icon_pack
            BackupSection.APP_DRAWER -> R.drawable.ic_drawer_menu_apps
            BackupSection.HIDDEN_APPS -> R.drawable.ic_mode_hidden_apps
            BackupSection.OVERVIEW -> R.drawable.ic_glance_card_clock
            BackupSection.LAYOUT -> R.drawable.ic_drawer_menu_move
            BackupSection.OTHER -> R.drawable.ic_glance_tune
        }
    }
}

/**
 * A layer over a page that is already shown: things pinned above the bottom of the screen, a
 * snackbar, and a panel that grows out of the card that was tapped (a container transform), which
 * the back swipe shrinks again.
 *
 * @param column the page's content, inside [ExpressivePage][my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressivePage]'s scroll view.
 */
internal class PageLayer(private val ui: GlanceUi, column: View) {

    private val context = ui.context
    private val scroll: ScrollView
    private val host = FrameLayout(context)
    private var panel: Panel? = null
    private var snack: View? = null

    /** How much of the bottom of [host] is off screen or behind the navigation bar or keyboard. */
    private var inset = 0

    init {
        var view: View = column
        while (view !is ScrollView) view = view.parent as View
        scroll = view
        // Put a frame around the page's scroll view, where the pinned things go.
        val parent = scroll.parent as ViewGroup
        val index = parent.indexOfChild(scroll)
        val params = scroll.layoutParams
        parent.removeViewAt(index)
        host.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        parent.addView(host, index, params)
        host.setOnApplyWindowInsetsListener { _, insets ->
            inset = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime()).bottom
            host.invalidate()
            insets
        }
        host.requestApplyInsets()
    }

    /**
     * Keeps [view] [margin] above the bottom of the screen. Part of a Settings page hangs below the
     * screen until its title bar collapses, so where the bottom is has to be watched. The answer is
     * the frame that is moved for that, leaving [view]'s own position free to animate.
     */
    fun pin(view: View, parent: FrameLayout = host, margin: Float = 16f, height: Float = BUTTON_Z): View {
        val frame = FrameLayout(context)
        frame.clipChildren = false
        frame.addView(view)
        parent.clipChildren = false
        parent.addView(frame, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
        ).apply { bottomMargin = context.dpOf(margin) })
        frame.elevation = context.dpOf(height).toFloat()
        view.elevation = context.dpOf(BUTTON_Z).toFloat()
        val at = IntArray(2)
        val watch = ViewTreeObserver.OnPreDrawListener {
            // Measured on the host, which fills the same space and is never mid-transform.
            host.getLocationInWindow(at)
            val hidden = (at[1] + host.height - (host.rootView.height - inset)).coerceAtLeast(0).toFloat()
            if (frame.translationY != -hidden) frame.translationY = -hidden
            true
        }
        frame.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = v.viewTreeObserver.addOnPreDrawListener(watch)
            override fun onViewDetachedFromWindow(v: View) = v.viewTreeObserver.removeOnPreDrawListener(watch)
        })
        if (frame.isAttachedToWindow) frame.viewTreeObserver.addOnPreDrawListener(watch)
        return frame
    }

    /** A short message at the bottom with one action, gone by itself after a while. */
    fun snackbar(message: CharSequence, action: CharSequence, onAction: () -> Unit) {
        snack?.let(host::removeView)
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ExpressiveShapes.rounded(ExpressiveRole.SURFACE_CONTAINER_HIGHEST.of(context), context.dpOf(28f).toFloat())
            setPadding(context.dpOf(20f), context.dpOf(4f), context.dpOf(4f), context.dpOf(4f))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            addView(context.text(message, ExpressiveType.BODY_MEDIUM, ExpressiveRole.ON_SURFACE).apply { maxWidth = context.dpOf(220f) })
        }
        // Above where a floating button sits, and above an open panel.
        val frame = pin(bar, margin = 88f, height = SNACK_Z)
        snack = frame
        bar.addView(pillButton(context, action, ButtonStyle.PLAIN) {
            host.removeView(frame)
            onAction()
        })
        bar.alpha = 0f
        bar.scaleX = 0.8f
        bar.animate().alpha(1f).scaleX(1f).setDuration(GlanceMotion.MEDIUM).setInterpolator(GlanceMotion.SPRING).start()
        val timeout = context.getSystemService(AccessibilityManager::class.java)
            ?.getRecommendedTimeoutMillis(SNACK_MS, AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS)
            ?: SNACK_MS
        bar.postDelayed({ host.removeView(frame) }, timeout.toLong())
    }

    /**
     * Opens [content] over the page, growing out of [from], with [floating] pinned at its bottom.
     * [title] names it to a screen reader. Replaces a panel already open.
     */
    fun open(from: View, title: CharSequence, content: View, floating: View?) {
        panel?.remove()
        panel = Panel(from, title, content, floating)
    }

    /** Shrinks the open panel back into its card; [then] runs once it is gone. */
    fun close(then: () -> Unit = {}) = panel?.close(then) ?: then()

    private inner class Panel(from: View, title: CharSequence, content: View, floating: View?) : OnBackAnimationCallback {

        private val view = FrameLayout(context)
        private val body = ScrollView(context)
        private val start = android.graphics.Rect()
        private var open = 0f
        private var back = 0f
        private var edge = 1f
        private var animator: ValueAnimator? = null
        private var closing = false
        private var dispatcher: OnBackInvokedDispatcher? = null

        /** What the panel covers: the page and its pinned button, hidden from a screen reader meanwhile. */
        private val under = (0 until host.childCount).map(host::getChildAt)

        init {
            val fromAt = IntArray(2)
            val hostAt = IntArray(2)
            from.getLocationInWindow(fromAt)
            host.getLocationInWindow(hostAt)
            start.set(fromAt[0] - hostAt[0], fromAt[1] - hostAt[1], fromAt[0] - hostAt[0] + from.width, fromAt[1] - hostAt[1] + from.height)

            view.background = android.graphics.drawable.ColorDrawable(ExpressiveRole.SURFACE_CONTAINER.of(context))
            view.isClickable = true
            // Over the page's own pinned button.
            view.elevation = context.dpOf(PANEL_Z).toFloat()
            view.accessibilityPaneTitle = title
            view.clipToOutline = true
            view.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(target: View, outline: Outline) =
                    outline.setRoundRect(0, 0, target.width, target.height, context.dpOf(32f) * maxOf(back, (1f - open).coerceAtLeast(0f)))
            }
            body.isVerticalScrollBarEnabled = false
            body.clipToPadding = false
            body.isNestedScrollingEnabled = true
            body.addView(content)
            view.addView(body, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            // Room below the last thing for the floating button and what hangs off screen.
            view.setOnApplyWindowInsetsListener { _, insets ->
                body.setPadding(0, 0, 0, insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime()).bottom + context.dpOf(120f))
                insets
            }
            body.setPadding(0, 0, 0, inset + context.dpOf(120f))
            host.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            floating?.let { pin(it, view) }
            under.forEach { it.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
            view.requestApplyInsets()
            view.alpha = 0f
            view.post {
                dispatcher = view.findOnBackInvokedDispatcher()
                dispatcher?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, this)
                run(open, 1f) { open = it }
            }
        }

        private fun run(from: Float, to: Float, then: () -> Unit = {}, update: (Float) -> Unit) {
            animator?.cancel()
            animator = ValueAnimator.ofFloat(from, to).apply {
                duration = TRANSFORM_MS
                interpolator = SpringInterpolator(0.8f, 380f, TRANSFORM_MS)
                addUpdateListener {
                    update(it.animatedValue as Float)
                    draw()
                }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    private var cancelled = false

                    override fun onAnimationCancel(animation: android.animation.Animator) {
                        cancelled = true
                    }

                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        if (!cancelled) then()
                    }
                })
                start()
            }
        }

        /** [open] 0 is the card, 1 the whole page; a back swipe shrinks it towards the edge swiped from. */
        private fun draw() {
            val width = view.width.coerceAtLeast(1).toFloat()
            val height = view.height.coerceAtLeast(1).toFloat()
            fun between(a: Float, b: Float) = a + (b - a) * open
            val shrink = 1f - 0.1f * back
            view.pivotX = 0f
            view.pivotY = 0f
            view.scaleX = between(start.width() / width, 1f) * shrink
            view.scaleY = between(start.height() / height, 1f) * shrink
            view.translationX = between(start.left.toFloat(), 0f) + width * (1f - shrink) / 2f + edge * context.dpOf(8f) * back
            view.translationY = between(start.top.toFloat(), 0f) + height * (1f - shrink) / 2f
            view.alpha = (open * 3f).coerceIn(0f, 1f)
            body.alpha = ((open - 0.2f) * 2f).coerceIn(0f, 1f)
            view.invalidateOutline()
        }

        override fun onBackStarted(backEvent: BackEvent) {
            animator?.cancel()
            edge = if (backEvent.swipeEdge == BackEvent.EDGE_LEFT) 1f else -1f
        }

        override fun onBackProgressed(backEvent: BackEvent) {
            back = backEvent.progress
            draw()
        }

        override fun onBackCancelled() = run(back, 0f) { back = it }

        override fun onBackInvoked() = close {}

        fun close(then: () -> Unit) {
            if (closing) return
            closing = true
            run(open, 0f, then = {
                remove()
                then()
            }) { open = it }
        }

        fun remove() {
            animator?.cancel()
            dispatcher?.unregisterOnBackInvokedCallback(this)
            dispatcher = null
            host.removeView(view)
            under.forEach { it.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO }
            if (panel === this) panel = null
        }
    }

    private companion object {
        const val SNACK_MS = 6000
        const val TRANSFORM_MS = 500L

        /** Elevations in dp, which also say what draws over what. */
        const val BUTTON_Z = 6f
        const val PANEL_Z = 8f
        const val SNACK_Z = 10f
    }
}
