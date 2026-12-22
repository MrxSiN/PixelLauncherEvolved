package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

import my.github.MrxSiN.pixellauncherevolved.feature.overview.LauncherResources

/** What the chip row shows and which chip is chosen; read by the bars, written by the list build and by taps. */
internal class DrawerChipModel {
    @Volatile
    var chips: List<DrawerChip> = emptyList()

    @Volatile
    var selected: String = DrawerTabs.ALL

    /** Which page of the drawer is up: 0 is the personal list the chips filter. */
    @Volatile
    var page = 0

    /** A name for a chip; set by the feature, which owns the module's strings. */
    var label: (DrawerChip) -> String = { it.tab?.name ?: it.id }

    /** Told on the main thread when a person picks a chip. */
    var onPick: (String) -> Unit = {}

    /** Told on the main thread when a person long-presses a chip, from the chip's own view, to edit what it shows. */
    var onEdit: (DrawerChip, View) -> Unit = { _, _ -> }

    /** Told when [chips] or the choice changed, so the bars can follow. */
    var onChanged: () -> Unit = {}
}

/**
 * The row of chips in the drawer's header: All, then the tabs. One chip is selected, and scrolled into
 * view when it changes. A long-press edits what a chip shows ([DrawerChipModel.onEdit]).
 *
 * Plain views in the launcher's own colours (Material 3 filter chips, drawn by hand because the
 * launcher ships no chip widget), a fixed [HEIGHT_DP] tall so the header can reserve its room.
 */
internal class DrawerChipBar(context: Context, private val model: DrawerChipModel) : HorizontalScrollView(context) {

    private val row = LinearLayout(context)
    private val palette = LauncherResources(context)
    private var shown: List<DrawerChip>? = null
    private var chosen: String? = null

    /** Each chip's view by its id, kept across refreshes so a chip moved, added or removed glides into place. */
    private val views = HashMap<String, TextView>()

    init {
        tag = TAG
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        clipToPadding = false
        val side = dp(SIDE_DP)
        setPadding(side, 0, side, 0)
        row.gravity = Gravity.CENTER_VERTICAL
        addView(row, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    val heightPx: Int get() = dp(HEIGHT_DP)

    /** The chip on show for [id], or null. */
    fun chip(id: String): View? = views[id]?.takeIf { it.isShown }

    /** Redraws the chips when they or the choice are not what it shows already. */
    fun refresh() {
        val chips = model.chips
        val selected = model.selected
        if (shown === chips && chosen == selected) return
        if (shown !== chips) {
            if (isLaidOut && isShown && row.childCount > 0) {
                TransitionManager.beginDelayedTransition(row, AutoTransition().setDuration(REORDER_MS).setInterpolator(EMPHASIZED))
            }
            row.removeAllViews()
            val ids = HashSet<String>(chips.size * 2)
            for (chip in chips) {
                ids += chip.id
                val view = views.getOrPut(chip.id) { chipView(chip.id) }
                view.text = model.label(chip)
                row.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(CHIP_DP)).apply { marginEnd = dp(GAP_DP) })
            }
            views.keys.retainAll(ids)
        }
        val moved = chosen != null && chosen != selected
        shown = chips
        chosen = selected
        var picked: View? = null
        for (i in 0 until row.childCount) {
            val view = row.getChildAt(i) as TextView
            val on = chips[i].id == selected
            style(view, on)
            if (on) picked = view
        }
        if (moved) picked?.let { chip -> post { reveal(chip) } }
    }

    /** Scrolls the row, smoothly, just far enough that [chip] is wholly in view. */
    private fun reveal(chip: View) {
        val left = chip.left - paddingLeft
        val right = chip.right + paddingRight - width
        when {
            left < scrollX -> smoothScrollTo(left, 0)
            right > scrollX -> smoothScrollTo(right, 0)
        }
    }

    /** A chip's view; its taps act on the chip with [id] as the model holds it then, not as it was when made. */
    private fun chipView(id: String): TextView = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SP)
        gravity = Gravity.CENTER
        maxLines = 1
        val inner = dp(INNER_DP)
        setPadding(inner, 0, inner, 0)
        isClickable = true
        setOnClickListener { model.onPick(id) }
        setOnLongClickListener { view ->
            val chip = model.chips.firstOrNull { it.id == id } ?: return@setOnLongClickListener false
            // A squeeze and a spring back, as the menu grows out of it.
            view.animate().cancel()
            view.animate().scaleX(PRESSED).scaleY(PRESSED).setDuration(SQUEEZE_MS).withEndAction {
                view.animate().scaleX(1f).scaleY(1f).setDuration(SPRING_MS).setInterpolator(OvershootInterpolator(SPRING)).start()
            }.start()
            model.onEdit(chip, view)
            true
        }
    }

    /**
     * The chip colours, looked up by name once per bar on its first refresh rather than at every choice:
     * text on and off, fill on, outline off. A bar lives in one activity, whose theme it keeps.
     */
    private val colors: IntArray by lazy(LazyThreadSafetyMode.NONE) {
        intArrayOf(
            palette.color("materialColorOnSecondaryContainer", Color.WHITE),
            palette.color("materialColorOnSurface", Color.WHITE),
            palette.color("materialColorSecondaryContainer", 0xFF4A4458.toInt()),
            palette.color("materialColorOutlineVariant", 0x55FFFFFF),
        )
    }

    /** Styles a chip on or off; its own background, made with it, is recoloured rather than replaced. */
    private fun style(view: TextView, selected: Boolean) {
        val background = view.background as? GradientDrawable
        if (background != null && view.isSelected == selected) return
        val shape = background ?: GradientDrawable().also {
            it.cornerRadius = dp(CHIP_DP) / 2f
            view.background = it
        }
        val colors = colors
        view.isSelected = selected
        view.setTextColor(if (selected) colors[0] else colors[1])
        if (selected) {
            shape.setColor(colors[2])
            shape.setStroke(0, Color.TRANSPARENT)
        } else {
            shape.setColor(Color.TRANSPARENT)
            shape.setStroke(dp(1), colors[3])
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    companion object {
        /** Marks the bar so a header is given one. */
        const val TAG = "pixellauncherevolved:drawer_chips"

        /** The row's whole height, chip and room around it. */
        const val HEIGHT_DP = 48
        private const val CHIP_DP = 32
        private const val GAP_DP = 8
        private const val SIDE_DP = 16
        private const val INNER_DP = 14
        private const val TEXT_SP = 14f
        private const val REORDER_MS = 260L
        private const val SQUEEZE_MS = 90L
        private const val SPRING_MS = 320L
        private const val PRESSED = 0.9f
        private const val SPRING = 3f
        private val EMPHASIZED = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)

        /** Finds the bar a header already carries. */
        fun of(header: ViewGroup): DrawerChipBar? = header.findViewWithTag<View>(TAG) as? DrawerChipBar
    }
}
