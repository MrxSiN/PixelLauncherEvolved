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
 *   updateExpectedHeight()     after: the row counts as one more floating row, so it takes no room in search
 *   applyVerticalMove()        after: the row scrolls away with the tabs
 *   setActiveRV(int)           after: the row is up on the personal page only
 *   onHeightUpdated()          asked, when the row shows or hides, to lay the lists out again
 * SearchTransitionController.onProgressUpdated(float)   after: the row fades and slides with the list
 * ```
 *
 * The launcher pads each list by `mMaxTranslation`, and in search moves the personal list by
 * `mFloatingRowsHeight`; the row is added to both, and left out of the first while the floating
 * rows are collapsed (search), as the launcher leaves its own out. Page 2 (search) is not a page
 * of the drawer: the header is hidden then, and laying it out again would show it over the results.
 * The row is a child of the header (added once, found again by its tag) and is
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
        val floatingHeight: Field,
        val collapsed: Field,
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
            floatingHeight = Reflect.declaredField(header, "mFloatingRowsHeight"),
            collapsed = Reflect.declaredField(header, "mFloatingRowsCollapsed"),
        )
        parts = own

        context.xposed.hook(own.updateHeight).intercept { chain ->
            val result = chain.proceed()
            runCatching {
                val view = chain.thisObject as ViewGroup
                val bar = barOf(view)
                applyVisibility(bar)
                val collapsed = own.collapsed.getBoolean(view)
                if (!collapsed) bar.alpha = 1f
                if (bar.visibility == View.VISIBLE) {
                    own.floatingHeight.setInt(view, own.floatingHeight.getInt(view) + bar.heightPx)
                    if (!collapsed) own.maxTranslation.setInt(view, own.maxTranslation.getInt(view) + bar.heightPx)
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
            val page = chain.getArg(0) as Int
            if (page == SEARCH_PAGE) return@intercept result
            model.page = page
            runCatching {
                val view = chain.thisObject as ViewGroup
                val bar = DrawerChipBar.of(view)
                if (bar != null && applyVisibility(bar)) relayout(own, view)
            }
            result
        }
        context.part { followSearch(own) }?.let {
            context.logger.warn("App drawer: the chip row does not fade with the search transition", it)
        }
        context.logger.info("App drawer: tabs and categories show as chips in the header")
    }

    /**
     * With profile tabs the launcher fades and slides the whole header as search comes and goes.
     * Without them it leaves the header alone, so the row is given the same fade and slide here.
     */
    private fun followSearch(own: Parts) {
        val controller = requireNotNull(context.findClass(SEARCH_TRANSITION))
        val progress = Reflect.declaredMethod(controller, "onProgressUpdated", Float::class.javaPrimitiveType!!)
        val container = Reflect.declaredField(requireNotNull(context.findClass(ANIMATION_CONTROLLER)), "mAllAppsContainerView")
        val headerOf = Reflect.declaredField(requireNotNull(context.findClass(ALL_APPS_VIEW)), "mHeader")
        val tabsHidden = Reflect.declaredField(requireNotNull(context.findClass(HEADER)), "mTabsHidden")
        context.xposed.hook(progress).intercept { chain ->
            val shift = chain.proceed()
            runCatching {
                // Every frame of the transition.
                val header = headerOf.get(container.get(chain.thisObject)) as ViewGroup
                val bar = cachedBar(header)
                if (bar != null && tabsHidden.getBoolean(header)) {
                    val at = chain.getArg(0) as Float
                    bar.alpha = ((at - FADE_FROM) / (1f - FADE_FROM)).coerceIn(0f, 1f)
                    bar.translationY = (shift as Int).toFloat()
                }
            }
            shift
        }
    }

    /**
     * Has the launcher lay the lists out for a row that came or went. Not during search: the
     * launcher does it itself on the way out, and doing it then shows the header over the results.
     */
    private fun relayout(own: Parts, header: ViewGroup) {
        header.post { runCatching { if (!own.collapsed.getBoolean(header)) own.heightUpdated.invoke(header) } }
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
            if (applyVisibility(bar)) relayout(own, header)
        }
    }

    private companion object {
        const val HEADER = "com.android.launcher3.allapps.FloatingHeaderView"
        const val ALL_APPS_VIEW = "com.android.launcher3.allapps.ActivityAllAppsContainerView"
        const val ANIMATION_CONTROLLER = "com.android.launcher3.allapps.RecyclerViewAnimationController"
        const val SEARCH_TRANSITION = "com.android.launcher3.allapps.SearchTransitionController"

        /** `ActivityAllAppsContainerView.AdapterHolder.SEARCH`, what the header is told while searching. */
        const val SEARCH_PAGE = 2

        /** The transition progress below which the launcher's own header is invisible (its fade runs 0.8 to 1). */
        const val FADE_FROM = 0.8f
    }
}
