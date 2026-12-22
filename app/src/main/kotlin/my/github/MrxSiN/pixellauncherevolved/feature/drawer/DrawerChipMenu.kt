package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView

import kotlin.math.min
import kotlin.math.roundToInt

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveRole
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveType

/**
 * The menu a long-press on a drawer chip opens: a floating Material 3 Expressive card anchored to the
 * chip, its header the chip's name, what kind it is and a fan of its apps' icons, then what can be done
 * with it ([Entry]).
 *
 * It grows out of the chip pressed (scale and fade on the emphasized curve, pivoted on the chip) while the
 * drawer behind dims and, where the system allows cross-window blur, blurs; its rows arrive one after
 * another. Every way of closing it (a tap outside, Back, an action) plays the way out first. A destructive
 * action asks for a second tap rather than a dialog: its row turns to the error colour and says so, and
 * goes back after [CONFIRM_MS]. Actions that keep it open (sorting, moving a tab) redraw it in place
 * ([update]), the card easing to its new size.
 *
 * Views only, built in the launcher's activity, coloured from the system palette, labelled from the
 * module's [strings].
 */
internal class DrawerChipMenu(private val anchor: View, private val strings: Resources) {

    sealed interface Entry

    /** A row: [icon] a module drawable, [confirm] asks for a second tap, [keepOpen] leaves the menu up. */
    class Action(
        val icon: Int,
        val label: String,
        val danger: Boolean = false,
        val confirm: String? = null,
        val keepOpen: Boolean = false,
        val run: () -> Unit,
    ) : Entry

    /** A row with a button each way, for moving a tab along the chip row. */
    class Move(val label: String, val leftLabel: String, val rightLabel: String, val canLeft: Boolean, val canRight: Boolean, val onLeft: () -> Unit, val onRight: () -> Unit) : Entry

    /** A connected button group, one option chosen. */
    class Choice(val label: String, val options: List<String>, val selected: Int, val onPick: (Int) -> Unit) : Entry

    class Spec(val title: String, val subtitle: String, val icons: List<Drawable>, val entries: List<Entry>)

    private val context: Context = anchor.context
    private val density = context.resources.displayMetrics.density
    private val card = LinearLayout(context)
    private val root = FrameLayout(context)
    private var window: MenuWindow? = null

    /** Told once the menu has gone, however it went. */
    var onGone: () -> Unit = {}

