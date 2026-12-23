package my.github.MrxSiN.pixellauncherevolved.visualizer

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import android.os.SharedMemory

import java.nio.ByteBuffer
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

import my.github.MrxSiN.pixellauncherevolved.bridge.VisualizerWire
import my.github.MrxSiN.pixellauncherevolved.core.Logger
import my.github.MrxSiN.pixellauncherevolved.core.Reflect

/**
 * The spectrum of the media playing now, for the launcher's music visualizer, without the microphone:
 * a copy of what players send to the output, looped back by an audio policy of SystemUI's own
 * (`AudioPolicy`, a SystemApi; SystemUI holds MODIFY_AUDIO_ROUTING and CAPTURE_AUDIO_OUTPUT), which
 * plays on as it did. `android.media.audiofx.Visualizer` is held to the microphone's permission and
 * app op, which is why it is not used.
 *
 * The framework allows this only as 16 kHz mono ([RATE_HZ]), so the spectrum ends at 8 kHz. The sound
 * is analysed in a window that is overwritten as it goes, in this process: nothing of it is kept,
 * written or sent.
 *
 * It opens, reads and closes on a thread of its own, as registering a policy takes tens of
 * milliseconds, one capture after another. It ends once the launcher no longer wants the levels
 * ([VisualizerWire.WANTED]) or its process has died.
 */
internal class PlaybackCapture(private val context: Context, private val logger: Logger) {

    /** Hears what plays for the launcher behind [link], on the capture thread. */
    fun listen(link: IBinder) = THREAD.execute {
        try {
            serve(link)
        } catch (error: Throwable) {
            logger.warn("Music visualizer could not hear what plays", error)
        }
    }

    private fun serve(link: IBinder) {
        val launcher = Launcher()
        link.linkToDeath(launcher, 0)
        try {
            val shared = take(link) ?: return
            try {
                check(shared.size >= VisualizerWire.SIZE) { "The visualizer's memory is ${shared.size} bytes" }
                val buffer = shared.mapReadWrite()
                try {
                    if (buffer.getInt(VisualizerWire.WANTED) != 0) capture(buffer, launcher)
                } finally {
                    SharedMemory.unmap(buffer)
                }
            } finally {
                shared.close()
            }
        } finally {
            link.unlinkToDeath(launcher, 0)
        }
    }

