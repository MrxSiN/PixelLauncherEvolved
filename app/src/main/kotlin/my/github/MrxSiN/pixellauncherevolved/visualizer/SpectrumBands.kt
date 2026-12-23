package my.github.MrxSiN.pixellauncherevolved.visualizer

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Maps the FFT of what plays ([Spectrum]) to [count] logarithmic bands from 20 Hz to 20 kHz, or to as far as the
 * sampling rate reaches.
 * The first two values are DC and Nyquist, followed by real and imaginary pairs.
 * Each capture is compared with recent levels so quiet music and short hits are visible.
 */
internal class SpectrumBands(private val count: Int, captureSize: Int, samplingRateHz: Float) {
    private val firstBins = IntArray(count)
    private val endBins = IntArray(count)
    private val recentLevels = FloatArray(count)
    private val previousLevels = FloatArray(count)
    private var reference = MIN_REFERENCE

    /** Audible reads left in which the levels are only taken in, so music already playing does not land as one great hit. */
    private var settling = SETTLING_READS

    /** Music falls off toward the treble; each band is lifted by its share of [TREBLE_LIFT], so all of them move. */
    private val tilts = FloatArray(count) { TREBLE_LIFT.pow(it.toFloat() / count) }

    init {
        val binHz = samplingRateHz.toDouble() / captureSize
        val lastBin = minOf(captureSize / 2 - 1, (HIGH_HZ / binHz).toInt())
        val ratio = minOf(HIGH_HZ, samplingRateHz / 2.0) / LOW_HZ
        if (lastBin >= 1) {
            for (b in 0 until count) {
                val low = LOW_HZ * ratio.pow(b.toDouble() / count)
                val high = LOW_HZ * ratio.pow((b + 1).toDouble() / count)
                val first = ceil(low / binHz).toInt().coerceAtLeast(1)
                val end = if (b == count - 1) lastBin + 1 else minOf(ceil(high / binHz).toInt(), lastBin + 1)
                if (first < end) {
                    firstBins[b] = first
                    endBins[b] = end
                } else {
                    // A band narrower than one bin uses the closest available frequency.
                    val nearest = (sqrt(low * high) / binHz).roundToInt().coerceIn(1, lastBin)
                    firstBins[b] = nearest
                    endBins[b] = nearest + 1
                }
            }
        }
    }

    /** Writes beat-accented band levels in [0, 1] into [out], scaled by [gain]. */
    fun read(fft: FloatArray, gain: Float, out: FloatArray) {
        var peak = 0f
        for (b in 0 until count) {
            var peakPower = 0f
            for (k in firstBins[b] until minOf(endBins[b], fft.size / 2)) {
                val re = fft[2 * k]
                val im = fft[2 * k + 1]
                peakPower = max(peakPower, re * re + im * im)
            }
            val tilt = tilts[b]
            val level = (sqrt(peakPower) - NOISE_FLOOR).coerceAtLeast(0f) * tilt
            val onset = (level - previousLevels[b]).coerceAtLeast(0f)
            previousLevels[b] = level
            val aboveAverage = level - recentLevels[b]
            recentLevels[b] += aboveAverage * BAND_FOLLOW
            peak = max(peak, level)
            if (settling > 0) {
                recentLevels[b] = level
                out[b] = 0f
                continue
            }
            val drive = gain * (STEADY_WEIGHT * level + ACCENT_WEIGHT * aboveAverage.coerceAtLeast(0f) + HIT_WEIGHT * onset) / reference
            out[b] = 1f - exp(-drive)
        }
        // A kick may use the available headroom before the reference catches up to it.
        if (settling > 0 && peak > 0f) {
            settling--
            reference = max(reference, peak)
        } else {
            reference += (max(MIN_REFERENCE, peak) - reference) * REFERENCE_FOLLOW
        }
    }

    private companion object {
        const val LOW_HZ = 20.0
        const val HIGH_HZ = 20_000.0
        // Against a full-scale tone's [Spectrum.FULL_TONE]. Gate the noise and bound the gain in quiet passages.
        const val NOISE_FLOOR = 0.1f
        const val MIN_REFERENCE = 1.5f
        // About a tenth of a second of [PlaybackCapture]'s reads, past the first ones its window is only part full in.
        const val SETTLING_READS = 6
        const val REFERENCE_FOLLOW = 0.075f
        const val BAND_FOLLOW = 0.12f
        const val STEADY_WEIGHT = 0.45f
        const val ACCENT_WEIGHT = 0.5f
        const val HIT_WEIGHT = 2f
        const val TREBLE_LIFT = 8f
    }
}
