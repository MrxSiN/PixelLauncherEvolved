package my.github.MrxSiN.pixellauncherevolved.feature.settings

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

import java.time.LocalDate

import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceFormats
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOption
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.MusicVisualizer

/** The controls of an At a Glance card's customization page ([GlanceStudio]), one per kind of option. */

/** A control on a card of its own under its name; one that [bleed]s runs out to the card's sides. */
internal class ControlCard(ui: GlanceUi, title: CharSequence, control: View, bleed: Boolean = false) : LinearLayout(ui.context) {
    init {
        orientation = VERTICAL
        background = GradientDrawable().apply { cornerRadius = context.dpOf(28f).toFloat(); setColor(ExpressiveRole.SURFACE_BRIGHT.of(context)) }
        clipToOutline = true
        val side = context.dpOf(20f)
        setPadding(0, context.dpOf(16f), 0, context.dpOf(18f))
        addView(TextView(context).apply {
            text = title
            ExpressiveType.TITLE_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
            setPadding(side, 0, side, context.dpOf(12f))
        })
        addView(control, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { if (!bleed) { marginStart = side; marginEnd = side } })
    }
}

/** One part of the card, on or off: a round badge that turns into its own shape with a tick, on a tile that rounds off and fills. */
@SuppressLint("ViewConstructor")
internal class PieceTile(ui: GlanceUi, label: CharSequence, lobes: Int, private var on: Boolean, onToggle: (Boolean) -> Unit) : LinearLayout(ui.context) {

    private val surface = Surface(context, 0, 0f)
    private val shape = CookieDrawable(lobes, 0)
    private val glyph = ImageView(context)
    private val words = TextView(context)
    private val add = ui.drawable(R.drawable.ic_glance_add)
    private val check = ui.drawable(R.drawable.ic_glance_check)
    private var running: ValueAnimator? = null

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = surface.drawable
        minimumHeight = context.dpOf(76f)
        setPadding(context.dpOf(14f), context.dpOf(12f), context.dpOf(16f), context.dpOf(12f))
        isClickable = true
        isFocusable = true
        addView(FrameLayout(context).apply {
            background = shape
            addView(glyph, FrameLayout.LayoutParams(context.dpOf(22f), context.dpOf(22f), Gravity.CENTER))
        }, LayoutParams(context.dpOf(44f), context.dpOf(44f)))
        addView(words.apply {
            text = label
            ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = context.dpOf(12f) })
        setOnClickListener {
            on = !on
            performHapticFeedback(if (on) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF)
            draw(animate = true)
            onToggle(on)
        }
        accessibilityDelegate = object : AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Switch::class.java.name
                info.isCheckable = true
                info.isChecked = on
            }
        }
        GlanceMotion.pressable(this, 0.94f)
        draw(animate = false)
    }

    private fun draw(animate: Boolean) {
        val fill = (if (on) ExpressiveRole.PRIMARY_CONTAINER else ExpressiveRole.SURFACE_BRIGHT).of(context)
        val badge = (if (on) ExpressiveRole.PRIMARY else ExpressiveRole.SURFACE_CONTAINER_HIGHEST).of(context)
        val round = context.dpOf(if (on) 38f else 22f).toFloat()
        val amount = if (on) 1f else 0f
        words.setTextColor((if (on) ExpressiveRole.ON_PRIMARY_CONTAINER else ExpressiveRole.ON_SURFACE).of(context))
        glyph.setImageDrawable(if (on) check else add)
        glyph.imageTintList = ColorStateList.valueOf((if (on) ExpressiveRole.ON_PRIMARY else ExpressiveRole.ON_SURFACE_VARIANT).of(context))
        running?.cancel()
        if (!animate) {
            surface.color = fill; shape.color = badge; shape.amount = amount; surface.fill.cornerRadius = round
            return
        }
        GlanceMotion.color(surface.color, fill) { surface.color = it }
        GlanceMotion.color(shape.color, badge) { shape.color = it }
        val from = shape.amount
        val turned = shape.turn
        val corner = surface.fill.cornerRadius
        running = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = GlanceMotion.LONG
            interpolator = GlanceMotion.SPRING
            addUpdateListener {
                val t = it.animatedValue as Float
                shape.amount = from + (amount - from) * t
                shape.turn = turned + (if (on) TURN else -TURN) * t
                surface.fill.cornerRadius = (corner + (round - corner) * t).coerceAtLeast(0f)
            }
            start()
        }
        glyph.scaleX = 0.3f; glyph.scaleY = 0.3f
        glyph.animate().scaleX(1f).scaleY(1f).setDuration(GlanceMotion.LONG).setInterpolator(GlanceMotion.SPRING).start()
    }

    private companion object {
        const val TURN = (PI / 2).toFloat()
    }
}