    init {
        card.orientation = LinearLayout.VERTICAL
        card.background = GradientDrawable().apply {
            cornerRadius = dp(CARD_RADIUS_DP).toFloat()
            setColor(ExpressiveRole.SURFACE_CONTAINER_HIGH.of(context))
        }
        card.elevation = dp(ELEVATION_DP).toFloat()
        card.outlineProvider = ViewOutlineProvider.BACKGROUND
        card.clipToOutline = true
        card.setPadding(0, dp(8f), 0, dp(10f))
        val shadow = dp(SHADOW_ROOM_DP)
        root.setPadding(shadow, shadow, shadow, shadow)
        root.clipToPadding = false
        root.addView(card, FrameLayout.LayoutParams(cardWidth(), ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    fun show(spec: Spec) {
        fill(spec)
        val shadow = dp(SHADOW_ROOM_DP)
        root.measure(View.MeasureSpec.makeMeasureSpec(cardWidth() + 2 * shadow, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        val screen = context.resources.displayMetrics
        val at = IntArray(2).also(anchor::getLocationOnScreen)
        val margin = dp(SCREEN_MARGIN_DP)
        val x = (at[0] - shadow).coerceIn(margin - shadow, screen.widthPixels - margin - cardWidth() - shadow)
        val below = at[1] + anchor.height + dp(GAP_DP) - shadow
        val fitsBelow = below + root.measuredHeight - shadow <= screen.heightPixels - margin
        val y = if (fitsBelow) below else at[1] - dp(GAP_DP) - root.measuredHeight + shadow
        // The card grows out of the chip: the pivot is the chip's centre, in the card's own pixels.
        card.pivotX = (at[0] + anchor.width / 2f - x - shadow).coerceIn(0f, cardWidth().toFloat())
        card.pivotY = if (fitsBelow) 0f else root.measuredHeight - 2f * shadow

        val popup = MenuWindow(root)
        window = popup
        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y)
        dimBehind(popup)
        enter()
    }

    /** Draws [spec] in place of what is shown, the card easing to its new size. */
    fun update(spec: Spec) {
        if (window == null) return
        TransitionManager.beginDelayedTransition(root, AutoTransition().setDuration(UPDATE_MS).setInterpolator(EMPHASIZED))
        fill(spec)
    }

    /** Plays the way out, then closes. */
    fun dismiss() {
        window?.dismiss()
    }

    // ---- Content -----------------------------------------------------------------------------

    private fun fill(spec: Spec) {
        card.removeAllViews()
        card.contentDescription = spec.title
        card.addView(header(spec))
        for (entry in spec.entries) {
            card.addView(
                when (entry) {
                    is Action -> actionRow(entry)
                    is Move -> moveRow(entry)
                    is Choice -> choiceGroup(entry)
                },
            )
        }
    }

    private fun header(spec: Spec): View = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(20f), dp(12f), dp(20f), dp(14f))
        if (spec.icons.isNotEmpty()) {
            addView(iconFan(spec.icons), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(FAN_ICON_DP)).apply { marginEnd = dp(14f) })
        } else {
            addView(monogram(spec.title), LinearLayout.LayoutParams(dp(FAN_ICON_DP), dp(FAN_ICON_DP)).apply { marginEnd = dp(14f) })
        }
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply {
                text = spec.title
                maxLines = 1
                ExpressiveType.TITLE_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
            })
            addView(TextView(context).apply {
                text = spec.subtitle
                maxLines = 1
                ExpressiveType.BODY_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE_VARIANT)
            })
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }

    /** Up to [FAN_MAX] icons overlapping in a fan, the first on top, in the home screen's icon shape, a soft shadow between them. */
    private fun iconFan(icons: List<Drawable>): View = FrameLayout(context).apply {
        val size = dp(FAN_ICON_DP)
        val step = (size * FAN_STEP).roundToInt()
        val shown = icons.take(FAN_MAX)
        clipChildren = false
        for ((i, icon) in shown.withIndex().reversed()) {
            addView(ImageView(context).apply {
                setImageDrawable(icon)
                elevation = dp(2f).toFloat() * (shown.size - i)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                rotation = (i - (shown.size - 1) / 2f) * FAN_TILT
            }, FrameLayout.LayoutParams(size, size).apply { leftMargin = i * step })
        }
        minimumWidth = size + (shown.size - 1) * step
    }

    private fun monogram(title: String): View = TextView(context).apply {
        text = title.trim().take(1).uppercase()
        gravity = Gravity.CENTER
        ExpressiveType.TITLE_LARGE.applyTo(this, ExpressiveRole.ON_PRIMARY_CONTAINER)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(ExpressiveRole.PRIMARY_CONTAINER.of(context))
        }
    }

    private fun actionRow(action: Action): View {
        val tone = if (action.danger) ExpressiveRole.ERROR else ExpressiveRole.ON_SURFACE
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(ROW_DP)
            setPadding(dp(20f), 0, dp(20f), 0)
            background = pressable(Color.TRANSPARENT)
            isClickable = true
            isFocusable = true
        }
        val icon = ImageView(context).apply {
            setImageDrawable(drawable(action.icon, (if (action.danger) ExpressiveRole.ERROR else ExpressiveRole.ON_SURFACE_VARIANT).of(context)))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val label = TextView(context).apply {
            text = action.label
            ExpressiveType.BODY_LARGE.applyTo(this, tone)
        }
        row.addView(icon, LinearLayout.LayoutParams(dp(24f), dp(24f)).apply { marginEnd = dp(16f) })
        row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.contentDescription = action.label

        var armed = false
        val disarm = Runnable {
            armed = false
            label.text = action.label
            row.background = pressable(Color.TRANSPARENT)
        }
        row.setOnClickListener {
            if (action.confirm != null && !armed) {
                // First tap: the row turns to the error colour, says what a second tap does, and the icon shakes.
                armed = true
                row.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                label.text = action.confirm
                row.background = pressable(withAlpha(ExpressiveRole.ERROR.of(context), CONFIRM_TINT))
                icon.animate().cancel()
                icon.rotation = 0f
                ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = SHAKE_MS
                    addUpdateListener { icon.rotation = SHAKE_DEGREES * kotlin.math.sin(it.animatedFraction * Math.PI * 4).toFloat() * (1f - it.animatedFraction) }
                    start()
                }
                row.postDelayed(disarm, CONFIRM_MS)
                return@setOnClickListener
            }
            row.removeCallbacks(disarm)
            if (action.keepOpen) action.run() else leaveThen(action.run)
        }
        return row
    }

    private fun moveRow(move: Move): View = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(ROW_DP)
        setPadding(dp(20f), 0, dp(12f), 0)
        addView(ImageView(context).apply {
            setImageDrawable(drawable(R.drawable.ic_drawer_menu_move, ExpressiveRole.ON_SURFACE_VARIANT.of(context)))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(24f), dp(24f)).apply { marginEnd = dp(16f) })
        addView(TextView(context).apply {
            text = move.label
            ExpressiveType.BODY_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(roundButton(R.drawable.ic_drawer_menu_left, move.leftLabel, move.canLeft, -1, move.onLeft))
        addView(roundButton(R.drawable.ic_drawer_menu_right, move.rightLabel, move.canRight, 1, move.onRight), LinearLayout.LayoutParams(dp(44f), dp(44f)).apply { marginStart = dp(8f) })
    }

    private fun roundButton(icon: Int, label: String, enabled: Boolean, direction: Int, onClick: () -> Unit): View = ImageView(context).apply {
        setImageDrawable(drawable(icon, ExpressiveRole.ON_SECONDARY_CONTAINER.of(context)))
        scaleType = ImageView.ScaleType.CENTER
        background = RippleDrawable(
            ColorStateList.valueOf(withAlpha(ExpressiveRole.ON_SURFACE.of(context), RIPPLE)),
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ExpressiveRole.SECONDARY_CONTAINER.of(context))
            },
            null,
        )
        contentDescription = label
        isEnabled = enabled
        alpha = if (enabled) 1f else DISABLED
        layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f))
        setOnClickListener { view ->
            // A nudge the way the tab went.
            view.animate().cancel()
            view.translationX = 0f
            view.animate().translationX(dp(4f) * direction.toFloat()).setDuration(NUDGE_MS).withEndAction {
                view.animate().translationX(0f).setDuration(NUDGE_MS * 2).setInterpolator(EMPHASIZED).start()
            }.start()
            onClick()
        }
    }

    /**
     * Material 3 connected buttons: the chosen one filled and fully round, the rest tonal with tight inner
     * corners. Picking one morphs both: the new one's inner corners round out as it fills, the old one's
     * tighten as it empties.
     */
    private fun choiceGroup(choice: Choice): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16f), dp(2f), dp(16f), dp(10f))
        addView(TextView(context).apply {
            text = choice.label
            ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.PRIMARY)
            setPadding(dp(4f), 0, 0, dp(8f))
        })
        val group = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val outer = dp(SEGMENT_DP) / 2f
        val inner = dp(INNER_CORNER_DP).toFloat()
        val last = choice.options.lastIndex
        val shapes = ArrayList<GradientDrawable>()
        val labels = ArrayList<TextView>()
        var chosen = choice.selected

        fun startOf(i: Int, on: Boolean) = if (on || i == 0) outer else inner
        fun endOf(i: Int, on: Boolean) = if (on || i == last) outer else inner
        fun paint(i: Int, on: Boolean) {
            shapes[i].setColor((if (on) ExpressiveRole.PRIMARY else ExpressiveRole.SURFACE_CONTAINER_HIGHEST).of(context))
            labels[i].setTextColor((if (on) ExpressiveRole.ON_PRIMARY else ExpressiveRole.ON_SURFACE_VARIANT).of(context))
            labels[i].isSelected = on
        }
        fun morph(i: Int, on: Boolean) {
            val fromStart = startOf(i, !on)
            val fromEnd = endOf(i, !on)
            val toStart = startOf(i, on)
            val toEnd = endOf(i, on)
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = MORPH_MS
                interpolator = EMPHASIZED
                addUpdateListener {
                    val f = it.animatedFraction
                    shapes[i].cornerRadii = corners(fromStart + (toStart - fromStart) * f, fromEnd + (toEnd - fromEnd) * f)
                }
                start()
            }
            paint(i, on)
        }

        for ((i, option) in choice.options.withIndex()) {
            val on = i == chosen
            val shape = GradientDrawable().apply { cornerRadii = corners(startOf(i, on), endOf(i, on)) }
            shapes += shape
            val segment = TextView(context).apply {
                text = option
                gravity = Gravity.CENTER
                maxLines = 1
                ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE_VARIANT)
                background = RippleDrawable(ColorStateList.valueOf(withAlpha(ExpressiveRole.ON_SURFACE.of(context), RIPPLE)), shape, null)
                contentDescription = option
                setOnClickListener {
                    if (i == chosen) return@setOnClickListener
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    val before = chosen
                    chosen = i
                    if (before >= 0) morph(before, false)
                    morph(i, true)
                    choice.onPick(i)
                }
            }
            labels += segment
            paint(i, on)
            group.addView(segment, LinearLayout.LayoutParams(0, dp(SEGMENT_DP), 1f).apply { if (i > 0) marginStart = dp(2f) })
        }
        addView(group)
    }

    // ---- Motion ------------------------------------------------------------------------------

    private fun enter() {
        card.alpha = 0f
        card.scaleX = ENTER_SCALE
        card.scaleY = ENTER_SCALE
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(ENTER_MS).setInterpolator(EMPHASIZED).start()
        val rise = dp(10f).toFloat()
        for (i in 0 until card.childCount) {
            val child = card.getChildAt(i)
            child.alpha = 0f
            child.translationY = -rise
            child.animate().alpha(1f).translationY(0f).setStartDelay(ROW_DELAY_MS + i * ROW_STAGGER_MS)
                .setDuration(ROW_MS).setInterpolator(EMPHASIZED).start()
        }
    }

    /** Plays the way out, then runs [then] once the window is gone. */
    private fun leaveThen(then: () -> Unit) {
        val popup = window ?: return then()
        popup.after = then
        popup.dismiss()
    }

    private fun exit(done: () -> Unit) {
        card.animate().cancel()
        card.animate().alpha(0f).scaleX(EXIT_SCALE).scaleY(EXIT_SCALE).setStartDelay(0).setDuration(EXIT_MS)
            .setInterpolator(EMPHASIZED_ACCELERATE).withEndAction(done).start()
    }

    /** Dims and, where the system allows it, blurs the drawer behind the menu. */
    private fun dimBehind(popup: PopupWindow) {
        runCatching {
            val decor = popup.contentView.rootView
            val params = decor.layoutParams as WindowManager.LayoutParams
            val manager = context.getSystemService(WindowManager::class.java)
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND
            params.dimAmount = DIM
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && manager.isCrossWindowBlurEnabled) {
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                params.blurBehindRadius = dp(BLUR_DP)
            }
            manager.updateViewLayout(decor, params)
        }
    }

    /**
     * The window the menu lives in. Every way it is closed goes through [dismiss], which plays the way out
     * first; a tap outside is caught before the window would close at once, and closes it the same way.
     */
    private inner class MenuWindow(content: View) : PopupWindow(content, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true) {
        var after: (() -> Unit)? = null
        private var leaving = false

        init {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            isOutsideTouchable = true
            animationStyle = 0
            elevation = 0f
            setTouchInterceptor { _, event ->
                if (event.action == MotionEvent.ACTION_OUTSIDE) {
                    dismiss()
                    true
                } else {
                    false
                }
            }
        }

        override fun dismiss() {
            if (leaving) return
            leaving = true
            exit {
                runCatching { super.dismiss() }
                window = null
                onGone()
                after?.invoke()
            }
        }
    }

    // ---- Small things ------------------------------------------------------------------------

    private fun drawable(id: Int, color: Int): Drawable? = runCatching { strings.getDrawable(id, null) }.getOrNull()?.mutate()?.apply { setTint(color) }

    private fun pressable(fill: Int): Drawable = RippleDrawable(
        ColorStateList.valueOf(withAlpha(ExpressiveRole.ON_SURFACE.of(context), RIPPLE)),
        GradientDrawable().apply { setColor(fill) },
        ColorDrawable(Color.WHITE),
    )

    private fun corners(start: Float, end: Float): FloatArray {
        val rtl = context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val (left, right) = if (rtl) end to start else start to end
        return floatArrayOf(left, left, right, right, right, right, left, left)
    }

    private fun withAlpha(color: Int, alpha: Float): Int = (color and 0x00FFFFFF) or ((alpha * 255).roundToInt() shl 24)

    private fun cardWidth(): Int = min(dp(CARD_WIDTH_DP), context.resources.displayMetrics.widthPixels - 2 * dp(SCREEN_MARGIN_DP))

    private fun dp(value: Float): Int = (value * density).roundToInt()

    private companion object {
        const val CARD_WIDTH_DP = 320f
        const val CARD_RADIUS_DP = 28f
        const val ELEVATION_DP = 12f
        const val SHADOW_ROOM_DP = 24f
        const val SCREEN_MARGIN_DP = 12f
        const val GAP_DP = 6f
        const val ROW_DP = 56f
        const val SEGMENT_DP = 44f
        const val INNER_CORNER_DP = 8f
        const val FAN_ICON_DP = 40f
        const val FAN_STEP = 0.55f
        const val FAN_MAX = 4
        const val FAN_TILT = 6f
        const val DIM = 0.32f
        const val BLUR_DP = 18f
        const val RIPPLE = 0.12f
        const val CONFIRM_TINT = 0.14f
        const val DISABLED = 0.38f

        const val ENTER_SCALE = 0.82f
        const val EXIT_SCALE = 0.92f
        const val ENTER_MS = 380L
        const val EXIT_MS = 160L
        const val ROW_MS = 300L
        const val ROW_DELAY_MS = 40L
        const val ROW_STAGGER_MS = 28L
        const val UPDATE_MS = 240L
        const val MORPH_MS = 320L
        const val NUDGE_MS = 70L
        const val SHAKE_MS = 360L
        const val SHAKE_DEGREES = 14f
        const val CONFIRM_MS = 3000L

        /** Material 3's emphasized decelerate and accelerate curves. */
        val EMPHASIZED = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
        val EMPHASIZED_ACCELERATE = PathInterpolator(0.3f, 0f, 0.8f, 0.15f)
    }
}
