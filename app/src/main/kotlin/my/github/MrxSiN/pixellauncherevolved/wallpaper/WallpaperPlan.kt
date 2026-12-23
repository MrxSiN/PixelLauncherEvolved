package my.github.MrxSiN.pixellauncherevolved.wallpaper

import kotlin.math.max
import kotlin.math.pow

/**
 * One home screen's or Mode's picture as stored: the file in the launcher's own
 * picture folder and how it is laid on the screen.
 *
 * Kept as `file|dim|x|y|zoom`. The file is never rewritten for a change of dim or
 * position: they are applied to the bitmap that is drawn.
 */
data class WallpaperSpec(
    val file: String,
    /** Black laid over the picture, in percent. */
    val dim: Int = 0,
    /** Where the shown part sits across and down the picture, in percent; 50 is the middle. */
    val x: Int = 50,
    val y: Int = 50,
    /** How far the picture is zoomed in past covering the screen, in percent. */
    val zoom: Int = 100,
) {
    fun encode(): String = "$file|$dim|$x|$y|$zoom"

    companion object {
        const val MAX_DIM = 60
        const val MIN_ZOOM = 100
        const val MAX_ZOOM = 300

        /** Only a name this module writes: nothing stored can point outside the picture folder. */
        private val FILE = Regex("[0-9a-f]{8,64}\\.jpg")

        fun decode(text: String?): WallpaperSpec? {
            val parts = text?.split('|') ?: return null
            if (parts.size != 5 || !FILE.matches(parts[0])) return null
            val (dim, x, y, zoom) = parts.drop(1).map { it.toIntOrNull() ?: return null }
            return WallpaperSpec(
                parts[0],
                dim.coerceIn(0, MAX_DIM),
                x.coerceIn(0, 100),
                y.coerceIn(0, 100),
                zoom.coerceIn(MIN_ZOOM, MAX_ZOOM),
            )
        }
    }
}

/** Everything about per-screen and per-Mode wallpapers that can be decided without Android. */
object WallpaperPlan {

    /** How much wider than the screen a picture is cropped, for the drift while pages scroll. */
    const val PARALLAX = 0.08f

    /**
     * The picture behind [screen]: a page set aside for a Mode keeps its own,
     * then comes the Mode's ([mode], the winning Mode's), then the page's own.
     */
    fun <T : Any> pick(screen: Int, pages: Map<Int, T>, modePages: Set<Int>, mode: T?): T? {
        val own = pages[screen]
        return if (screen in modePages && own != null) own else mode ?: own
    }

    /** Screen ids given new ids, everything kept by id following at once, so two ids may swap. */
    fun <T> renumber(kept: Map<Int, T>, mapping: Map<Int, Int>): Map<Int, T> =
        kept.entries.associate { (screen, value) -> (mapping[screen] ?: screen) to value }

    /**
     * The alpha of the picture of the page being left, [fraction] of the way to the next one.
     * It stays whole under a picture fading in over it, so the system wallpaper never shows
     * between two pictures; with no picture ahead it fades out to the system wallpaper.
     */
    fun leavingAlpha(hasNext: Boolean, fraction: Float): Float = if (hasNext) 1f else 1f - fraction

    /** Where the leaving picture stands, in pixels, [margin] being the width it is wider than the screen by. */
    fun leavingX(margin: Float, fraction: Float): Float = -margin / 2f * (1f + fraction)

    /** Where the arriving picture stands: it drifts to the middle as its page arrives. */
    fun arrivingX(margin: Float, fraction: Float): Float = -margin / 2f * fraction

    /**
     * The part of a [width] by [height] picture that fills an [outWidth] by [outHeight]
     * screen, as left, top, right, bottom, at [x] and [y] percent and [zoom] percent.
     */
    fun crop(width: Int, height: Int, outWidth: Int, outHeight: Int, x: Int, y: Int, zoom: Int): FloatArray {
        val scale = max(outWidth.toFloat() / width, outHeight.toFloat() / height) * zoom / 100f
        val shownWidth = outWidth / scale
        val shownHeight = outHeight / scale
        val left = (width - shownWidth) * x / 100f
        val top = (height - shownHeight) * y / 100f
        return floatArrayOf(left, top, left + shownWidth, top + shownHeight)
    }

    /** The relative luminance of an sRGB colour, 0 to 1. */
    fun luminance(argb: Int): Float {
        fun channel(shift: Int): Double {
            val c = ((argb shr shift) and 0xFF) / 255.0
            return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return (0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)).toFloat()
    }

    /**
     * The dim a new picture starts with, so the launcher's labels stay readable over it.
     *
     * [mean] is the mean luminance behind the icons. White labels need it at or under
     * [WHITE_LABEL_LIMIT], a contrast of 3 to 1. Dark labels cannot be helped by a black dim.
     */
    fun startingDim(mean: Float, lightText: Boolean): Int {
        if (!lightText || mean <= WHITE_LABEL_LIMIT) return 0
        val needed = 1f - (WHITE_LABEL_LIMIT / mean).toDouble().pow(1 / 2.2).toFloat()
        return (needed * 100).toInt().plus(1).coerceIn(0, WallpaperSpec.MAX_DIM)
    }

    private const val WHITE_LABEL_LIMIT = 0.3f
}