    /** The launcher's memory, or null when its card has gone already. */
    private fun take(link: IBinder): SharedMemory? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            if (!link.transact(VisualizerWire.TAKE, data, reply, 0) || reply.readInt() != 1) return null
            return SharedMemory.CREATOR.createFromParcel(reply)
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun capture(out: ByteBuffer, launcher: Launcher) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY)
        val audio = context.getSystemService(AudioManager::class.java)
        val mix = Api.mix()
        val policy = Api.policy(context, mix)
        check(Api.register.invoke(audio, policy) == REGISTERED) { "The audio policy was refused" }
        try {
            val record = Api.sink.invoke(policy, mix) as? AudioRecord ?: error("The audio policy gave no recorder")
            try {
                record.startRecording()
                check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "The recorder did not start" }
                logger.info("Music visualizer hearing what plays")
                analyse(record, out, launcher)
            } finally {
                record.release()
            }
        } finally {
            Api.unregister.invoke(audio, policy)
            logger.info("Music visualizer stopped listening")
        }
    }

    /** Slides a [WINDOW] over the sound by [HOP] at a time and writes the levels of each into [out]. */
    private fun analyse(record: AudioRecord, out: ByteBuffer, launcher: Launcher) {
        val hop = ShortArray(HOP)
        val window = FloatArray(WINDOW)
        val spectrum = Spectrum(WINDOW)
        val bands = SpectrumBands(VisualizerWire.BANDS, WINDOW, RATE_HZ.toFloat())
        val next = FloatArray(VisualizerWire.BANDS)
        var sequence = out.getInt(VisualizerWire.SEQUENCE)
        while (!launcher.died && out.getInt(VisualizerWire.WANTED) != 0) {
            var filled = 0
            while (filled < HOP) {
                val read = record.read(hop, filled, HOP - filled)
                check(read > 0) { "The recorder stopped with $read" }
                filled += read
            }
            window.copyInto(window, 0, HOP, WINDOW)
            for (i in 0 until HOP) window[WINDOW - HOP + i] = hop[i] / FULL_SCALE
            bands.read(spectrum.of(window), GAIN, next)
            for (i in next.indices) out.put(VisualizerWire.BANDS_AT + i, (next[i] * 255f).toInt().toByte())
            // After the levels, so the launcher that sees it sees them.
            out.putInt(VisualizerWire.SEQUENCE, ++sequence)
        }
    }

    private class Launcher : IBinder.DeathRecipient {
        @Volatile var died = false
            private set

        override fun binderDied() {
            died = true
        }
    }

    /** The framework's audio policy members, all SystemApi. */
    private object Api {
        private const val PACKAGE = "android.media.audiopolicy"
        private val rule = Class.forName("$PACKAGE.AudioMixingRule")
        private val ruleBuilder = Class.forName("$PACKAGE.AudioMixingRule\$Builder")
        private val mix = Class.forName("$PACKAGE.AudioMix")
        private val mixBuilder = Class.forName("$PACKAGE.AudioMix\$Builder")
        private val policy = Class.forName("$PACKAGE.AudioPolicy")
        private val policyBuilder = Class.forName("$PACKAGE.AudioPolicy\$Builder")
        val register = Reflect.methodOrThrow(AudioManager::class.java, "registerAudioPolicy", policy)
        val unregister = Reflect.methodOrThrow(AudioManager::class.java, "unregisterAudioPolicy", policy)
        val sink = Reflect.methodOrThrow(policy, "createAudioRecordSink", mix)

        /** What media players play, looped back while it is still rendered. */
        fun mix(): Any {
            val int = Int::class.javaPrimitiveType!!
            val usage = constant(rule, "RULE_MATCH_ATTRIBUTE_USAGE")
            val rules = ruleBuilder.getConstructor().newInstance()
            for (played in USAGES) {
                Reflect.methodOrThrow(ruleBuilder, "addRule", AudioAttributes::class.java, int)
                    .invoke(rules, AudioAttributes.Builder().setUsage(played).build(), usage)
            }
            Reflect.methodOrThrow(ruleBuilder, "allowPrivilegedPlaybackCapture", Boolean::class.javaPrimitiveType!!).invoke(rules, true)
            val builder = mixBuilder.getConstructor(rule).newInstance(Reflect.methodOrThrow(ruleBuilder, "build").invoke(rules))
            val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE_HZ)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO).build()
            Reflect.methodOrThrow(mixBuilder, "setFormat", AudioFormat::class.java).invoke(builder, format)
            Reflect.methodOrThrow(mixBuilder, "setRouteFlags", int).invoke(builder, constant(mix, "ROUTE_FLAG_LOOP_BACK_RENDER"))
            return Reflect.methodOrThrow(mixBuilder, "build").invoke(builder)!!
        }

        fun policy(context: Context, of: Any): Any {
            val builder = policyBuilder.getConstructor(Context::class.java).newInstance(context)
            Reflect.methodOrThrow(policyBuilder, "addMix", mix).invoke(builder, of)
            return Reflect.methodOrThrow(policyBuilder, "build").invoke(builder)!!
        }

        private fun constant(owner: Class<*>, name: String): Int =
            (Reflect.exactField(owner, name) ?: throw NoSuchFieldException("${owner.name}.$name")).getInt(null)
    }

    private companion object {
        /** `AudioManager.SUCCESS`, a SystemApi constant. */
        const val REGISTERED = 0

        /** The most the framework hands a privileged capture: `AudioMix`'s PRIVILEDGED_CAPTURE_MAX_SAMPLE_RATE. */
        const val RATE_HZ = 16_000

        /** 64 ms, for bins 16 Hz wide that tell a kick from a bass line, moved on 16 ms at a time, about a frame. */
        const val WINDOW = 1024
        const val HOP = 256
        const val FULL_SCALE = 32_768f

        /** How lively the levels are: Pixel Lockscreen Evolved's Balanced. */
        const val GAIN = 1.1f

        /** A player that never says what it plays counts as media, as the system counts it. */
        val USAGES = intArrayOf(AudioAttributes.USAGE_MEDIA, AudioAttributes.USAGE_UNKNOWN, AudioAttributes.USAGE_GAME)

        /** One thread, gone soon after the last capture. */
        val THREAD = ThreadPoolExecutor(0, 1, 5, TimeUnit.SECONDS, LinkedBlockingQueue()) { Thread(it, "PLE-music").apply { isDaemon = true } }
    }
}

/**
 * The Fourier transform of [size] samples, a power of two, under a Hann window, written as [SpectrumBands] reads it:
 * DC and Nyquist, then a real and imaginary pair per bin, a full-scale tone standing [FULL_TONE] tall.
 */
internal class Spectrum(private val size: Int) {
    private val hann = FloatArray(size) { (0.5 - 0.5 * cos(2 * PI * it / size)).toFloat() * 4f * FULL_TONE / size }
    private val cosines = FloatArray(size / 2) { cos(2 * PI * it / size).toFloat() }
    private val sines = FloatArray(size / 2) { sin(2 * PI * it / size).toFloat() }
    private val bits = Integer.numberOfTrailingZeros(size)
    private val re = FloatArray(size)
    private val im = FloatArray(size)
    private val out = FloatArray(size)

    init {
        require(size > 1 && Integer.bitCount(size) == 1) { "$size is not a power of two" }
    }

    /** The spectrum of [samples], -1 to 1 each; the same array every call. */
    fun of(samples: FloatArray): FloatArray {
        for (i in 0 until size) {
            re[Integer.reverse(i) ushr (Int.SIZE_BITS - bits)] = samples[i] * hann[i]
        }
        im.fill(0f)
        var half = 1
        while (half < size) {
            val turn = size / (2 * half)
            for (start in 0 until size step 2 * half) {
                for (k in 0 until half) {
                    val c = cosines[k * turn]
                    val s = sines[k * turn]
                    val a = start + k
                    val b = a + half
                    val x = re[b] * c + im[b] * s
                    val y = im[b] * c - re[b] * s
                    re[b] = re[a] - x
                    im[b] = im[a] - y
                    re[a] += x
                    im[a] += y
                }
            }
            half *= 2
        }
        out[0] = re[0]
        out[1] = re[size / 2]
        for (k in 1 until size / 2) {
            out[2 * k] = re[k]
            out[2 * k + 1] = im[k]
        }
        return out
    }

    companion object {
        const val FULL_TONE = 128f
    }
}
