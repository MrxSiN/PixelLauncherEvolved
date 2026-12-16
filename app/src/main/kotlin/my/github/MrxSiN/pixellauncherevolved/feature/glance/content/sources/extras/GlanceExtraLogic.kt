package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.extras

import java.time.Instant
import java.time.ZoneId

/** The Android-free arithmetic the At a Glance extras share. */
internal object GlanceExtraLogic {

    /** The battery as a whole percent, or -1 when the broadcast carried no usable level. */
    fun percent(level: Int, scale: Int): Int = if (level < 0 || scale <= 0) -1 else (level * 100L / scale).toInt().coerceIn(0, 100)

    /**
     * What the preview shows for a battery of [real] percent (-1 unknown) when the moment says low or
     * not, with [lowLevel] the system's low battery level: the real one if it agrees, else a stand-in that does.
     */
    fun previewPercent(real: Int, low: Boolean, lowLevel: Int): Int = when {
        low -> if (real in 0..lowLevel) real else lowLevel
        else -> if (real > lowLevel) real else (lowLevel + 100 + 1) / 2
    }

    /** The first instant of the day after [now] in [zone], in epoch milliseconds. */
    fun nextMidnight(now: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
}