/**
 * Choices as a row of large tiles to swipe through, each with its picture or how it reads; the one
 * chosen fills, rounds off fully and comes to the middle. [again] lets the chosen one be tapped again.
 */
@SuppressLint("ViewConstructor")
internal class ChoiceRail(context: Context, private val entries: List<Entry>, private var chosen: Int, private val again: Boolean = false, private val onChoose: (Int) -> Unit) :
    HorizontalScrollView(context) {

    class Entry(val label: CharSequence, val picture: Drawable? = null, val note: CharSequence? = null)

    private val row = LinearLayout(context)
    private val surfaces = ArrayList<Surface>()

    init {
        isHorizontalScrollBarEnabled = false
        clipToPadding = false
        setPadding(context.dpOf(20f), 0, context.dpOf(20f), 0)
        addView(row)
        entries.forEachIndexed { index, entry ->
            val surface = Surface(context, 0, 0f).also { surfaces += it }
            row.addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = surface.drawable
                minimumWidth = context.dpOf(88f)
                setPadding(context.dpOf(20f), context.dpOf(12f), context.dpOf(20f), context.dpOf(12f))
                isClickable = true
                isFocusable = true
                entry.picture?.let { picture ->
                    addView(ImageView(context).apply { setImageDrawable(picture.mutate()) }, LinearLayout.LayoutParams(context.dpOf(32f), context.dpOf(32f)).apply { bottomMargin = context.dpOf(6f) })
                }
                addView(TextView(context).apply {
                    text = entry.label
                    maxLines = 1
                    (if (entry.picture == null) ExpressiveType.TITLE_MEDIUM else ExpressiveType.LABEL_LARGE).applyTo(this, ExpressiveRole.ON_SURFACE)
                }, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
                entry.note?.let { note ->
                    addView(TextView(context).apply {
                        text = note
                        maxLines = 1
                        ExpressiveType.LABEL_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
                    }, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
                }
                setOnClickListener { choose(index) }
                GlanceMotion.pressable(this, 0.92f)
            }, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, context.dpOf(84f)).apply { if (index > 0) marginStart = context.dpOf(6f) })
        }
        draw(animate = false)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        if (changed) scrollTo(middle(), 0)
    }

    private fun middle(): Int = row.getChildAt(chosen).let { it.left + it.width / 2 - (width - paddingLeft - paddingRight) / 2 }

    private fun choose(index: Int) {
        if (index == chosen && !again) return
        val moved = index != chosen
        chosen = index
        if (moved) {
            performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
            draw(animate = true)
            smoothScrollTo(middle(), 0)
        }
        onChoose(index)
    }

    private fun draw(animate: Boolean) {
        surfaces.forEachIndexed { index, surface ->
            val on = index == chosen
            val tile = row.getChildAt(index) as ViewGroup
            tile.isSelected = on
            val ink = (if (on) ExpressiveRole.ON_PRIMARY else ExpressiveRole.ON_SURFACE).of(context)
            for (i in 0 until tile.childCount) when (val part = tile.getChildAt(i)) {
                is TextView -> part.setTextColor(ink)
                is ImageView -> (part.drawable as? CookieDrawable)?.let { it.color = ink } ?: run { part.imageTintList = ColorStateList.valueOf(ink) }
            }
            val fill = (if (on) ExpressiveRole.PRIMARY else ExpressiveRole.SURFACE_CONTAINER_HIGHEST).of(context)
            val round = context.dpOf(if (on) 42f else 18f).toFloat()
            if (!animate) {
                surface.color = fill
                surface.fill.cornerRadius = round
                return@forEachIndexed
            }
            if (surface.color == fill) return@forEachIndexed
            GlanceMotion.color(surface.color, fill) { surface.color = it }
            ValueAnimator.ofFloat(surface.fill.cornerRadius, round).apply {
                duration = GlanceMotion.LONG
                interpolator = GlanceMotion.SPRING
                addUpdateListener { surface.fill.cornerRadius = (it.animatedValue as Float).coerceAtLeast(0f) }
                start()
            }
            if (on) (tile.getChildAt(0) as? ImageView)?.let { it.animate().rotationBy(360f).setDuration(GlanceMotion.LONG).setInterpolator(GlanceMotion.MOVE).start() }
        }
    }
}

