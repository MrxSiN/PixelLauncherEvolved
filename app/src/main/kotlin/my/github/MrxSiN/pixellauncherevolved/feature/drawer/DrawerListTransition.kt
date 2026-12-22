package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.animation.ValueAnimator
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator

import java.lang.ref.WeakReference
import java.lang.reflect.Method

import my.github.MrxSiN.pixellauncherevolved.core.Reflect

/**
 * The personal list's change from one chip to another, on the main thread.
 *
 * The list is built again ([run]'s change) and put back at its top: the launcher diffs the new
 * list against the old and keeps the old first row in view, which, coming back to All from a short
 * tab, is far down the list. Picked from the chip row with the list on show, it slides out toward
 * the chip picked and fades, and the new list slides in from that side; with animations off, from
 * the drawer closing, or before the list is known, it changes at once.
 */
internal class DrawerListTransition {

    private var list = WeakReference<View>(null)
    private var top: Method? = null
    private var topLooked = false

    /** The change waiting for the frame it does not have to share ([run]). */
    private var waiting: Runnable? = null

    /** The personal list's view, the launcher's `AllAppsRecyclerView`, as it sets it up; its `scrollToTop` puts it back at the top. */
    fun attach(view: View) {
        list = WeakReference(view)
    }

    /**
     * Runs [change]; [direction] is where the chip picked lies from the one before, -1 left, 1 right, or 0 to
     * fade across in place, as for a new sort; [animate] false changes it at once.
     */
    fun run(direction: Int, animate: Boolean = direction != 0, change: () -> Unit) {
        val view = list.get()
        waiting?.let { view?.removeCallbacks(it) }
        waiting = null
        if (view == null || !animate || !view.isShown || !ValueAnimator.areAnimatorsEnabled()) {
            if (view != null) settle(view)
            change()
            view?.let(::scrollToTop)
            return
        }
        val shift = SHIFT_DP * view.resources.displayMetrics.density * direction
        view.animate().cancel()
        view.animate().alpha(0f).translationX(-shift).setDuration(OUT_MS).setInterpolator(OUT).withEndAction {
            // Out of this frame, so building the list and laying its icons out fall in two.
            waiting = Runnable {
                waiting = null
                change()
                scrollToTop(view)
                view.translationX = shift
                view.animate().alpha(1f).translationX(0f).setDuration(IN_MS).setInterpolator(IN).start()
            }.also { view.post(it) }
        }.start()
    }

    private fun settle(view: View) {
        view.animate().cancel()
        view.alpha = 1f
        view.translationX = 0f
    }

    private fun scrollToTop(view: View) {
        if (!topLooked) {
            topLooked = true
            top = Reflect.method(view.javaClass, "scrollToTop") ?: Reflect.method(view.javaClass, "scrollToPosition", Int::class.javaPrimitiveType!!)
        }
        val method = top ?: return
        runCatching { if (method.parameterCount == 0) method.invoke(view) else method.invoke(view, 0) }
    }

    private companion object {
        const val SHIFT_DP = 24f
        const val OUT_MS = 90L
        const val IN_MS = 220L
        val OUT = AccelerateInterpolator()
        val IN = DecelerateInterpolator(2f)
    }
}
