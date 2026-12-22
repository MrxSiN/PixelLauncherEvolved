package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.content.Context
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveRole
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveType

/** The bar at the bottom of selection mode: the picked icons, how many apps are picked, Close, and what to do with them. */
internal class DrawerSelectBar(context: Context, private val strings: Resources) : LinearLayout(context) {

    private val ui = DrawerUi(context, strings)
    private val count = TextView(context)
    /** The count rolling out; the live region reads [count] alone. */
    private val was = TextView(context)
    private val actions = LinearLayout(context)
    private val top = LinearLayout(context)
    private var shown = 0
    private var leaving = false

    /** The picked icons; press and hold to drag them all. */
    val pile = DrawerSelectPile(context, ui.dp(32f), behind = false)

    init {
        orientation = VERTICAL
        background = GradientDrawable().apply {
            cornerRadius = ui.dp(28f).toFloat()
            setColor(ExpressiveRole.SURFACE_CONTAINER_HIGH.of(context))
        }
        elevation = ui.dp(6f).toFloat()
        setPadding(ui.dp(16f), ui.dp(8f), ui.dp(16f), ui.dp(12f))
        // Taps between the buttons stay with the bar, not the app behind it.
        isClickable = true

        ExpressiveType.TITLE_LARGE.applyTo(count, ExpressiveRole.ON_SURFACE)
        ExpressiveType.TITLE_LARGE.applyTo(was, ExpressiveRole.ON_SURFACE)
        count.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        was.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        was.alpha = 0f
        val rolling = FrameLayout(context).apply {
            addView(count)
            addView(was)
        }
        top.gravity = Gravity.CENTER_VERTICAL
        top.addView(pile, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        top.addView(rolling, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(top, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(actions)
        }, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ui.dp(8f) })
    }

    fun close(run: () -> Unit) {
        top.addView(ui.button(strings.getString(R.string.drawer_select_close), filled = false, run))
    }

    /** One action; [run] is told the button, to anchor a menu to. */
    fun action(label: Int, run: (View) -> Unit) {
        lateinit var button: View
        button = ui.button(strings.getString(label), filled = true) { run(button) }
        actions.addView(button, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = ui.dp(8f)
        })
    }

    /** Shows [selected] apps picked, [icons] the newest of them; with none, the actions cannot be used. */
    fun show(selected: Int, icons: List<Drawable>) {
        val before = shown
        shown = selected
        val roll = selected != before && count.isLaidOut && DrawerSelectMotion.animated
        if (roll) was.text = count.text
        count.text = strings.getQuantityString(R.plurals.drawer_select_count, selected, selected)
        if (roll) roll(up = selected > before)
        pile.show(icons)
        if (selected != before && pile.isLaidOut) DrawerSelectMotion.bounce(pile, from = 1.15f)
        for (i in 0 until actions.childCount) {
            val button = actions.getChildAt(i)
            button.isEnabled = selected > 0
            button.alpha = if (selected > 0) 1f else DISABLED
        }
    }

    /** As an odometer: the new count comes from below when growing, from above when shrinking. */
    private fun roll(up: Boolean) {
        val height = if (up) count.height.toFloat() else -count.height.toFloat()
        count.animate().cancel()
        was.animate().cancel()
        was.translationY = 0f
        was.alpha = 1f
        was.animate().translationY(-height).alpha(0f).setDuration(ROLL_MS).setInterpolator(DrawerSelectMotion.EMPHASIZED).start()
        count.translationY = height
        count.alpha = 0f
        count.animate().translationY(0f).alpha(1f).setDuration(ROLL_MS).setInterpolator(DrawerSelectMotion.EMPHASIZED).start()
    }

    /** Springs up from below, the count and the buttons following in turn. */
    fun enter() {
        if (!DrawerSelectMotion.animated) return
        translationY = ui.dp(160f).toFloat()
        scaleX = 0.92f
        scaleY = 0.92f
        DrawerSelectMotion.springHome(this)
        val following = (0 until top.childCount).map(top::getChildAt) + (0 until actions.childCount).map(actions::getChildAt)
        following.forEachIndexed { i, view ->
            view.translationY = ui.dp(28f).toFloat()
            DrawerSelectMotion.springHome(view, STAGGER_MS * (i + 1))
        }
    }

    /** Slides down and takes no more taps; [gone] once it is out of sight. */
    fun leave(animate: Boolean, gone: () -> Unit) {
        leaving = true
        animate().cancel()
        if (!animate || !isShown) return gone()
        animate().translationY((height + ui.dp(48f)).toFloat()).alpha(0f).setStartDelay(0).setDuration(LEAVE_MS)
            .setInterpolator(AccelerateInterpolator()).withEndAction(gone).start()
    }

    /** Back held part way: the bar gives a little; 0 puts it back. */
    fun follow(progress: Float) {
        if (progress == 0f) return DrawerSelectMotion.springHome(this)
        animate().cancel()
        translationY = ui.dp(32f) * progress
        scaleX = 1f - 0.06f * progress
        scaleY = scaleX
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean = leaving || super.onInterceptTouchEvent(event)

    override fun onTouchEvent(event: MotionEvent): Boolean = !leaving && super.onTouchEvent(event)

    private companion object {
        const val DISABLED = 0.38f
        const val ROLL_MS = 220L
        const val STAGGER_MS = 35L
        const val LEAVE_MS = 180L
    }
}