/** The stops and steps of a [NumberDial]; tested without a phone. */
internal object DialSteps {

    /** The usual numbers and [now], in order. 0, a default of no number ("Never"), is the first. */
    fun stops(listed: List<Int>, now: Int): List<Int> = (listed + now).distinct().sorted()

    /** The next round number up or down from [now]: by ones while small or while the usual ones lie close together. */
    fun nudge(now: Int, up: Boolean, listed: List<Int>): Int {
        val numbers = listed.filter { it > 0 }
        val size = if (up) now else now - 1
        val step = when {
            numbers.isNotEmpty() && numbers.max() - numbers.min() <= CLOSE || size < 20 -> 1
            size < 120 -> 5
            size < 1_000 -> 10
            else -> 500
        }
        val next = if (up) now / step * step + step else (now - 1) / step * step
        return next.coerceIn(if (0 in listed) 0 else 1, MOST)
    }

    const val MOST = 99_999
    private const val CLOSE = 10
}

/** A number: large and read in words, a slider over its usual stops, a step less or more at its sides; a tap on it types any other. */
@SuppressLint("ViewConstructor")
internal class NumberDial(private val ui: GlanceUi, private val option: GlanceOption, value: String?, private val onStore: (String?) -> Unit) : LinearLayout(ui.context) {

    private val listed = listOf(option.number) + option.choices.mapNotNull { it.value.toIntOrNull() }
    private var now = value?.toIntOrNull()?.takeIf { it > 0 } ?: option.number
    private var stops = DialSteps.stops(listed, now)
    private val words = TextView(context)
    private val bar = SeekBar(context)
    private var drawing = false

    init {
        orientation = VERTICAL
        background = GradientDrawable().apply { cornerRadius = context.dpOf(28f).toFloat(); setColor(ExpressiveRole.SURFACE_BRIGHT.of(context)) }
        setPadding(context.dpOf(20f), context.dpOf(16f), context.dpOf(20f), context.dpOf(12f))
        addView(TextView(context).apply {
            text = ui.string(option.titleRes)
            ExpressiveType.TITLE_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
        })
        addView(LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(words.apply {
                ExpressiveType.HEADLINE_SMALL.applyTo(this, ExpressiveRole.PRIMARY)
                isClickable = true
                isFocusable = true
                minHeight = context.dpOf(48f)
                gravity = Gravity.CENTER_VERTICAL
                stateDescription = ui.string(R.string.studio_type_number)
                setOnClickListener { GlanceSourceDialog.editNumber(ui, option, now.takeIf { it > 0 }) { set(it, step = false) } }
            }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(step("\u2212", R.string.studio_less, up = false), LayoutParams(context.dpOf(48f), context.dpOf(48f)))
            addView(step("+", R.string.studio_more, up = true), LayoutParams(context.dpOf(48f), context.dpOf(48f)).apply { marginStart = context.dpOf(6f) })
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        ExpressiveSlider.applyTo(bar)
        bar.contentDescription = ui.string(option.titleRes)
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser || drawing) return
                val next = stops[progress]
                if (next == now) return
                now = next
                performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
                read(animate = true)
                store()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
            // A number of the person's own stops being a stop once they have left it.
            override fun onStopTrackingTouch(seekBar: SeekBar) = place()
        })
        addView(bar, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        read(animate = false)
        place()
    }

