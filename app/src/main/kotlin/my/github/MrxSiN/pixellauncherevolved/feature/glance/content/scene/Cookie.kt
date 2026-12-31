package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene

import android.graphics.Path

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Material 3 Expressive's cookie: a circle whose edge waves in and out [lobes][path] times. Four is a clover, twelve a sun. */
internal object Cookie {

    /** Enough for a smooth edge at the sizes used here. */
    private const val POINTS = 120
    private val SIN = FloatArray(POINTS) { sin(2 * PI * it / POINTS).toFloat() }
    private val COS = FloatArray(POINTS) { cos(2 * PI * it / POINTS).toFloat() }

    /** How far each dip goes in, as a share of the radius: fewer lobes, deeper. */
    private fun depth(lobes: Int): Float = when {
        lobes <= 4 -> 0.24f
        lobes <= 7 -> 0.16f
        lobes <= 9 -> 0.13f
        else -> 0.10f
    }

    /** Writes the outline into [path]: a circle at [amount] 0, the cookie at 1, turned by [turn] radians. */
    fun path(path: Path, cx: Float, cy: Float, radius: Float, lobes: Int, amount: Float, turn: Float) {
        path.rewind()
        val depth = depth(lobes)
        val c = cos(turn)
        val s = sin(turn)
        for (i in 0 until POINTS) {
            // Whole lobes, so the angle times the lobes lands on the table too.
            val r = radius * (1f - depth * amount * (1f - COS[lobes * i % POINTS]) / 2f)
            val x = cx + r * (SIN[i] * c + COS[i] * s)
            val y = cy - r * (COS[i] * c - SIN[i] * s)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }
}
