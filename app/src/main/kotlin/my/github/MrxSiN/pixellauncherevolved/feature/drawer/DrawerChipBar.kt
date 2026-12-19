package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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

    /** Redraws the chips when they or the choice are not what it shows already. */
    fun refresh() {
        val chips = model.chips
        val selected = model.selected
        if (shown === chips && chosen == selected) return
        if (shown !== chips) {
            row.removeAllViews()
            for (chip in chips) row.addView(chipView(chip), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(CHIP_DP)).apply {
                marginEnd = dp(GAP_DP)
            })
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

    private fun chipView(chip: DrawerChip): TextView = TextView(context).apply {
        text = model.label(chip)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SP)
        gravity = Gravity.CENTER
        maxLines = 1
        val inner = dp(INNER_DP)
        setPadding(inner, 0, inner, 0)
        isClickable = true
        setOnClickListener { model.onPick(chip.id) }
        setOnLongClickListener { view ->
            model.onEdit(chip, view)
            true
        }
    }

    private fun style(view: TextView, selected: Boolean) {
        view.isSelected = selected
        view.setTextColor(
            if (selected) palette.color("materialColorOnSecondaryContainer", Color.WHITE) else palette.color("materialColorOnSurface", Color.WHITE),
        )
        view.background = GradientDrawable().apply {
            cornerRadius = dp(CHIP_DP) / 2f
            if (selected) {
                setColor(palette.color("materialColorSecondaryContainer", 0xFF4A4458.toInt()))
            } else {
                setColor(Color.TRANSPARENT)
                setStroke(dp(1), palette.color("materialColorOutlineVariant", 0x55FFFFFF))
            }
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

        /** Finds the bar a header already carries. */
        fun of(header: ViewGroup): DrawerChipBar? = header.findViewWithTag<View>(TAG) as? DrawerChipBar
    }
}
