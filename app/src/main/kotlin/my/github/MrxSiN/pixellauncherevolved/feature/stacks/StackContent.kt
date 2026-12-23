package my.github.MrxSiN.pixellauncherevolved.feature.stacks

import android.os.Handler
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.TextClock
import android.widget.TextView

import java.util.WeakHashMap

import my.github.MrxSiN.pixellauncherevolved.core.Logger

/**
 * Notices that a stacked widget's words changed, for Bring forward new content.
 *
 * Told of every update applied to a widget view; checks that view at most once a second, off the
 * frame path, by hashing its visible texts and content descriptions (clocks left out, as they
 * always change). The first check of a view is only its baseline. Main thread.
 */
internal class StackContent(
    private val main: Handler,
    private val logger: Logger,
    /** The item id a view is for, or 0. */
    private val idOf: (View) -> Int,
    private val onNew: (Int) -> Unit,
) {

    private var seen = WeakHashMap<View, Int>()
    private val pending = HashSet<View>()

    /** Every view is new after a bind: each starts from a baseline again. */
    fun forget() = seen.clear()

    fun changed(view: View) {
        if (!WidgetStacks.promote || WidgetStacks.anchors.isEmpty()) return
        val id = idOf(view)
        if (id <= 0 || WidgetStacks.graph.stackOf(id) == null || !pending.add(view)) return
        // Laid out at once, so a list starts loading what changed before it is read.
        main.post { runCatching { layOut(view) } }
        main.postDelayed({
            pending.remove(view)
            runCatching { check(view) }.onFailure { logger.warn("Widget stacks: a widget's content could not be read", it) }
        }, CHECK_MS)
    }

    private fun check(view: View) {
        if (!WidgetStacks.promote || !view.isAttachedToWindow) return
        val id = idOf(view)
        val stack = WidgetStacks.graph.stackOf(id) ?: return
        if (StackRules.QUIET in stack.rules[stack.indexOf(id)]) return
        layOut(view)
        val hash = hash(view, 1)
        val before = seen.put(view, hash)
        if (before != null && before != hash && stack.shownId != id) onNew(id)
    }

    /** A waiting widget sits in a page's overlay, which lays nothing out itself. */
    private fun layOut(view: View) {
        if (view.alpha != 0f || !view.isLayoutRequested || view.width == 0 || view.height == 0) return
        view.measure(
            View.MeasureSpec.makeMeasureSpec(view.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(view.height, View.MeasureSpec.EXACTLY),
        )
        view.layout(view.left, view.top, view.right, view.bottom)
    }

    private fun hash(view: View, from: Int): Int {
        if (view.visibility != View.VISIBLE || view is TextClock || view is Chronometer) return from
        var hash = from
        view.contentDescription?.let { hash = 31 * hash + it.toString().hashCode() }
        if (view is TextView) hash = 31 * hash + view.text.toString().hashCode()
        if (view is ViewGroup) for (i in 0 until view.childCount) hash = hash(view.getChildAt(i), hash)
        return hash
    }

    private companion object {
        const val CHECK_MS = 1_000L
    }
}
