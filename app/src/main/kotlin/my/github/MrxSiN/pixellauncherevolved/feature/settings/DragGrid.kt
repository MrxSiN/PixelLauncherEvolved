package my.github.MrxSiN.pixellauncherevolved.feature.settings

import android.annotation.SuppressLint
import android.content.Context
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Tiles two to a row, put in order by dragging: touch and hold a tile and it lifts and follows the
 * finger, the others slide into the places they would take, and letting go drops it there.
 * [onMove] hears each finished move (from, to). TalkBack offers Move up and Move down on each tile.
 * Every cell is as tall as the tallest tile, so a tile can land in any cell.
 */
@SuppressLint("ViewConstructor")
internal class DragGrid(
    context: Context,
    tiles: List<View>,
    upLabel: CharSequence,
    downLabel: CharSequence,
    private val onMove: (from: Int, to: Int) -> Unit,
) : ViewGroup(context) {

    private val items = tiles.toMutableList()
    private val gap = context.dpOf(8f)
    private var cellWidth = 0
    private var cellHeight = 0
    private var dragging: View? = null
    private var lifted = false
    private var from = -1
    private var to = -1
    private var downX = 0f
    private var downY = 0f
    private val upAction = AccessibilityNodeInfo.AccessibilityAction(View.generateViewId(), upLabel)
    private val downAction = AccessibilityNodeInfo.AccessibilityAction(View.generateViewId(), downLabel)

    init {
        clipChildren = false
        clipToPadding = false
        for (tile in items) prepare(tile)
    }

    private fun prepare(tile: View) {
        addView(tile)
        tile.isLongClickable = true
        tile.setOnLongClickListener {
            begin(tile)
            true
        }
        tile.accessibilityDelegate = object : AccessibilityDelegate() {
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
                host.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED)
                return true
            }
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        cellWidth = ((width - paddingLeft - paddingRight - gap) / 2).coerceAtLeast(0)
        val loose = MeasureSpec.makeMeasureSpec(cellWidth, MeasureSpec.EXACTLY)
        cellHeight = 0
        for (tile in items) {
            tile.measure(loose, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            cellHeight = maxOf(cellHeight, tile.measuredHeight)
        }
        val exact = MeasureSpec.makeMeasureSpec(cellHeight, MeasureSpec.EXACTLY)
        for (tile in items) tile.measure(loose, exact)
        val rows = (items.size + 1) / 2
        setMeasuredDimension(width, paddingTop + paddingBottom + if (rows == 0) 0 else rows * cellHeight + (rows - 1) * gap)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        items.forEachIndexed { index, tile ->
            val x = cellX(index)
            val y = cellY(index)
            tile.layout(x, y, x + cellWidth, y + cellHeight)
        }
    }

    private fun cellX(index: Int): Int {
        val column = if (layoutDirection == LAYOUT_DIRECTION_RTL) 1 - index % 2 else index % 2
        return paddingLeft + column * (cellWidth + gap)
    }

    private fun cellY(index: Int): Int = paddingTop + index / 2 * (cellHeight + gap)

    private var lastX = 0f
    private var lastY = 0f

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        // Kept for the long press, which arrives with no event of its own.
        lastX = event.rawX
        lastY = event.rawY
        return super.dispatchTouchEvent(event)
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean = dragging != null

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (dragging == null) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> move(event.rawX, event.rawY)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> drop()
        }
        return true
    }

    private fun begin(tile: View) {
        if (dragging != null || items.size < 2) return
        dragging = tile
        from = items.indexOf(tile)
        to = from
        downX = lastX
        downY = lastY
        lifted = false
        parent?.requestDisallowInterceptTouchEvent(true)
        tile.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        lift(tile)
    }

    /** Raised and a little larger; again on the first move, since the tile's own press spring, run on the cancel it gets when the drag takes over, undoes it. */
    private fun lift(tile: View) {
        tile.animate().translationZ(context.dpOf(8f).toFloat()).scaleX(1.05f).scaleY(1.05f)
            .setDuration(GlanceMotion.SHORT).setInterpolator(GlanceMotion.MOVE).start()
    }

    private fun move(x: Float, y: Float) {
        val tile = dragging ?: return
        if (!lifted) {
            lifted = true
            lift(tile)
        }
        tile.translationX = x - downX
        tile.translationY = y - downY
        // The cell under the tile's centre.
        val cx = tile.left + tile.translationX + cellWidth / 2f
        val cy = tile.top + tile.translationY + cellHeight / 2f
        val row = ((cy - paddingTop) / (cellHeight + gap)).toInt().coerceIn(0, (items.size - 1) / 2)
        var column = ((cx - paddingLeft) / (cellWidth + gap)).toInt().coerceIn(0, 1)
        if (layoutDirection == LAYOUT_DIRECTION_RTL) column = 1 - column
        val next = (row * 2 + column).coerceIn(0, items.lastIndex)
        if (next == to) return
        to = next
        tile.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        items.forEachIndexed { index, other ->
            if (other === tile) return@forEachIndexed
            val place = when {
                from < to && index in from + 1..to -> index - 1
                from > to && index in to until from -> index + 1
                else -> index
            }
            other.animate().translationX((cellX(place) - cellX(index)).toFloat()).translationY((cellY(place) - cellY(index)).toFloat())
                .setDuration(GlanceMotion.MEDIUM).setInterpolator(GlanceMotion.MOVE).start()
        }
    }

    private fun drop() {
        val tile = dragging ?: return
        val start = from
        val end = to
        parent?.requestDisallowInterceptTouchEvent(false)
        tile.animate().translationX((cellX(end) - cellX(start)).toFloat()).translationY((cellY(end) - cellY(start)).toFloat())
            .translationZ(0f).scaleX(1f).scaleY(1f)
            .setDuration(GlanceMotion.MEDIUM).setInterpolator(GlanceMotion.SPRING)
            .withEndAction {
                dragging = null
                if (start != end) commit(start, end) else settle()
            }.start()
        tile.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY_RELEASE)
    }

    private fun commit(start: Int, end: Int) {
        items.add(end, items.removeAt(start))
        settle()
        onMove(start, end)
    }

    /** Every tile back in its own cell, with no offset left over. */
    private fun settle() {
        for (tile in items) {
            tile.animate().cancel()
            tile.translationX = 0f
            tile.translationY = 0f
            tile.translationZ = 0f
            tile.scaleX = 1f
            tile.scaleY = 1f
        }
        requestLayout()
    }
}
