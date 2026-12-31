package my.github.MrxSiN.pixellauncherevolved.feature.settings

import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.TextView

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceItem
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOption
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlancePreview
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceSource
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.MusicVisualizer

/**
 * One card or extra over the home wallpaper, as the home screen will show it, at the top of its
 * customization page ([GlanceStudio]). It shows what the source has now ("Live"), or an example made
 * from the same options ("Example"), and follows each change: the old look leaves, the new one springs
 * in, and the wallpaper drifts a little behind it. A tap plays the card's entrance again.
 */
internal class GlanceStage(private val ui: GlanceUi, private val source: GlanceSource, private val isOn: () -> Boolean) : FrameLayout(ui.context) {

    private val pages = GlancePages(ui)
    private val backdrop = GlancePages.Backdrop(context)
    private val holder = FrameLayout(context)
    private val badge = TextView(context)
    private val fill = GradientDrawable().apply { cornerRadius = context.dpOf(12f).toFloat() }
    private var shown: GlanceItem? = null
    private var drifting: ValueAnimator? = null

    /** The option last changed: an example that shows it stands in for content that does not. */
    private var editing: String? = null

    /** When the person last changed something: what the source answers right after it animates in. */
    private var touchedAt = 0L

    private val follow = Runnable { update(animate = SystemClock.uptimeMillis() - touchedAt < ANSWER_MS) }

    init {
        background = backdrop
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, context.dpOf(36f).toFloat())
        }
        clipToOutline = true
        addView(holder, LayoutParams(LayoutParams.MATCH_PARENT, pages.height).apply {
            marginStart = context.dpOf(24f); marginEnd = context.dpOf(24f)
            topMargin = context.dpOf(48f); bottomMargin = context.dpOf(28f)
        })
        addView(badge.apply {
            ExpressiveType.LABEL_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
            setTextColor(Color.WHITE)
            background = fill
            setPadding(context.dpOf(12f), context.dpOf(4f), context.dpOf(12f), context.dpOf(4f))
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
            topMargin = context.dpOf(16f); marginEnd = context.dpOf(16f)
        })
        isClickable = true
        setOnClickListener { render(shown, GlancePreview.of(source, editing), animate = true) }
        GlanceMotion.pressable(this, 0.98f)
        update(animate = false)
    }

    /** A page's own buttons are for the home screen: every touch here is the stage's. */
    override fun onInterceptTouchEvent(event: android.view.MotionEvent): Boolean = true

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        GlancePreview.listen(follow)
    }

    override fun onDetachedFromWindow() {
        GlancePreview.unlisten(follow)
        for (delay in ANSWERS) removeCallbacks(follow)
        drifting?.cancel()
        super.onDetachedFromWindow()
    }

    /** An option was stored: shows it now, and again as a running source answers from its own thread. */
    fun touched(option: GlanceOption? = null) {
        editing = option?.name
        touchedAt = SystemClock.uptimeMillis()
        update(animate = true)
        for (delay in ANSWERS) postDelayed(follow, delay)
    }

    private fun update(animate: Boolean) {
        val on = isOn()
        val look = GlancePreview.of(source, editing)
        badge.text = ui.string(if (!on) R.string.studio_badge_off else if (look?.real == true) R.string.studio_badge_live else R.string.studio_badge_example)
        fill.setColor(BADGE)
        holder.animate().alpha(if (on) 1f else OFF_ALPHA).setDuration(GlanceMotion.MEDIUM).start()
        val item = look?.item
        if (item == shown && holder.childCount > 0) return
        // Text that ticks by itself (watts, minutes) is swapped in place; anything the person did is played.
        val before = shown
        shown = item
        render(before, look, animate)
    }

    private fun render(before: GlanceItem?, look: GlancePreview.Look?, animate: Boolean) {
        val item = look?.item
        val view = runCatching {
            when {
                look == null -> pages.template(ui.string(source.titleRes), emptyList())
                look.target != null -> pages.card(look.target, holder).also { MusicVisualizer.fill(it, demo = !look.real) }
                else -> pages.extra(look.item)
            }
        }.onFailure { ui.logger.warn("The customization preview could not draw ${source.id}", it) }.getOrNull() ?: return
        contentDescription = ui.string(R.string.studio_stage, listOfNotNull(item?.title, item?.subtitle).joinToString(", "))
        val old = (0 until holder.childCount).map(holder::getChildAt)
        holder.addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        if (!animate || before == null) {
            old.forEach(holder::removeView)
            return
        }
        val rise = context.dpOf(14f).toFloat()
        for (gone in old) gone.animate().alpha(0f).translationY(-rise).scaleX(0.94f).scaleY(0.94f).setDuration(GlanceMotion.SHORT)
            .setInterpolator(GlanceMotion.MOVE).withEndAction { holder.removeView(gone) }.start()
        view.alpha = 0f; view.translationY = rise; view.scaleX = 0.94f; view.scaleY = 0.94f
        view.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setStartDelay(GlanceMotion.SHORT / 3)
            .setDuration(GlanceMotion.LONG).setInterpolator(GlanceMotion.SPRING).start()
        drifting?.cancel()
        drifting = ValueAnimator.ofFloat(backdrop.drift, if (backdrop.drift < DRIFT / 2) DRIFT else 0f).apply {
            duration = DRIFT_MS
            interpolator = GlanceMotion.ENTER
            addUpdateListener { backdrop.drift = it.animatedValue as Float }
            start()
        }
    }

    private companion object {
        const val BADGE = 0x59000000
        const val OFF_ALPHA = 0.5f
        const val DRIFT = 0.08f
        const val DRIFT_MS = 900L

        /** How long after a change a source's answer still belongs to it, and when to look for one. */
        const val ANSWER_MS = 1_500L
        val ANSWERS = longArrayOf(80L, 350L, 1_000L)
    }
}
