package my.github.MrxSiN.pixellauncherevolved.feature.wallpaper

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Path
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

import my.github.MrxSiN.pixellauncherevolved.core.ExpressiveMotion
import my.github.MrxSiN.pixellauncherevolved.feature.settings.dpOf

/**
 * One phone screen: a rounded frame whose new content can be revealed by a
 * scalloped shape that grows from the middle and straightens into the frame.
 */
internal class PhoneFrame(context: Context) : FrameLayout(context) {

    var corner = context.dpOf(28f).toFloat()
        set(value) {
            if (field == value) return
            field = value
            invalidateOutline()
        }

    private var revealing: View? = null
    private var reveal = 0f
    private var animator: ValueAnimator? = null
    private val shape = Path()

    init {
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, corner)
        }
    }

    fun show(content: View, animate: Boolean) {
        animator?.cancel()
        content.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        val still = !animate || childCount == 0 || !ValueAnimator.areAnimatorsEnabled()
        if (still) removeAllViews()
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        if (still) return
        revealing = content
        reveal = 0f
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = REVEAL_MILLIS
            interpolator = ExpressiveMotion.EMPHASIZED_DECELERATE
            addUpdateListener {
                reveal = it.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    revealing = null
                    while (childCount > 1) removeViewAt(0)
                    invalidate()
                }
            })
            start()
        }
    }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (child !== revealing) return super.drawChild(canvas, child, drawingTime)
        cookie(reveal)
        val saved = canvas.save()
        canvas.clipPath(shape)
        val more = super.drawChild(canvas, child, drawingTime)
        canvas.restoreToCount(saved)
        return more
    }

    /** A cookie of [LOBES] scallops at [t] = 0.. growing, turning into the frame's own rectangle by [t] = 1. */
    private fun cookie(t: Float) {
        val halfWidth = width / 2f
        val halfHeight = height / 2f
        val radius = hypot(halfWidth, halfHeight) * t * 1.1f
        val morph = ((t - MORPH_FROM) / (1f - MORPH_FROM)).coerceIn(0f, 1f)
        shape.reset()
        for (step in 0..POINTS) {
            val angle = 2.0 * Math.PI * step / POINTS
            val x = cos(angle).toFloat()
            val y = sin(angle).toFloat()
            val scalloped = radius * (1f + SCALLOP * cos(LOBES * angle + t * Math.PI).toFloat())
            // A superellipse, which is the frame's rounded rectangle near enough; the outline trims the rest.
            val edge = ((abs(x) / halfWidth).pow(EDGE_POWER) + (abs(y) / halfHeight).pow(EDGE_POWER)).pow(-1f / EDGE_POWER)
            val at = scalloped + (edge * 1.1f - scalloped) * morph
            if (step == 0) shape.moveTo(halfWidth + x * at, halfHeight + y * at) else shape.lineTo(halfWidth + x * at, halfHeight + y * at)
        }
        shape.close()
    }

    private companion object {
        const val REVEAL_MILLIS = 650L
        const val MORPH_FROM = 0.45f
        const val LOBES = 10
        const val SCALLOP = 0.08f
        const val POINTS = 120
        const val EDGE_POWER = 8f
    }
}

/**
 * Phone screens side by side, the chosen one in the middle and full size, the
 * others smaller, rounder and faded. Dragged or flung, it snaps on a spring.
 *
 * @param aspect a screen's width over its height.
 */
@SuppressLint("ViewConstructor")
internal class PhoneCarousel(context: Context, private val aspect: Float, private val onSelect: (Int) -> Unit) : ViewGroup(context) {

    var selected = 0
        private set

    private var position = 0f
    private var animator: ValueAnimator? = null
    private var cardWidth = 0
    private var cardHeight = 0
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var startAt = 0f
    private var dragging = false
    private var velocity: VelocityTracker? = null

    private val direction get() = if (layoutDirection == LAYOUT_DIRECTION_RTL) -1f else 1f
    private val step get() = cardWidth * STEP + context.dpOf(8f)

    init {
        clipChildren = false
        accessibilityDelegate = object : AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                if (selected < childCount - 1) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
                if (selected > 0) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
                info.isScrollable = childCount > 1
            }

