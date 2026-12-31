package my.github.MrxSiN.pixellauncherevolved.feature.settings

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

import java.text.Collator

import androidx.annotation.StringRes

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceSource
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceMotion as CardMotion

/**
 * The Add sheet for At a Glance cards or extras: a Material 3 Expressive bottom sheet.
 *
 * - It rises on a spring, follows a drag on its handle or header, and settles back or leaves.
 * - A search field and filter chips narrow the list; the sources are grouped ([Group]) and sorted
 *   by name within each group, each group a card of rows with wide corners on its ends.
 * - The rows come in one after another. A tap on one adds it: its button turns into a tick, then
 *   the row folds away and the rest close up, so several can be added in one visit. A source that
 *   needs a permission first opens its own sheet instead ([onAdd] answers false), and this one
 *   leaves.
 */
internal class GlanceAddSheet(
    private val ui: GlanceUi,
    private val kind: GlanceSource.Kind,
    sources: List<GlanceSource>,
    /** Adds the source; false when it opened something else instead and this sheet should leave. */
    private val onAdd: (GlanceSource) -> Boolean,
) {
    private val context = ui.context
    private val collator = Collator.getInstance()

    /** Each source's name and description, read once, sorted by name. */
    private class Entry(val source: GlanceSource, val group: Group, val title: String, val description: String)

    private val remaining = sources.map { Entry(it, groupOf(it.id), ui.string(it.titleRes), ui.string(it.descriptionRes)) }
        .sortedWith { a, b -> collator.compare(a.title, b.title) }
        .toMutableList()

    private var query = ""
    private var group: Group? = null
    /** How the next [render] brings its rows in: the first time slower and from further, after a filter quicker. */
    private var entrance = Entrance.FIRST

    private enum class Entrance { FIRST, QUICK, NONE }

    private lateinit var dialog: SheetDialog
    private lateinit var sheet: LinearLayout
    private lateinit var list: LinearLayout
    private lateinit var count: TextView
    private lateinit var chips: LinearLayout
    private val chipOf = LinkedHashMap<Group?, GlanceChip>()

    fun show() {
        dialog = SheetDialog()
        val root = FrameLayout(context)
        // A tap above the sheet closes it.
        root.setOnClickListener { dialog.cancel() }
        sheet = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            background = ExpressiveShapes.roundedTop(ExpressiveRole.SURFACE_CONTAINER.of(context), dp(ExpressiveShapes.DIALOG_RADIUS_DP).toFloat())
            addView(header())
            addView(search())
            addView(filters())
            addView(ScrollView(context).apply {
                isVerticalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                clipToPadding = false
                list = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(16f), dp(8f), dp(16f), dp(24f))
                }
                addView(list)
                setOnApplyWindowInsetsListener { view, insets ->
                    val bottom = insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.ime()).bottom
                    list.setPadding(dp(16f), dp(8f), dp(16f), dp(24f) + bottom)
                    insets
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        val screen = context.resources.displayMetrics.heightPixels
        root.addView(sheet, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT).apply {
            topMargin = (screen * TOP_SHARE).toInt()
        })
        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setWindowAnimations(0)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(DIM)
            // Edge to edge: the sheet runs under the navigation bar (its list padded by the bar's
            // height), rather than stopping above it on a black strip.
            setDecorFitsSystemWindows(false)
            // Without this flag the window draws a black bar of its own behind the navigation bar.
            addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            // and the window manager keeps a dialog's frame clear of the system bars unless told not to.
            attributes = attributes.apply { fitInsetsTypes = 0 }
            navigationBarColor = Color.TRANSPARENT
            isNavigationBarContrastEnforced = false
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN)
        }
        dialog.setCanceledOnTouchOutside(true)
        render()
        dialog.show()
        // Rise from below the screen on Expressive's default spatial spring.
        sheet.translationY = screen.toFloat()
        sheet.animate().translationY(0f).setInterpolator(RISE).setDuration(RISE.duration).start()
    }

    // ---- Parts --------------------------------------------------------------------------------

    @SuppressLint("ClickableViewAccessibility")
    private fun header(): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(24f), 0, dp(24f), dp(8f))
        addView(View(context).apply {
            background = ExpressiveShapes.rounded(ExpressiveRole.ON_SURFACE_VARIANT.of(context).withAlpha(0x66), dp(2f).toFloat())
        }, LinearLayout.LayoutParams(dp(32f), dp(4f)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(16f)
            bottomMargin = dp(20f)
        })
        addView(TextView(context).apply {
            text = ui.string(if (kind == GlanceSource.Kind.CARD) R.string.glance_add_cards else R.string.glance_add_extras)
            ExpressiveType.HEADLINE_SMALL.applyTo(this, ExpressiveRole.ON_SURFACE)
        })
        count = TextView(context).apply { ExpressiveType.BODY_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE_VARIANT) }
        addView(count, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4f) })
        setOnTouchListener(Drag())
    }

    private fun search(): View = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(56f)
        setPadding(dp(20f), 0, dp(8f), 0)
        background = ExpressiveShapes.pill(context, ExpressiveRole.SURFACE_CONTAINER_HIGHEST.of(context))
        addView(ImageView(context).apply {
            setImageDrawable(ui.drawable(R.drawable.ic_glance_search)?.mutate())
            imageTintList = ColorStateList.valueOf(ExpressiveRole.ON_SURFACE_VARIANT.of(context))
        }, LinearLayout.LayoutParams(dp(24f), dp(24f)).apply { marginEnd = dp(16f) })
        val field = EditText(context).apply {
            hint = ui.string(R.string.glance_add_search)
            ExpressiveType.BODY_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
            setHintTextColor(ExpressiveRole.ON_SURFACE_VARIANT.of(context))
            background = null
            setPadding(0, 0, 0, 0)
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        addView(field, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val clear = ImageView(context).apply {
            setImageDrawable(ui.drawable(R.drawable.ic_glance_close)?.mutate())
            imageTintList = ColorStateList.valueOf(ExpressiveRole.ON_SURFACE_VARIANT.of(context))
            contentDescription = ui.string(R.string.glance_add_search_clear)
            setPadding(dp(12f), dp(12f), dp(12f), dp(12f))
            background = ExpressiveShapes.pill(context, Color.TRANSPARENT)
            scaleX = 0f
            scaleY = 0f
            visibility = View.INVISIBLE
            setOnClickListener { field.setText("") }
        }
        addView(clear, LinearLayout.LayoutParams(dp(48f), dp(48f)))
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val next = s?.toString()?.trim().orEmpty()
                val showClear = next.isNotEmpty()
                if (showClear != (clear.visibility == View.VISIBLE)) {
                    clear.visibility = View.VISIBLE
                    clear.animate().scaleX(if (showClear) 1f else 0f).scaleY(if (showClear) 1f else 0f)
                        .setInterpolator(if (showClear) POP else GlanceMotion.MOVE).setDuration(if (showClear) POP.duration else GlanceMotion.SHORT)
                        .withEndAction { if (!showClear) clear.visibility = View.INVISIBLE }.start()
                }
                if (next == query) return
                query = next
                render()
            }
        })
        field.setOnEditorActionListener { view, _, _ ->
            context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(view.windowToken, 0)
            true
        }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(16f)
            marginEnd = dp(16f)
            topMargin = dp(8f)
        }
    }

    private fun filters(): View = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        clipToPadding = false
        setPadding(dp(16f), dp(12f), dp(16f), dp(4f))
        chips = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val groups = listOf<Group?>(null) + Group.entries.filter { g -> remaining.any { it.group == g } }
        for (g in groups) {
            val chip = GlanceChip(context, ui.string(g?.title ?: R.string.glance_add_all))
            chip.select(g == null, animate = false)
            chip.setOnClickListener { choose(g) }
            chipOf[g] = chip
            chips.addView(chip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                if (chips.childCount > 0) marginStart = dp(8f)
            })
        }
        addView(chips)
    }

    private fun choose(g: Group?) {
        if (g == group) return
        group = g
        for ((key, chip) in chipOf) chip.select(key == g)
        sheet.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
        render()
    }

    // ---- The list ------------------------------------------------------------------------------

    /** Lays the list out again for the search and filter; its rows rise in one after another ([entrance]). */
    private fun render() {
        count.text = ui.string(R.string.glance_add_count, remaining.size)
        list.removeAllViews()
        val needle = query.lowercase()
        val shown = remaining.filter { (group == null || it.group == group) && (needle.isEmpty() || it.title.lowercase().contains(needle) || it.description.lowercase().contains(needle)) }
        if (shown.isEmpty()) {
            list.addView(TextView(context).apply {
                text = when {
                    remaining.isEmpty() -> ui.string(R.string.glance_add_none)
                    else -> ui.string(R.string.glance_add_no_match, query)
                }
                ExpressiveType.BODY_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE_VARIANT)
                gravity = Gravity.CENTER
                setPadding(dp(24f), dp(48f), dp(24f), dp(48f))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        var index = 0
        for (g in Group.entries) {
            val rows = shown.filter { it.group == g }
            if (rows.isEmpty()) continue
            list.addView(TextView(context).apply {
                text = ui.string(g.title)
                ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.PRIMARY)
                setPadding(dp(8f), dp(if (list.childCount == 0) 8f else 20f), dp(8f), dp(8f))
                enter(this, index++)
            })
            rows.forEachIndexed { i, entry ->
                val placement = when {
                    rows.size == 1 -> RowPlacement.SINGLE
                    i == 0 -> RowPlacement.TOP
                    i == rows.lastIndex -> RowPlacement.BOTTOM
                    else -> RowPlacement.MIDDLE
                }
                list.addView(row(entry, placement).also { enter(it, index++) }, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { if (i > 0) topMargin = dp(ExpressiveShapes.ROW_GAP_DP) })
            }
        }
        entrance = Entrance.QUICK
    }

    /** [view] rises in after those before it: the first time from further and later, after a filter quickly. */
    private fun enter(view: View, index: Int) {
        if (entrance == Entrance.NONE || index >= STAGGER_LIMIT) return
        val first = entrance == Entrance.FIRST
        view.alpha = 0f
        view.translationY = dp(if (first) 32f else 14f).toFloat()
        view.animate().alpha(1f).translationY(0f)
            .setStartDelay((if (first) RISE_DELAY_MS else 0L) + index * (if (first) STAGGER_MS else QUICK_STAGGER_MS))
            .setInterpolator(SETTLE).setDuration(SETTLE.duration).start()
    }

    /** One source: its icon in a tonal shape, its name and what it shows, and an add button. */
    private fun row(entry: Entry, placement: RowPlacement): View = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(76f)
        setPadding(dp(16f), dp(12f), dp(12f), dp(12f))
        background = ExpressiveShapes.card(context, placement)
        isClickable = true
        isFocusable = true
        addView(FrameLayout(context).apply {
            background = ExpressiveShapes.rounded(ExpressiveRole.SECONDARY_CONTAINER.of(context), dp(14f).toFloat())
            addView(ImageView(context).apply {
                setImageDrawable(ui.drawable(GlanceScreen.iconOf(entry.source.id))?.mutate())
                imageTintList = ColorStateList.valueOf(ExpressiveRole.ON_SECONDARY_CONTAINER.of(context))
            }, FrameLayout.LayoutParams(dp(22f), dp(22f), Gravity.CENTER))
        }, LinearLayout.LayoutParams(dp(44f), dp(44f)).apply { marginEnd = dp(16f) })
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply {
                text = entry.title
                ExpressiveType.TITLE_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
            })
            addView(TextView(context).apply {
                text = entry.description
                ExpressiveType.BODY_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE_VARIANT)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            })
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val button = Surface(context, ExpressiveRole.SECONDARY_CONTAINER.of(context), dp(20f).toFloat())
        val glyph = ImageView(context).apply {
            setImageDrawable(ui.drawable(R.drawable.ic_glance_add)?.mutate())
            imageTintList = ColorStateList.valueOf(ExpressiveRole.ON_SECONDARY_CONTAINER.of(context))
        }
        addView(FrameLayout(context).apply {
            background = button.drawable
            addView(glyph, FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.CENTER))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(40f), dp(40f)).apply { marginStart = dp(12f) })
        contentDescription = ui.string(R.string.glance_add_one, entry.title)
        GlanceMotion.pressable(this, 0.97f)
        setOnClickListener { add(entry, this, button, glyph) }
    }

    /** Adds [entry]: the button fills and becomes a tick, then the row folds away; or the sheet leaves. */
    private fun add(entry: Entry, row: View, button: Surface, glyph: ImageView) {
        if (entry !in remaining) return
        if (!onAdd(entry.source)) {
            dialog.cancel()
            return
        }
        remaining.remove(entry)
        row.isEnabled = false
        row.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        row.announceForAccessibility(ui.string(R.string.glance_add_added, entry.title))
        GlanceMotion.color(button.color, ExpressiveRole.PRIMARY.of(context)) { button.color = it }
        glyph.animate().scaleX(0f).scaleY(0f).rotation(-90f).setDuration(GlanceMotion.SHORT).setInterpolator(GlanceMotion.MOVE).withEndAction {
            glyph.setImageDrawable(ui.drawable(R.drawable.ic_glance_check)?.mutate())
            glyph.imageTintList = ColorStateList.valueOf(ExpressiveRole.ON_PRIMARY.of(context))
            glyph.rotation = 0f
            glyph.animate().scaleX(1f).scaleY(1f).setInterpolator(POP).setDuration(POP.duration).start()
        }.start()
        count.text = ui.string(R.string.glance_add_count, remaining.size)
        row.postDelayed({
            if (!dialog.isShowing) return@postDelayed
            // Fold the row away in place: it shrinks and fades while its height closes, so the rows
            // below slide up; then the list is laid out again at rest, settling the group's corners.
            val params = row.layoutParams as LinearLayout.LayoutParams
            val height = row.height
            val margin = params.topMargin
            row.animate().alpha(0f).scaleX(0.94f).scaleY(0.6f).setDuration(GlanceMotion.SHORT).setInterpolator(GlanceMotion.MOVE).start()
            android.animation.ValueAnimator.ofFloat(1f, 0f).apply {
                duration = GlanceMotion.MEDIUM
                interpolator = GlanceMotion.MOVE
                addUpdateListener {
                    val f = it.animatedValue as Float
                    params.height = (height * f).toInt()
                    params.topMargin = (margin * f).toInt()
                    row.layoutParams = params
                }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        if (!dialog.isShowing) return
                        entrance = Entrance.NONE
                        render()
                    }
                })
                start()
            }
        }, FOLD_AFTER_MS)
    }

    // ---- Leaving -------------------------------------------------------------------------------

    /** Sinks the sheet off the screen, then dismisses the window. */
    private fun close() {
        if (sheet.tag == LEAVING) return
        sheet.tag = LEAVING
        sheet.findFocus()?.let { context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(it.windowToken, 0) }
        sheet.animate().translationY(sheet.height.toFloat().coerceAtLeast(1f)).setInterpolator(GlanceMotion.MOVE)
            .setDuration(GlanceMotion.MEDIUM).withEndAction { dialog.dismiss() }.start()
        dialog.window?.let { window ->
            android.animation.ValueAnimator.ofFloat(DIM, 0f).apply {
                duration = GlanceMotion.MEDIUM
                addUpdateListener { window.setDimAmount(it.animatedValue as Float) }
                start()
            }
        }
    }

    /** Back, a tap above and a drag down all close through [close]. */
    private inner class SheetDialog : Dialog(context) {
        init {
            requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        }

        override fun cancel() = close()
    }

    /** Follows a drag on the header; let go far or fast enough and the sheet leaves, else it springs back. */
    private inner class Drag : View.OnTouchListener {
        private var startY = 0f
        private var tracker: VelocityTracker? = null

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(view: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startY = event.rawY
                    tracker = VelocityTracker.obtain().also { it.addMovement(event) }
                    sheet.animate().cancel()
                }
                MotionEvent.ACTION_MOVE -> {
                    tracker?.addMovement(event)
                    val dy = event.rawY - startY
                    // Down follows the finger; up resists.
                    sheet.translationY = if (dy > 0) dy else dy / 6f
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val velocity = tracker?.run { addMovement(event); computeCurrentVelocity(1000); yVelocity } ?: 0f
                    tracker?.recycle()
                    tracker = null
                    if (sheet.translationY > sheet.height * DISMISS_SHARE || velocity > dp(1200f)) {
                        close()
                    } else {
                        sheet.animate().translationY(0f).setInterpolator(POP).setDuration(POP.duration).start()
                    }
                }
            }
            return true
        }
    }

    private fun dp(value: Float): Int = context.dpOf(value)

    /** The groups the Add sheet sorts sources into, in the order they show. */
    enum class Group(@param:StringRes val title: Int) {
        MUSIC(R.string.glance_group_music),
        TIME(R.string.glance_group_time),
        PLANS(R.string.glance_group_plans),
        OUTSIDE(R.string.glance_group_outside),
        WELLBEING(R.string.glance_group_wellbeing),
        CONNECTED(R.string.glance_group_connected),
        PHONE(R.string.glance_group_phone),
        APPS(R.string.glance_group_apps),
    }

    companion object {
        /** Each source's group, by its stable id, as [GlanceScreen.iconOf] picks its icon. */
        fun groupOf(id: String): Group = when (id) {
            "now_playing", "resume", "music", "ambient_music", "headphone_battery" -> Group.MUSIC
            "steps", "water", "focus" -> Group.WELLBEING
            "smart_home", "rates", "automation" -> Group.CONNECTED
            "clock", "time", "date", "date_short", "world_clock", "countdown", "greeting", "alarm", "time_left" -> Group.TIME
            "calendar", "calendar_next", "birthdays", "note", "todo", "delivery" -> Group.PLANS
            "weather", "sun", "commute", "travel", "air", "moon" -> Group.OUTSIDE
            "battery", "charging", "charging_speed", "heat", "storage", "connectivity", "torch", "devices" -> Group.PHONE
            else -> Group.APPS
        }

        private val LEAVING = Any()

        /** Expressive's default spatial spring (rising), slow effects spring (rows), fast spatial (pops). */
        private val RISE = CardMotion.Spring(0.85f, 300f)
        private val SETTLE = CardMotion.Spring(0.8f, 380f)
        private val POP = CardMotion.Spring(0.55f, 700f)

        private const val TOP_SHARE = 0.1f
        private const val DIM = 0.32f
        private const val DISMISS_SHARE = 0.25f
        private const val RISE_DELAY_MS = 80L
        private const val STAGGER_MS = 28L
        private const val QUICK_STAGGER_MS = 16L
        private const val STAGGER_LIMIT = 14
        private const val FOLD_AFTER_MS = 520L
    }
}
