package my.github.MrxSiN.pixellauncherevolved.feature.wallpaper

import android.graphics.Bitmap
import android.hardware.HardwareBuffer
import android.view.SurfaceControl
import android.view.View

/** A picture ready to put on a layer: its buffer is wrapped once, so showing it allocates nothing. */
internal class LayerPicture(private val bitmap: Bitmap) {
    val buffer: HardwareBuffer = bitmap.hardwareBuffer

    fun release() {
        buffer.close()
        bitmap.recycle()
    }
}

/**
 * The two layers a picture is shown on, children of the launcher window's own
 * surface with negative z: over the system wallpaper, under everything the
 * launcher draws, and blurred by the launcher's own background blur along with
 * that wallpaper.
 *
 * Showing is only a transaction, and only when something changed; nothing is
 * drawn and nothing allocated. Main thread.
 */
internal class PageWallpaperLayers {

    private class Layer(name: String, val z: Int) {
        val surface: SurfaceControl = SurfaceControl.Builder().setName(name).build()
        var picture: LayerPicture? = null
        var alpha = 0f
        var x = 0f
        var visible = false
    }

    private val lower = Layer("ple-wallpaper-lower", -2)
    private val upper = Layer("ple-wallpaper-upper", -1)
    private val transaction = SurfaceControl.Transaction()
    private var changed = false

    /** The picture most of the screen shows now. */
    val dominant: LayerPicture?
        get() = when {
            upper.visible && upper.alpha > 0.5f -> upper.picture
            lower.visible -> lower.picture
            else -> null
        }

    fun holds(picture: LayerPicture): Boolean = lower.picture === picture || upper.picture === picture

    /** Puts both layers under [view]'s window surface as it is now; asked again whenever that surface may be new. */
    fun attach(view: View) {
        val window = WindowSurface.of(view) ?: return
        val reparent = SurfaceControl.Transaction()
        for (layer in arrayOf(lower, upper)) reparent.reparent(layer.surface, window).setLayer(layer.surface, layer.z)
        view.rootSurfaceControl?.applyTransactionOnDraw(reparent) ?: reparent.apply()
    }

    fun show(
        lowerPicture: LayerPicture?,
        lowerAlpha: Float,
        lowerX: Float,
        upperPicture: LayerPicture?,
        upperAlpha: Float,
        upperX: Float,
    ) {
        set(lower, lowerPicture, lowerAlpha, lowerX)
        set(upper, upperPicture, upperAlpha, upperX)
        if (changed) {
            changed = false
            transaction.apply()
        }
    }

    private fun set(layer: Layer, picture: LayerPicture?, alpha: Float, x: Float) {
        val visible = picture != null && alpha > 0f
        if (visible) {
            if (layer.picture !== picture) {
                layer.picture = picture
                transaction.setBuffer(layer.surface, picture!!.buffer)
                changed = true
            }
            if (layer.alpha != alpha || !layer.visible) {
                layer.alpha = alpha
                transaction.setAlpha(layer.surface, alpha)
                transaction.setOpaque(layer.surface, alpha >= 1f)
                changed = true
            }
            if (layer.x != x || !layer.visible) {
                layer.x = x
                transaction.setPosition(layer.surface, x, 0f)
                changed = true
            }
        }
        if (layer.visible != visible) {
            layer.visible = visible
            transaction.setVisibility(layer.surface, visible)
            changed = true
        }
    }

    fun release() {
        // Hidden first: an attach still waiting for its frame cannot bring a released layer back.
        transaction.setVisibility(lower.surface, false).setVisibility(upper.surface, false)
            .reparent(lower.surface, null).reparent(upper.surface, null).apply()
        lower.surface.release()
        upper.surface.release()
        lower.picture = null
        upper.picture = null
        lower.visible = false
        upper.visible = false
        transaction.close()
    }
}
