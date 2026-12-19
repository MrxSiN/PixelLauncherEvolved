package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout

import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap

import my.github.MrxSiN.pixellauncherevolved.core.Reflect
import my.github.MrxSiN.pixellauncherevolved.hook.FeatureContext

/**
 * Puts the chip row in the drawer's header, under the profile tabs and above the list.
 *
 * ```
 * FloatingHeaderView (a vertical LinearLayout: predictions, profile tabs)
 *   updateExpectedHeight()     after: the header's reserved height grows by the row's own
 *   applyVerticalMove()        after: the row scrolls away with the tabs
 *   setActiveRV(int)           after: the row is up on the personal page only
 *   onHeightUpdated()          asked, when the row shows or hides, to lay the lists out again
 * ```
 *
 * The launcher pads each list by `mMaxTranslation`, so the row is added to that and the list
 * starts below it. The row is a child of the header (added once, found again by its tag) and is
 * GONE whenever there is nothing to choose, which leaves the header exactly as the launcher
 * made it.
 */
internal class DrawerHeaderHooks(private val context: FeatureContext, private val model: DrawerChipModel) {

    private class Parts(
        val updateHeight: Method,
        val applyMove: Method,
        val setActive: Method,
        val heightUpdated: Method,
        val maxTranslation: Field,
        val translationY: Field,
    )

    private val bars: MutableSet<DrawerChipBar> = Collections.newSetFromMap(WeakHashMap())
    private var parts: Parts? = null

    /** Null when the row is in place; otherwise why it is not. */
    fun install(): Throwable? = context.part {
        val header = requireNotNull(context.findClass(HEADER))
        val own = Parts(
            updateHeight = Reflect.declaredMethod(header, "updateExpectedHeight"),
            applyMove = Reflect.declaredMethod(header, "applyVerticalMove"),
            setActive = Reflect.declaredMethod(header, "setActiveRV", Int::class.javaPrimitiveType!!),
            heightUpdated = Reflect.declaredMethod(header, "onHeightUpdated"),
            maxTranslation = Reflect.declaredField(header, "mMaxTranslation"),
            translationY = Reflect.declaredField(header, "mTranslationY"),
        )
        parts = own

        context.xposed.hook(own.updateHeight).intercept { chain ->
            val result = chain.proceed()
            runCatching {
                val view = chain.thisObject as ViewGroup
                val bar = barOf(view)
                applyVisibility(bar)
                if (bar.visibility == View.VISIBLE) {
                    own.maxTranslation.setInt(view, own.maxTranslation.getInt(view) + bar.heightPx)
                }
            }.onFailure { context.logger.warn("App drawer: the chip row could not be sized into the header", it) }
            result
        }
        context.xposed.hook(own.applyMove).intercept { chain ->
            val result = chain.proceed()
            runCatching {
                // Every scroll frame: the bar is remembered, not searched for.
                val view = chain.thisObject as ViewGroup
                cachedBar(view)?.translationY = own.translationY.getInt(view).toFloat()
            }
            result
        }
        context.xposed.hook(own.setActive).intercept { chain ->
            val result = chain.proceed()
            model.page = chain.getArg(0) as Int
            runCatching {
                val view = chain.thisObject as ViewGroup
                val bar = DrawerChipBar.of(view)
                if (bar != null && applyVisibility(bar)) view.post { runCatching { own.heightUpdated.invoke(view) } }
            }
            result
        }
        context.logger.info("App drawer: tabs and categories show as chips in the header")
    }

    /** The last header asked about and its bar; one header at a time is the usual case. Main thread only. */
    private var lastHeader: ViewGroup? = null
    private var lastBar: DrawerChipBar? = null

    private fun cachedBar(header: ViewGroup): DrawerChipBar? {
        if (header !== lastHeader) {
            lastHeader = header
            lastBar = DrawerChipBar.of(header)
        }
        return lastBar
    }

    /** The bar the header carries, made and added on first ask. */
    private fun barOf(header: ViewGroup): DrawerChipBar {
        DrawerChipBar.of(header)?.let { return it }
        val bar = DrawerChipBar(header.context, model)
        bar.visibility = View.GONE
        header.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, bar.heightPx))
        bars += bar
        if (header === lastHeader) lastBar = bar
        return bar
    }

    /** Shows or hides [bar] to match the model. True when that changed it. */
    private fun applyVisibility(bar: DrawerChipBar): Boolean {
        if (model.chips.isNotEmpty()) bar.refresh()
        val want = if (model.chips.isNotEmpty() && model.page == 0) View.VISIBLE else View.GONE
        if (bar.visibility == want) return false
        bar.visibility = want
        return true
    }

    /** The chips or the choice changed: every bar follows, and a header whose row came or went lays its lists out again. */
    fun refreshAll() {
        val own = parts ?: return
        for (bar in bars.toList()) {
            val header = bar.parent as? ViewGroup ?: continue
            val changed = applyVisibility(bar)
            if (changed) header.post { runCatching { own.heightUpdated.invoke(header) } }
        }
    }

    private companion object {
        const val HEADER = "com.android.launcher3.allapps.FloatingHeaderView"
    }
}
