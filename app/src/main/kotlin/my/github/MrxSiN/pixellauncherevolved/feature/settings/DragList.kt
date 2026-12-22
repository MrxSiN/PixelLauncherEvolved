package my.github.MrxSiN.pixellauncherevolved.feature.settings

import android.annotation.SuppressLint
import android.content.Context
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Rows to put in order by dragging. Each row's view tagged [HANDLE] starts a drag: the row lifts
 * and follows the finger, the rows it passes slide out of its way with a tick, and letting go drops
 * it into the gap. [onMove] hears each finished move (from, to). TalkBack offers Move up and Move
 * down on every row instead.
 *
 * With [canMerge], a row held over the middle of another row that it may merge into stops pushing
 * that row aside and lifts it instead; letting go there is [onMerge] (from, target) rather than a
 * move, and the list is left as it was for the caller to draw again.
 */
@SuppressLint("ViewConstructor")
internal class DragList(
    context: Context,
    rows: List<View>,
    private val upLabel: CharSequence,
    private val downLabel: CharSequence,
    private val canMerge: ((from: Int, target: Int) -> Boolean)? = null,
    private val onMerge: ((from: Int, target: Int) -> Unit)? = null,
    private val onMove: (from: Int, to: Int) -> Unit,
) : LinearLayout(context) {

    private val items = rows.toMutableList()
    private val gap = context.dpOf(4f)
    private var dragging: View? = null
    private var from = -1
    private var to = -1
    private var merging = -1
    private var downY = 0f
    private val upAction = AccessibilityNodeInfo.AccessibilityAction(View.generateViewId(), upLabel)
    private val downAction = AccessibilityNodeInfo.AccessibilityAction(View.generateViewId(), downLabel)

    init {
        orientation = VERTICAL
        val side = context.dpOf(16f)
        setPadding(side, 0, side, 0)
        clipChildren = false
        clipToPadding = false
        for (row in items) prepare(row)
        lay()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun prepare(row: View) {
        row.findViewWithTag<View>(HANDLE)?.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> begin(row, event.rawY)
                MotionEvent.ACTION_MOVE -> move(event.rawY)
                MotionEvent.ACTION_UP -> drop()
                // A gesture the system took away drops the row where it is and merges nothing.
                MotionEvent.ACTION_CANCEL -> drop(merge = false)
            }
            true
        }
        row.accessibilityDelegate = object : AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                val at = items.indexOf(host)
                if (at > 0) info.addAction(upAction)
                if (at in 0 until items.lastIndex) info.addAction(downAction)
            }

            override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
                val at = items.indexOf(host)
                val target = when (action) {
                    upAction.id -> at - 1
                    downAction.id -> at + 1
                    else -> return super.performAccessibilityAction(host, action, args)
                }
                if (at < 0 || target !in items.indices) return false
                commit(at, target)
                host.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED)
                return true
            }
        }
    }

    private fun lay() {
        removeAllViews()
        items.forEachIndexed { index, row ->
            row.translationY = 0f
            addView(row, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { if (index > 0) topMargin = gap })
        }
    }

    private fun begin(row: View, y: Float) {
        if (dragging != null) return
        dragging = row
        from = items.indexOf(row)
        to = from
        downY = y
        parent?.requestDisallowInterceptTouchEvent(true)
        row.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        row.animate().translationZ(context.dpOf(8f).toFloat()).scaleX(1.03f).scaleY(1.03f).setDuration(GlanceMotion.SHORT).setInterpolator(GlanceMotion.MOVE).start()
    }

    private fun move(y: Float) {
        val row = dragging ?: return
        val slot = (row.height + gap).toFloat().takeIf { it > 0f } ?: return
        val dy = (y - downY).coerceIn(-from * slot, (items.lastIndex - from) * slot)
        row.translationY = dy
        val offset = dy / slot
        val over = (from + offset.roundToInt()).coerceIn(0, items.lastIndex)
        // Over the middle of a row that can be merged into: that row stays where it is, as the
        // slot the held row has not passed yet.
        val target = if (over != from && abs(offset - (over - from)) <= MERGE_BAND && canMerge?.invoke(from, over) == true) over else -1
        highlight(target)
        val next = if (target < 0) over else if (over > from) over - 1 else over + 1
        if (next == to) return
        to = next
        row.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        items.forEachIndexed { index, other ->
            if (other === row) return@forEachIndexed
            val shift = when {
                from < to && index in from + 1..to -> -slot
                from > to && index in to until from -> slot
                else -> 0f
            }
            other.animate().translationY(shift).setDuration(GlanceMotion.MEDIUM).setInterpolator(GlanceMotion.MOVE).start()
        }
    }

    /** Lifts the row [target] is held over, and settles the one it was held over before. */
    private fun highlight(target: Int) {
        if (target == merging) return
        items.getOrNull(merging)?.animate()?.scaleX(1f)?.scaleY(1f)?.translationZ(0f)?.setDuration(GlanceMotion.SHORT)?.start()
        merging = target
        items.getOrNull(target)?.let { row ->
            row.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            row.animate().scaleX(MERGE_SCALE).scaleY(MERGE_SCALE).translationZ(context.dpOf(4f).toFloat()).setDuration(GlanceMotion.SHORT).start()
        }
    }

    private fun drop(merge: Boolean = true) {
        val row = dragging ?: return
        if (!merge) highlight(-1)
        val slot = (row.height + gap).toFloat()
        val start = from
        val end = to
        val mergeTarget = merging
        merging = -1
        row.animate().translationY((end - start) * slot).translationZ(0f).scaleX(1f).scaleY(1f)
            .setDuration(GlanceMotion.MEDIUM).setInterpolator(GlanceMotion.SPRING)
            .withEndAction {
                dragging = null
                if (mergeTarget >= 0) {
                    for (other in items) {
                        other.animate().cancel()
                        other.scaleX = 1f
                        other.scaleY = 1f
                        other.translationZ = 0f
                    }
                    lay()
                    onMerge?.invoke(start, mergeTarget)
                } else if (start != end) commit(start, end) else lay()
            }.start()
        row.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY_RELEASE)
    }

    private fun commit(start: Int, end: Int) {
        items.add(end, items.removeAt(start))
        for (row in items) row.animate().cancel()
        lay()
        onMove(start, end)
    }

    companion object {
        /** How near the middle of a row, in rows, a held row is to merge into it. */
        private const val MERGE_BAND = 0.25f
        private const val MERGE_SCALE = 1.04f

        /** The tag of the view inside a row that starts a drag. */
        const val HANDLE = "drag_handle"
    }
}