    private fun step(sign: String, name: Int, up: Boolean): View = TextView(context).apply {
        text = sign
        contentDescription = "${ui.string(name)}, ${ui.string(option.titleRes)}"
        gravity = Gravity.CENTER
        ExpressiveType.TITLE_LARGE.applyTo(this, ExpressiveRole.ON_PRIMARY)
        includeFontPadding = false
        val shape = CookieDrawable(if (up) 8 else 4, ExpressiveRole.PRIMARY.of(context)).apply { amount = 1f }
        background = shape
        isClickable = true
        isFocusable = true
        setOnClickListener {
            val from = shape.turn
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = GlanceMotion.LONG
                interpolator = GlanceMotion.SPRING
                addUpdateListener { a -> shape.turn = from + (if (up) SPIN else -SPIN) * a.animatedValue as Float }
                start()
            }
            set(DialSteps.nudge(now, up, listed), step = true)
        }
        GlanceMotion.pressable(this, 0.86f)
    }

    private fun set(number: Int, step: Boolean) {
        if (number == now) return
        now = number
        if (step) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        read(animate = true)
        place()
        store()
    }

    private fun store() = onStore(if (now == option.number) null else now.toString())

    private fun place() {
        drawing = true
        stops = DialSteps.stops(listed, now)
        bar.max = stops.lastIndex
        bar.progress = stops.indexOf(now)
        drawing = false
    }

    private fun read(animate: Boolean) {
        words.text = if (now == option.number) ui.string(option.defaultRes) else GlanceSourceDialog.choiceText(ui, option, now.toString())
        bar.stateDescription = words.text
        if (!animate) return
        words.pivotX = 0f
        words.scaleX = 0.86f; words.scaleY = 0.86f
        words.animate().scaleX(1f).scaleY(1f).setDuration(GlanceMotion.MEDIUM).setInterpolator(GlanceMotion.SPRING).start()
    }

    private companion object {
        const val SPIN = (PI / 2).toFloat()
    }
}

/**
 * Text typed in place. The card squares off and gets a rim in the primary colour while it is typed in,
 * and what is typed is handed on once the typing rests for [rest] ms, on Done, and as the page closes.
 * A secret is handed on only then, never shown again, and replaced rather than edited.
 */
@SuppressLint("ViewConstructor")
internal class InlineField(ui: GlanceUi, option: GlanceOption, value: String?, private val rest: Long, private val onStore: (String?) -> Unit) : LinearLayout(ui.context) {

