package my.github.MrxSiN.pixellauncherevolved.glance

import android.Manifest
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import android.os.Binder
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Parcel
import android.os.SharedMemory
import android.util.Log

import java.nio.ByteBuffer

import my.github.MrxSiN.pixellauncherevolved.core.AndroidLogger
import my.github.MrxSiN.pixellauncherevolved.focus.FocusProvider

/**
 * What the module's app and the launcher agree on for the music visualizer. The launcher binds
 * [VisualizerService] while a Now playing card with a visualizer is on screen, sends [START] and
 * maps the [SharedMemory] in the reply read-only; the service writes the levels there as they come.
 *
 * Memory, bytes: [SEQUENCE] an Int that grows after each write; [BANDS] levels from [BANDS_AT], low to
 * high frequencies, 0 to 255; [WAVE] waveform points from [WAVE_AT], 128 the middle.
 */
object VisualizerWire {
    const val START = IBinder.FIRST_CALL_TRANSACTION
    const val SEQUENCE = 0
    const val BANDS_AT = 4
    const val BANDS = 32
    const val WAVE_AT = BANDS_AT + BANDS
    const val WAVE = 64
    const val SIZE = WAVE_AT + WAVE
}

/**
 * Reads what the phone is playing (Android's `Visualizer` on the output mix, which needs the
 * Record audio permission; nothing is recorded or kept) and turns it into [VisualizerWire] levels.
 * Runs only while the launcher is bound, which it is only while its card shows; unbinding releases
 * the visualizer. The launcher binds with its own foreground capabilities, which Android needs before
 * a background app may read audio.
 */
class VisualizerService : Service() {

    private var thread: HandlerThread? = null
    private var visualizer: Visualizer? = null
    private var memory: SharedMemory? = null
    private var buffer: ByteBuffer? = null
    private var sequence = 0

    private var edges = IntArray(0)

    private val binder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code != VisualizerWire.START) return super.onTransact(code, data, reply, flags)
            val caller = packageManager.getPackagesForUid(getCallingUid())
            if (caller == null || FocusProvider.LAUNCHER_PACKAGE !in caller) return false
            val shared = synchronized(this@VisualizerService) { start() }
            if (reply != null) {
                if (shared == null) {
                    reply.writeInt(0)
                } else {
                    reply.writeInt(1)
                    shared.writeToParcel(reply, 0)
                }
            }
            return true
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onUnbind(intent: Intent?): Boolean {
        synchronized(this) { release() }
        return false
    }

    override fun onDestroy() {
        synchronized(this) { release() }
        memory?.close()
        memory = null
        super.onDestroy()
    }

    /** The memory the levels go to, with the visualizer running; null without the permission or when Android refuses. */
    private fun start(): SharedMemory? {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return null
        val shared = memory ?: SharedMemory.create("ple-visualizer", VisualizerWire.SIZE).also {
            memory = it
            buffer = it.mapReadWrite()
        }
        if (visualizer != null) return shared
        val worker = thread ?: HandlerThread("ple-visualizer").also { it.start(); thread = it }
        var started = false
        val done = Object()
        Handler(worker.looper).post {
            // Created on the worker, so its captures arrive there.
            runCatching {
                val v = Visualizer(0)
                // The output mix's visualizer is shared: another app (Pixel's Now Playing) may have it
                // running already, and then its capture size is fixed; work with whatever it is.
                if (!v.enabled) runCatching { v.captureSize = Visualizer.getCaptureSizeRange()[1] }
                runCatching { v.scalingMode = Visualizer.SCALING_MODE_NORMALIZED }
                prepare(v.captureSize, v.samplingRate)
                v.enabled = true
                fft = ByteArray(v.captureSize)
                wave = ByteArray(v.captureSize)
                visualizer = v
                started = true
                poller = Handler(worker.looper).also { it.post(poll) }
            }.onFailure { Log.w(AndroidLogger.TAG, "The music visualizer could not start", it) }
            synchronized(done) { done.notifyAll() }
        }
        synchronized(done) { if (!started) done.wait(START_WAIT_MS) }
        return if (started) shared else null
    }

    private fun release() {
        val v = visualizer ?: return
        visualizer = null
        poller?.removeCallbacks(poll)
        poller = null
        thread?.let { Handler(it.looper).post { runCatching { v.enabled = false; v.release() } } }
    }

    /** Band edges, as FFT bin numbers, spaced evenly on a log scale from [LOW_HZ] to [HIGH_HZ]. */
    private fun prepare(captureSize: Int, samplingMilliHz: Int) {
        val bins = captureSize / 2
        val hzPerBin = samplingMilliHz / 1000f / captureSize
        edges = IntArray(VisualizerWire.BANDS + 1) { i ->
            val hz = LOW_HZ * Math.pow(HIGH_HZ / LOW_HZ, i / VisualizerWire.BANDS.toDouble())
            (hz / hzPerBin).toInt().coerceIn(1, bins - 1)
        }
        for (i in 1 until edges.size) if (edges[i] <= edges[i - 1]) edges[i] = (edges[i - 1] + 1).coerceAtMost(bins - 1)
    }

    private var poller: Handler? = null
    private var fft = ByteArray(0)
    private var wave = ByteArray(0)

    /**
     * Reads the visualizer [POLL_MS] apart on the worker. Not a capture listener: Android refuses one
     * (invalid operation) while another app, such as Pixel's Now Playing, already runs the shared
     * output-mix visualizer, but reading it works either way.
     */
    private val poll: Runnable = object : Runnable {
        override fun run() {
            val v = visualizer ?: return
            val out = buffer
            if (out != null && v.getWaveForm(wave) == Visualizer.SUCCESS) {
                // Each point the mean of its stretch of samples (unsigned 8-bit, 128 the middle), not one
                // sample of it, so the line is the sound's shape rather than aliased noise.
                val step = wave.size / VisualizerWire.WAVE
                for (i in 0 until VisualizerWire.WAVE) {
                    var sum = 0
                    for (j in i * step until (i + 1) * step) sum += wave[j].toInt() and 0xFF
                    out.put(VisualizerWire.WAVE_AT + i, (sum / step).toByte())
                }
            }
            if (out != null && v.getFft(fft) == Visualizer.SUCCESS) {
                for (band in 0 until VisualizerWire.BANDS) {
                    var sum = 0f
                    val from = edges[band]
                    val to = maxOf(edges[band + 1], from + 1)
                    for (bin in from until to) {
                        val re = fft[2 * bin].toFloat()
                        val im = fft[2 * bin + 1].toFloat()
                        sum += Math.sqrt((re * re + im * im).toDouble()).toFloat()
                    }
                    // Music has less energy up high; tilt the bands so the treble moves as visibly as the bass.
                    val db = 20f * Math.log10((sum / (to - from) + 1f).toDouble()).toFloat() + band * TILT_DB
                    val level = ((db - FLOOR_DB) / (CEILING_DB - FLOOR_DB)).coerceIn(0f, 1f)
                    out.put(VisualizerWire.BANDS_AT + band, (level * 255f).toInt().toByte())
                }
                out.putInt(VisualizerWire.SEQUENCE, ++sequence)
            }
            poller?.postDelayed(this, POLL_MS)
        }
    }

    private companion object {
        const val START_WAIT_MS = 1_000L
        const val POLL_MS = 33L
        const val TILT_DB = 0.4f
        const val LOW_HZ = 40.0
        const val HIGH_HZ = 14_000.0
        const val FLOOR_DB = 8f
        const val CEILING_DB = 48f
    }
}
