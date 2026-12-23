package my.github.MrxSiN.pixellauncherevolved.feature.wallpaper

import android.view.SurfaceControl
import android.view.View
import java.lang.reflect.Method

/**
 * The surface a window is drawn on.
 *
 * `AttachedSurfaceControl.buildReparentTransaction` does not reach it: it puts a layer under the
 * window's bounds layer, which is over what the window draws whatever the layer's own order.
 */
internal object WindowSurface {

    private val viewRootImpl: Method? by lazy { runCatching { View::class.java.getMethod("getViewRootImpl") }.getOrNull() }
    private val surfaceOf: Method? by lazy {
        runCatching { Class.forName("android.view.ViewRootImpl").getMethod("getSurfaceControl") }.getOrNull()
    }

    /** [view]'s window's surface, or null while it has none. */
    fun of(view: View): SurfaceControl? {
        val impl = viewRootImpl?.invoke(view) ?: return null
        return (surfaceOf?.invoke(impl) as? SurfaceControl)?.takeIf(SurfaceControl::isValid)
    }
}