    private val secret = option.type == GlanceOption.Type.SECRET
    private val lines = option.type == GlanceOption.Type.LINES
    private val fill = GradientDrawable().apply { setColor(ExpressiveRole.SURFACE_BRIGHT.of(context)); cornerRadius = context.dpOf(28f).toFloat() }
    private val input = EditText(context)
    private val name = TextView(context)
    private var stored = value.orEmpty()
    private var saved = secret && value != null
    private val settled = Runnable { flush() }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = fill
        setPadding(context.dpOf(20f), context.dpOf(14f), context.dpOf(12f), context.dpOf(14f))
        val clear = ImageView(context)
        fun drawClear() {
            clear.visibility = if (saved || input.text.isNotEmpty()) VISIBLE else INVISIBLE
        }
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(name.apply {
                text = ui.string(option.titleRes)
                ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.PRIMARY)
            })
            addView(input.apply {
                background = null
                setPadding(0, context.dpOf(4f), 0, 0)
                ExpressiveType.BODY_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
                setHintTextColor(ExpressiveRole.ON_SURFACE_VARIANT.of(context))
                hint = if (saved) ui.string(R.string.studio_secret_saved) else if (option.defaultRes != 0) ui.string(option.defaultRes) else ui.string(R.string.glance_option_text_empty)
                contentDescription = ui.string(option.titleRes)
                when {
                    lines -> {
                        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        minLines = 3
                        gravity = Gravity.TOP
                    }
                    secret -> {
                        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                        // A password field takes a fixed-width face; the hint reads as every other one.
                        ExpressiveType.BODY_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
                    }
                    else -> {
                        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
                        setSingleLine()
                        imeOptions = EditorInfo.IME_ACTION_DONE
                    }
                }
                if (!secret) setText(stored)
                setOnEditorActionListener { _, action, _ ->
                    if (action != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
                    clearFocus()
                    context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(windowToken, 0)
                    true
                }
                setOnFocusChangeListener { _, focused ->
                    drawFocus(focused)
                    if (!focused) flush()
                }
                addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                    override fun afterTextChanged(s: android.text.Editable?) {
                        drawClear()
                        removeCallbacks(settled)
                        if (!secret) postDelayed(settled, rest)
                    }
                })
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(clear.apply {
            setImageDrawable(ui.drawable(R.drawable.ic_glance_close)?.mutate())
            imageTintList = ColorStateList.valueOf(ExpressiveRole.ON_SURFACE_VARIANT.of(context))
            contentDescription = "${ui.string(R.string.studio_clear)}, ${ui.string(option.titleRes)}"
            background = Surface(context, 0, context.dpOf(24f).toFloat()).drawable
            setPadding(context.dpOf(14f), context.dpOf(14f), context.dpOf(14f), context.dpOf(14f))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                input.setText("")
                if (saved) {
                    saved = false
                    input.hint = ui.string(option.defaultRes)
                    onStore(null)
                } else {
                    flush()
                }
                drawClear()
            }
        }, LayoutParams(context.dpOf(48f), context.dpOf(48f)))
        setOnClickListener { input.requestFocus(); context.getSystemService(InputMethodManager::class.java)?.showSoftInput(input, 0) }
        drawClear()
    }

    /** Hands on what is typed now, if it changed. */
    fun flush() {
        input.removeCallbacks(settled)
        val text = input.text.toString().trim()
        if (secret && text.isEmpty() || text == stored) return
        stored = text
        saved = secret
        onStore(text)
    }

    private fun drawFocus(focused: Boolean) {
        val from = fill.cornerRadius
        val to = context.dpOf(if (focused) 16f else 28f).toFloat()
        val ink = ExpressiveRole.PRIMARY.of(context)
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = GlanceMotion.MEDIUM
            interpolator = GlanceMotion.MOVE
            addUpdateListener {
                val t = it.animatedValue as Float
                fill.cornerRadius = from + (to - from) * t
                fill.setStroke(context.dpOf(2f), ink.withAlpha(((if (focused) t else 1f - t) * 255).toInt()))
            }
            start()
        }
    }
}

/** Something chosen elsewhere (apps, calendars, a widget): a pile of its pictures, its name, and what is chosen in words. */
@SuppressLint("ViewConstructor")
internal class PickCard(ui: GlanceUi, title: CharSequence) : LinearLayout(ui.context) {

    private val pile = LinearLayout(context)
    private val words = TextView(context)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = Surface(context, ExpressiveRole.SURFACE_BRIGHT.of(context), context.dpOf(28f).toFloat()).drawable
        minimumHeight = context.dpOf(84f)
        setPadding(context.dpOf(16f), context.dpOf(14f), context.dpOf(20f), context.dpOf(14f))
        isClickable = true
        isFocusable = true
        addView(pile)
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply {
                text = title
                ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.PRIMARY)
            })
            addView(words.apply {
                ExpressiveType.TITLE_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            })
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = context.dpOf(14f) })
        GlanceMotion.pressable(this, 0.97f)
    }

    /** [glyph]: the pictures are single-colour, on a shape; else they are app icons, as they are. */
    fun show(chosen: CharSequence, pictures: List<Drawable?>, glyph: Boolean, animate: Boolean) {
        words.text = chosen
        pile.removeAllViews()
        pictures.filterNotNull().take(PILE).forEachIndexed { index, picture ->
            val badge = FrameLayout(context).apply {
                background = CookieDrawable(LOBES, (if (glyph) ExpressiveRole.SECONDARY_CONTAINER else ExpressiveRole.SURFACE_CONTAINER_HIGHEST).of(context)).apply {
                    amount = 1f
                    rim(ExpressiveRole.SURFACE_BRIGHT.of(context), context.dpOf(2f).toFloat())
                }
                val size = context.dpOf(if (glyph) 24f else 34f)
                addView(ImageView(context).apply {
                    setImageDrawable(if (glyph) picture.mutate() else picture)
                    if (glyph) imageTintList = ColorStateList.valueOf(ExpressiveRole.ON_SECONDARY_CONTAINER.of(context))
                }, FrameLayout.LayoutParams(size, size, Gravity.CENTER))
            }
            pile.addView(badge, LayoutParams(context.dpOf(52f), context.dpOf(52f)).apply { if (index > 0) marginStart = -context.dpOf(18f) })
            if (animate) {
                badge.scaleX = 0f; badge.scaleY = 0f; badge.rotation = -90f
                badge.animate().scaleX(1f).scaleY(1f).rotation(0f).setStartDelay(index * 50L).setDuration(GlanceMotion.LONG).setInterpolator(GlanceMotion.SPRING).start()
            }
        }
    }

    private companion object {
        const val PILE = 4
        const val LOBES = 9
    }
}