            override fun performAccessibilityAction(host: View, action: Int, args: android.os.Bundle?): Boolean = when (action) {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> select(selected + 1)
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> select(selected - 1)
                else -> super.performAccessibilityAction(host, action, args)
            }
        }
    }

    fun setCards(cards: List<PhoneFrame>, at: Int) {
        animator?.cancel()
        removeAllViews()
        cards.forEachIndexed { index, card ->
            card.isClickable = true
            card.isFocusable = true
            card.setOnClickListener { select(index) }
            addView(card)
        }
        selected = at.coerceIn(0, (cards.size - 1).coerceAtLeast(0))
        position = selected.toFloat()
        cards.getOrNull(selected)?.isSelected = true
    }

    fun card(index: Int): PhoneFrame? = getChildAt(index) as? PhoneFrame

    /** Brings the screen at [index] to the middle. Answers whether there is one. */
    fun select(index: Int): Boolean {
        if (index !in 0 until childCount) return false
        settle(index)
        return true
    }

    private fun settle(index: Int) {
        animator?.cancel()
        choose(index)
        if (!ValueAnimator.areAnimatorsEnabled()) {
            position = index.toFloat()
            place()
            return
        }
        animator = ValueAnimator.ofFloat(position, index.toFloat()).apply {
            duration = SETTLE_MILLIS
            interpolator = ExpressiveMotion.spatialSpring(SETTLE_MILLIS)
            addUpdateListener {
                position = it.animatedValue as Float
                place()
            }
            start()
        }
    }

    private fun choose(index: Int) {
        if (index == selected) return
        card(selected)?.isSelected = false
        selected = index
        card(index)?.isSelected = true
        performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
        onSelect(index)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        cardHeight = height
        cardWidth = (height * aspect).roundToInt()
        if (cardWidth > width * WIDEST) {
            cardWidth = (width * WIDEST).roundToInt()
            cardHeight = (cardWidth / aspect).roundToInt()
        }
        for (index in 0 until childCount) {
            getChildAt(index).measure(
                MeasureSpec.makeMeasureSpec(cardWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(cardHeight, MeasureSpec.EXACTLY),
            )
        }
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val left = (r - l - cardWidth) / 2
        val top = (b - t - cardHeight) / 2
        for (index in 0 until childCount) getChildAt(index).layout(left, top, left + cardWidth, top + cardHeight)
        place()
    }

    private fun place() {
        for (index in 0 until childCount) {
            val card = getChildAt(index) as PhoneFrame
            val offset = index - position
            val away = abs(offset).coerceAtMost(1f)
            card.translationX = offset * step * direction
            card.scaleX = 1f - SHRINK * away
            card.scaleY = 1f - SHRINK * away
            card.alpha = 1f - FADE * away
            card.corner = context.dpOf(28f) + context.dpOf(20f) * away
        }
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> begin(event)
            MotionEvent.ACTION_MOVE -> startDrag(event)
        }
        return dragging
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        velocity?.addMovement(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> begin(event)
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) startDrag(event)
                if (dragging) {
                    var at = startAt - (event.x - downX) * direction / step
                    // Pulled past either end, it follows at a third.
                    val last = (childCount - 1).toFloat()
                    if (at < 0f) at /= 3f
                    if (at > last) at = last + (at - last) / 3f
                    position = at
                    place()
                    choose(at.roundToInt().coerceIn(0, (childCount - 1).coerceAtLeast(0)))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val tracker = velocity
                tracker?.computeCurrentVelocity(1000)
                val fling = if (event.actionMasked == MotionEvent.ACTION_UP) tracker?.xVelocity ?: 0f else 0f
                tracker?.recycle()
                velocity = null
                if (dragging) {
                    dragging = false
                    val ahead = position - fling * direction / step * FLING_SECONDS
                    settle(ahead.roundToInt().coerceIn(0, (childCount - 1).coerceAtLeast(0)))
                }
            }
        }
        return childCount > 0
    }

    private fun begin(event: MotionEvent) {
        downX = event.x
        downY = event.y
        startAt = position
        dragging = false
        velocity?.recycle()
        velocity = VelocityTracker.obtain().apply { addMovement(event) }
    }

    private fun startDrag(event: MotionEvent) {
        val across = event.x - downX
        if (abs(across) <= slop || abs(across) <= abs(event.y - downY)) return
        animator?.cancel()
        dragging = true
        downX = event.x
        startAt = position
        // The page's scroll view must not take the drag once it is across.
        parent?.requestDisallowInterceptTouchEvent(true)
    }

    private companion object {
        const val STEP = 0.9f
        const val WIDEST = 0.64f
        const val SHRINK = 0.14f
        const val FADE = 0.35f
        const val SETTLE_MILLIS = 500L
        const val FLING_SECONDS = 0.15f
    }
}
