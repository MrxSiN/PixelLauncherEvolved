package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.content.Context
import android.content.res.Resources
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveRole
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveType

/** The bar at the bottom of selection mode: how many apps are picked, Close, and what to do with them. */
internal class DrawerSelectBar(context: Context, private val strings: Resources) : LinearLayout(context) {

    private val ui = DrawerUi(context, strings)
    private val count = TextView(context)
    private val actions = LinearLayout(context)
    private val top = LinearLayout(context)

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
        count.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        top.gravity = Gravity.CENTER_VERTICAL
        top.addView(count, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(top, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(actions)
        })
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

    /** Shows [selected] apps picked; with none, the actions cannot be used. */
    fun show(selected: Int) {
        count.text = strings.getQuantityString(R.plurals.drawer_select_count, selected, selected)
        for (i in 0 until actions.childCount) {
            val button = actions.getChildAt(i)
            button.isEnabled = selected > 0
            button.alpha = if (selected > 0) 1f else DISABLED
        }
    }

    private companion object {
        const val DISABLED = 0.38f
    }
}