/** A day as a calendar leaf with how far off it is; a new day flips over like a page. */
@SuppressLint("ViewConstructor")
internal class DayCard(private val ui: GlanceUi, title: CharSequence) : LinearLayout(ui.context) {

    private val leaf = LinearLayout(context)
    private val month = TextView(context)
    private val number = TextView(context)
    private val words = TextView(context)
    private val away = TextView(context)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = Surface(context, ExpressiveRole.SURFACE_BRIGHT.of(context), context.dpOf(28f).toFloat()).drawable
        setPadding(context.dpOf(16f), context.dpOf(16f), context.dpOf(20f), context.dpOf(16f))
        isClickable = true
        isFocusable = true
        addView(leaf.apply {
            orientation = VERTICAL
            clipToOutline = true
            background = GradientDrawable().apply { cornerRadius = context.dpOf(20f).toFloat(); setColor(ExpressiveRole.PRIMARY_CONTAINER.of(context)) }
            addView(month.apply {
                ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.ON_PRIMARY)
                gravity = Gravity.CENTER
                setPadding(0, context.dpOf(4f), 0, context.dpOf(4f))
                setBackgroundColor(ExpressiveRole.PRIMARY.of(context))
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(number.apply {
                ExpressiveType.HEADLINE_SMALL.applyTo(this, ExpressiveRole.ON_PRIMARY_CONTAINER)
                textSize = 34f
                includeFontPadding = false
                gravity = Gravity.CENTER
            }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        }, LayoutParams(context.dpOf(84f), context.dpOf(88f)))
        addView(LinearLayout(context).apply {
            orientation = VERTICAL
            addView(TextView(context).apply {
                text = title
                ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.PRIMARY)
            })
            addView(words.apply { ExpressiveType.TITLE_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE) })
            addView(away.apply { ExpressiveType.BODY_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE_VARIANT) })
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = context.dpOf(16f) })
        GlanceMotion.pressable(this, 0.97f)
    }

    fun show(day: LocalDate?, animate: Boolean) {
        fun fill() {
            val at = (day ?: LocalDate.now()).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            month.text = GlanceFormats.write("LLL", at)
            number.text = if (day == null) "?" else day.dayOfMonth.toString()
            words.text = if (day == null) ui.string(R.string.studio_day_none) else GlanceFormats.write("EEEE, d MMMM yyyy", at)
            away.visibility = if (day == null) GONE else VISIBLE
            if (day != null) away.text = android.text.format.DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), android.text.format.DateUtils.DAY_IN_MILLIS)
        }
        if (!animate) return fill()
        leaf.cameraDistance = resources.displayMetrics.density * 8_000
        leaf.animate().rotationX(90f).setDuration(GlanceMotion.SHORT).setInterpolator(GlanceMotion.MOVE).withEndAction {
            fill()
            leaf.rotationX = -90f
            leaf.animate().rotationX(0f).setDuration(GlanceMotion.LONG).setInterpolator(GlanceMotion.SPRING).start()
        }.start()
    }
}

