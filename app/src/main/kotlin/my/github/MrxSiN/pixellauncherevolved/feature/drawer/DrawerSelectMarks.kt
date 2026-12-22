package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.content.ComponentName
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.os.UserHandle
import android.view.View

import my.github.MrxSiN.pixellauncherevolved.feature.apps.AppIconCheckmark

/** A picked app: the drawer's entry, a copy of its icon and that icon's size, and when it was picked. */
internal class DrawerPick(val app: Any, val user: UserHandle, val component: ComponentName, val icon: Drawable?, val size: Int, val order: Int)

/**
 * What drawer icons draw while apps are selected, and while the selection arrives or leaves: the
 * ring wave out from the first pick, a pick's squish and disc, and picked icons resting smaller.
 *
 * All of it is computed from the frame's time inside each icon's own draw and applied to its
 * canvas, so no view carries any state: a recycled or rebound icon cannot keep a wrong size. Only
 * an icon that is still moving asks for another frame. Main thread; drawing allocates nothing.
 *
 * @param bar the selection bar; marks are drawn only while its window is up.
 */
internal class DrawerSelectMarks(private val checkmark: AppIconCheckmark, val bar: View, originView: View) {

    val apps = AppSelection<UserHandle, ComponentName, DrawerPick>()

    private val animated = DrawerSelectMotion.animated
    private val enteredAt = SystemClock.uptimeMillis()
    private var leftAt = 0L
    private var vanishedAt = 0L
    private var picks = 0
    private val changed = HashMap<UserHandle, HashMap<ComponentName, Long>>()
    private val spot = IntArray(2)
    private val originX: Int
    private val originY: Int
    private val span = originView.resources.displayMetrics.heightPixels * SPAN

    // The draw in hand, from [before] to [after].
    private var mark = 0f
    private var disc = 0f

    init {
        originView.getLocationOnScreen(spot)
        originX = spot[0] + originView.width / 2
        originY = spot[1] + originView.height / 2
    }

    /** Picks or drops an app, and starts its change. */
    fun toggle(app: Any, user: UserHandle, component: ComponentName, icon: Drawable?, size: Int): Boolean {
        if (animated) changed.getOrPut(user) { HashMap() }[component] = SystemClock.uptimeMillis()
        return apps.toggle(user, component, DrawerPick(app, user, component, icon, size, picks++))
    }

    /** The picks, in the order picked. */
    fun picked(): List<DrawerPick> = apps.items().sortedBy { it.order }

    /** The marks leave in a reverse wave and picked icons spring back. */
    fun leave() {
        leftAt = SystemClock.uptimeMillis()
    }

    /** Picked icons shrink away. */
    fun vanish() {
        if (animated) vanishedAt = SystemClock.uptimeMillis()
    }

    /** Before the icon draws: scales its canvas. Returns what to restore to, for [after]. */
    fun before(view: View, canvas: Canvas, icon: Rect, user: UserHandle, component: ComponentName): Int {
        val now = view.drawingTime
        val picked = apps.contains(user, component)
        var moving = false

        mark = 1f
        disc = if (picked) 1f else 0f
        var squish = 0f
        var full = 0f
        var gone = 0f
        if (animated) {
            // Where the icon is matters only while a wave is crossing the screen.
            var delay = 0L
            if (leftAt != 0L || now - enteredAt < WAVE_MS + SPRING.duration) {
                view.getLocationOnScreen(spot)
                delay = waveDelay((spot[0] + view.width / 2 - originX).toFloat(), (spot[1] + view.height / 2 - originY).toFloat(), span, WAVE_MS)
            }
            val entered = now - enteredAt - delay
            if (entered < SPRING.duration) {
                mark = spring(entered)
                moving = true
            }
            val since = changed[user]?.get(component)
            if (since != null) {
                val after = now - since
                if (after < SPRING.duration) {
                    disc = if (picked) spring(after) else 1f - share(after, UNPICK_MS)
                    if (after < SQUISH_MS) squish = SQUISH * Math.sin(Math.PI * share(after, SQUISH_MS)).toFloat()
                    moving = true
                }
            }
            if (leftAt != 0L) {
                val left = now - leftAt - (WAVE_MS - delay) / 3
                mark *= 1f - share(left, OUT_MS)
                full = spring(left)
                if (left < SPRING.duration) moving = true
            }
            if (vanishedAt != 0L && picked) {
                gone = share(now - vanishedAt, VANISH_MS)
                mark *= 1f - gone
                if (gone < 1f) moving = true
            }
        } else if (leftAt != 0L) {
            mark = 0f
            full = 1f
        }

        // The resting size follows the disc; leaving brings it back to full.
        var scale = 1f - (1f - REST) * disc - squish
        scale += (1f - scale) * full
        scale *= 1f - gone

        if (moving) view.postInvalidateOnAnimation()
        val saved = canvas.save()
        if (scale != 1f) canvas.scale(scale, scale, icon.exactCenterX(), icon.exactCenterY())
        return saved
    }

    /** After the icon drew: its mark, and the canvas as it was. */
    fun after(canvas: Canvas, icon: Rect, saved: Int) {
        checkmark.draw(canvas, icon, disc, mark)
        canvas.restoreToCount(saved)
    }

    private fun share(passed: Long, of: Long): Float = (passed.toFloat() / of).coerceIn(0f, 1f)

    private fun spring(passed: Long): Float =
        if (passed <= 0L) 0f else if (passed >= SPRING.duration) 1f else SPRING.getInterpolation(passed.toFloat() / SPRING.duration)

    companion object {
        private val SPRING = DrawerSelectMotion.BOUNCY
        private const val WAVE_MS = 220L
        private const val SPAN = 0.6f
        private const val SQUISH_MS = 160L
        private const val SQUISH = 0.12f
        private const val UNPICK_MS = 150L
        private const val OUT_MS = 140L
        private const val REST = 0.9f
        const val VANISH_MS = 200L

        /** Long enough for every icon to be back as it was, after [leave]. */
        val EXIT_MS = WAVE_MS / 3 + SPRING.duration + 50
    }
}
