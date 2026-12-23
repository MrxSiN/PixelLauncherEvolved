package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life

import kotlin.math.roundToInt

/**
 * The Spectrum visualizer's peak caps and segment arithmetic, free of Android so they are tested on the JVM: each
 * column's peak is held a moment at the level it reached, then falls ever faster until it lands on the level.
 */
internal class VisualizerPeaks(size: Int) {

    /** Where each column's peak stands, as a level. */
    val at = FloatArray(size)
    private val held = FloatArray(size)
    private val speed = FloatArray(size)

    /**
     * Moves peak [i] on [dt] ms over a column now at [level]; true while it still stands visibly above it. With
     * [reduced] motion it sits on the level.
     */
    fun step(i: Int, level: Float, dt: Float, reduced: Boolean): Boolean {
        if (reduced || level >= at[i]) {
            at[i] = level
            held[i] = HOLD_MS
            speed[i] = 0f
            return false
        }
        if (held[i] > 0f) {
            held[i] -= dt
        } else {
            speed[i] += GRAVITY * dt / 1000f
            at[i] = maxOf(level, at[i] - speed[i] * dt / 1000f)
        }
        return at[i] - level > STILL
    }

    companion object {
        /** A peak holds this long, then falls this much faster each second, in levels. */
        private const val HOLD_MS = 350f
        private const val GRAVITY = 2.5f

        /** Closer to its level than this, a peak is not seen to move. */
        private const val STILL = 0.01f
        private const val MIN_SEGMENTS = 3
        private const val MAX_SEGMENTS = 16

        /** Segments in a column [length] tall, [pitch] apart. */
        fun segmentCount(length: Float, pitch: Float): Int = (length / pitch).toInt().coerceIn(MIN_SEGMENTS, MAX_SEGMENTS)

        /** Of [count] segments, those [level] lights: the floor one at least. */
        fun litSegments(level: Float, count: Int): Int = (level * count).roundToInt().coerceIn(1, count)
    }
}
