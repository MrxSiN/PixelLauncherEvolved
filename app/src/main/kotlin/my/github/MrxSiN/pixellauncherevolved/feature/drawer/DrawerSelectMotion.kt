package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator

import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceMotion
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveRole

/** Selection mode's springs, flights and the pile of picked icons. */
internal object DrawerSelectMotion {

    val BOUNCY = GlanceMotion.Spring(0.6f, 800f)
    val EMPHASIZED = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
    const val FLY_MS = 340L

    val animated: Boolean get() = ValueAnimator.areAnimatorsEnabled()

    /** [view] springs from where it is to its own place and size. */
    fun springHome(view: View, delay: Long = 0L) {
        view.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f)
            .setStartDelay(delay).setInterpolator(BOUNCY).setDuration(BOUNCY.duration).start()
    }

    fun bounce(view: View, from: Float = 0.82f) {
        if (!animated) return
        view.animate().cancel()
        view.scaleX = from
        view.scaleY = from
        springHome(view)
    }

    /** A copy of its own, so its bounds can be set; the drawable itself where it cannot be copied. */
    fun Drawable.copy(): Drawable = constantState?.newDrawable() ?: this

    /**
     * A ghost of [icon] flies on an arc from [from] to [to] (screen coordinates) in [layer]'s
     * overlay, and is removed when it arrives or is cancelled.
     */
    fun fly(layer: ViewGroup, icon: Drawable, from: Rect, to: Rect, delay: Long = 0L, fade: Boolean = false) {
        if (!animated || from.isEmpty || to.isEmpty) return
        runCatching {
            val at = IntArray(2).also(layer::getLocationOnScreen)
            val ghost = View(layer.context)
            ghost.background = icon.copy()
            ghost.layout(from.left - at[0], from.top - at[1], from.right - at[0], from.bottom - at[1])
            val x = to.exactCenterX() - from.exactCenterX()
            val y = to.exactCenterY() - from.exactCenterY()
            val arc = Path().apply { quadTo(x * 0.15f, minOf(0f, y) - from.height(), x, y) }
            val scale = to.width().toFloat() / from.width()
            layer.overlay.add(ghost)
            AnimatorSet().apply {
                playTogether(
                    ObjectAnimator.ofFloat(ghost, View.TRANSLATION_X, View.TRANSLATION_Y, arc),
                    ObjectAnimator.ofFloat(ghost, View.SCALE_X, scale),
                    ObjectAnimator.ofFloat(ghost, View.SCALE_Y, scale),
                    ObjectAnimator.ofFloat(ghost, View.ALPHA, 1f, if (fade) 0.2f else 1f),
                )
                duration = FLY_MS
                startDelay = delay
                interpolator = EMPHASIZED
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) = layer.overlay.remove(ghost)
                })
                start()
            }
        }
    }
}

/**
 * The picked apps' icons as a pile, newest on top: a row of overlapping, tilted icons in the bar,
 * or, [behind] a dragged icon, a fan peeking out from under it with a count badge.
 */
internal class DrawerSelectPile(context: Context, private val size: Int, private val behind: Boolean) : View(context) {

    private var icons: List<Drawable> = emptyList()
    private var badge = ""
    private val step = size * 3 / 8
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ExpressiveRole.PRIMARY.of(context) }
    private val number = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ExpressiveRole.ON_PRIMARY.of(context)
        textAlign = Paint.Align.CENTER
        textSize = size * 0.2f
        isFakeBoldText = true
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Behind a drag, the side of the square the fan is drawn in. */
    val side: Int = size * 2

    fun show(icons: List<Drawable>, count: Int = 0) {
        this.icons = icons.map { with(DrawerSelectMotion) { it.copy() } }
        badge = if (count > 1) count.toString() else ""
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (behind) return setMeasuredDimension(side, side)
        setMeasuredDimension(if (icons.isEmpty()) 0 else size + step * (icons.size - 1) + size / 4, size * 5 / 4)
    }

    override fun onDraw(canvas: Canvas) {
        val half = size / 2
        for (i in icons.indices) {
            val saved = canvas.save()
            if (behind) {
                val depth = (icons.size - i).toFloat()
                canvas.translate(width / 2f + depth * size * 0.11f, height / 2f - depth * size * 0.04f)
                canvas.rotate(depth * FAN_DEGREES)
            } else {
                canvas.translate(size / 8f + half + i * step, height / 2f)
                canvas.rotate((i - (icons.size - 1) / 2f) * TILT_DEGREES)
            }
            icons[i].setBounds(-half, -half, half, half)
            icons[i].draw(canvas)
            canvas.restoreToCount(saved)
        }
        if (badge.isEmpty()) return
        val x = width / 2f + size * 0.5f
        val y = height / 2f - size * 0.5f
        canvas.drawCircle(x, y, size * 0.17f, disc)
        canvas.drawText(badge, x, y - (number.ascent() + number.descent()) / 2f, number)
    }

    private companion object {
        const val FAN_DEGREES = 9f
        const val TILT_DEGREES = 7f
    }
}