/** The pictures beside choices that have one: the clock's faces, what a parcel or a trip travels in, the visualizers. */
internal object StudioArt {
    fun of(ui: GlanceUi, source: String, option: String, value: String?): Drawable? = when ("$source/$option") {
        "clock/face" -> CookieDrawable(value?.toIntOrNull()?.takeIf { it > 0 } ?: 12, 0).apply { amount = if (value == "0") 0f else 1f }
        "delivery/vehicle" -> ui.drawable(when (value) { "van" -> R.drawable.ic_scene_van; "rocket" -> R.drawable.ic_scene_rocket; else -> R.drawable.ic_scene_parcel })
        "travel/vehicle" -> ui.drawable(when (value) { "train" -> R.drawable.ic_scene_train; "car" -> R.drawable.ic_scene_car; else -> R.drawable.ic_when_airplane })
        "now_playing/visualizer" -> SoundGlyph(value ?: MusicVisualizer.BARS)
        "now_playing/cover", "resume/cover" -> CookieDrawable(12, 0).takeIf { value != null }
            ?: GradientDrawable().apply { setColor(-1); cornerRadius = ui.context.dpOf(8f).toFloat(); val size = ui.context.dpOf(28f); setSize(size, size) }
        else -> null
    }
}

/** A still of one visualizer style ([MusicVisualizer]). */
private class SoundGlyph(private val style: String) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }

    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        val left = bounds.left.toFloat()
        val top = bounds.top.toFloat()
        val round = MusicVisualizer.round(style)
        paint.strokeWidth = w * if (round) 0.07f else 0.1f
        paint.style = Paint.Style.FILL_AND_STROKE
        if (round) {
            val cx = left + w / 2
            val cy = top + h / 2
            paint.style = Paint.Style.STROKE
            when (style) {
                MusicVisualizer.BLOOM -> {
                    paint.style = Paint.Style.FILL
                    val path = android.graphics.Path()
                    my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.Cookie.path(path, cx, cy, min(w, h) * 0.48f, 6, 1.6f, 0f)
                    canvas.drawPath(path, paint)
                }
                MusicVisualizer.CIRCLE -> {
                    canvas.drawCircle(cx, cy, w * 0.42f, paint)
                    canvas.drawCircle(cx, cy, w * 0.24f, paint)
                }
                else -> for (i in 0 until SPOKES) canvas.save().let { saved ->
                    canvas.rotate(i * 360f / SPOKES, cx, cy)
                    canvas.drawLine(cx, cy - w * 0.26f, cx, cy - w * (0.26f + 0.18f * LEVELS[i % LEVELS.size]), paint)
                    canvas.restoreToCount(saved)
                }
            }
            return
        }
        val gap = w / LEVELS.size
        if (style == MusicVisualizer.OFF) {
            canvas.drawLine(left + w * 0.12f, top + h / 2, left + w * 0.88f, top + h / 2, paint)
            return
        }
        if (style == MusicVisualizer.WAVE) {
            var x = 0f
            while (x < w) {
                val y = { at: Float -> top + h / 2 + sin(at / w * 4 * PI.toFloat()) * h * 0.3f }
                canvas.drawLine(left + x, y(x), left + x + 1f, y(x + 1f), paint)
                x += 1f
            }
            return
        }
        for (i in LEVELS.indices) {
            val x = left + gap * (i + 0.5f)
            val level = LEVELS[i] * h * 0.8f
            when (style) {
                MusicVisualizer.MIRROR -> canvas.drawLine(x, top + h / 2 - level / 2, x, top + h / 2 + level / 2, paint)
                MusicVisualizer.DOTS, MusicVisualizer.SPECTRUM -> {
                    var y = 0f
                    while (y <= level) {
                        canvas.drawPoint(x, top + h * 0.9f - y, paint)
                        y += h * 0.2f
                    }
                }
                else -> canvas.drawLine(x, top + h * 0.9f, x, top + h * 0.9f - level, paint)
            }
        }
    }

    override fun getIntrinsicWidth() = SIZE
    override fun getIntrinsicHeight() = SIZE
    override fun setAlpha(alpha: Int) = Unit
    override fun setTintList(tint: ColorStateList?) {
        paint.color = tint?.defaultColor ?: return
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private companion object {
        const val SIZE = 96
        const val SPOKES = 12
        val LEVELS = floatArrayOf(0.45f, 0.9f, 0.6f, 1f, 0.5f)
    }
}
