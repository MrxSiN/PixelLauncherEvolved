package my.github.MrxSiN.pixellauncherevolved.visualizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpectrumBandsTest {

    private val size = 1024
    private val sampleRate = 48_000f
    private val bands = SpectrumBands(count = 32, captureSize = size, samplingRateHz = sampleRate)

    /** Reads [fft] until the levels show, past the first reads that only take them in. */
    private fun SpectrumBands.settle(fft: FloatArray, gain: Float, out: FloatArray) = repeat(7) { read(fft, gain, out) }

    @Test
    fun musicAlreadyPlayingDoesNotLandAsOneGreatHit() {
        val fft = FloatArray(size) { 40f }
        val out = FloatArray(32)
        repeat(20) {
            bands.read(fft, gain = 1f, out = out)
            assertTrue("read $it stood at ${out.max()}", out.max() < 0.5f)
        }
        assertTrue(out.max() > 0f)
    }

    @Test
    fun silenceAndDcOrNyquistDoNotMoveTheSpectrum() {
        val fft = FloatArray(size)
        val out = FloatArray(32)
        bands.read(fft, gain = 1f, out = out)
        assertTrue(out.all { it == 0f })

        fft[0] = 127f
        fft[1] = 127f
        bands.read(fft, gain = 1f, out = out)
        assertTrue(out.all { it == 0f })
    }

    @Test
    fun kickAndUpperTrebleAreMappedAndBinsAboveTwentyKilohertzAreIgnored() {
        val out = FloatArray(32)
        val fft = FloatArray(size)
        fft[2] = 8f // The first bin is shared by bands narrower than the FFT resolution.
        fft[4] = 50f // 93.75 Hz.
        bands.settle(fft, gain = 1f, out = out)
        assertTrue(out.first() > 0f)
        assertTrue(out.withIndex().maxBy { it.value }.index < 8)
        assertTrue(out.drop(8).all { it == 0f })

        fft.fill(0f)
        fft[2 * 426] = 60f // Just below 20 kHz.
        bands.read(fft, gain = 1f, out = out)
        assertTrue(out.dropLast(1).all { it == 0f })
        assertTrue(out.last() > 0f)

        fft.fill(0f)
        fft[2 * 427] = 127f // Above 20 kHz.
        bands.read(fft, gain = 1f, out = out)
        assertTrue(out.all { it == 0f })
    }

    @Test
    fun theSameFrequencyMapsToTheSameBandAtDifferentSamplingRates() {
        fun bandAt(sampleRate: Float): Int {
            val fft = FloatArray(size)
            val bin = (1000f * size / sampleRate).toInt()
            fft[2 * bin + 1] = -64f
            val out = FloatArray(32)
            SpectrumBands(out.size, size, sampleRate).settle(fft, gain = 1f, out = out)
            return out.indices.single { out[it] > 0f }
        }
        assertEquals(bandAt(44_100f), bandAt(sampleRate))
    }

    @Test
    fun gainChangesTheResponseAndTheNoiseFloorStaysStill() {
        val fft = FloatArray(size)
        val out = FloatArray(32)
        fun firstLevel(bin: Float, gain: Float): Float {
            fft[2] = bin
            SpectrumBands(out.size, size, sampleRate).settle(fft, gain, out)
            return out[0]
        }

        assertEquals(0f, firstLevel(0.1f, 2f), 0f)
        assertTrue(firstLevel(8f, 1f) > firstLevel(8f, 0.5f))
        assertEquals(1f, firstLevel(127f, 100f), 0f)
    }

    @Test
    fun kicksStandOutAtLowAndHighLevelsWithoutPinningTheBars() {
        for ((background, kick) in listOf(5 to 12, 36 to 96)) {
            val spectrum = SpectrumBands(count = 32, captureSize = size, samplingRateHz = sampleRate)
            val fft = FloatArray(size)
            val out = FloatArray(32)
            fft[4] = background.toFloat()
            repeat(80) { spectrum.read(fft, gain = 1.1f, out = out) }
            val resting = out.max()

            fft[4] = kick.toFloat()
            spectrum.read(fft, gain = 1.1f, out = out)
            val hit = out.max()
            assertTrue("kick $kick over $background only rose from $resting to $hit", hit - resting > 0.4f)

            spectrum.read(fft, gain = 1.1f, out = out)
            assertTrue("a held $kick should lose its onset accent on the next capture", hit - out.max() >= 0.1f)
            repeat(80) { spectrum.read(fft, gain = 1.1f, out = out) }
            assertTrue(out.max() < hit)
            fft.fill(0f)
            spectrum.read(fft, gain = 1.1f, out = out)
            assertTrue(out.all { it == 0f })
        }
    }

    @Test
    fun aLowSamplingRateStillFillsEveryBand() {
        val fft = FloatArray(size) { 40f }
        val out = FloatArray(32)
        SpectrumBands(out.size, size, 16_000f).settle(fft, gain = 1f, out = out)
        assertTrue(out.all { it > 0f })
    }

    @Test
    fun aToneStandsAtItsOwnBinAtTheHeightOfItsLevel() {
        val bin = 64
        val tone = FloatArray(size) { 0.5f * kotlin.math.sin(2 * Math.PI * bin * it / size).toFloat() }
        val fft = Spectrum(size).of(tone)
        fun height(k: Int) = kotlin.math.hypot(fft[2 * k], fft[2 * k + 1])
        assertEquals(Spectrum.FULL_TONE / 2, height(bin), 0.1f)
        assertTrue((1 until size / 2).filter { it !in bin - 1..bin + 1 }.all { height(it) < 0.01f })
    }
}
