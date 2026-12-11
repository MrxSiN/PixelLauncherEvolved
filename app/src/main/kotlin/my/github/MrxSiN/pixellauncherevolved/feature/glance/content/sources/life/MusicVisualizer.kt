package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.IBinder
import android.os.Parcel
import android.os.SharedMemory
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup

import java.nio.ByteBuffer

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.core.Logger
import my.github.MrxSiN.pixellauncherevolved.glance.VisualizerService
import my.github.MrxSiN.pixellauncherevolved.glance.VisualizerWire

/**
 * The Now playing card's visualizer, drawn from the music actually playing.
 *
 * The card is remote views, which cannot hold a view that draws every frame, so its layout keeps an
 * empty frame ([R.id.glance_music_viz]) and [attach] adds a [VisualizerView] to it from the
 * launcher's At a Glance layout pass. The levels come from this module's app ([VisualizerService]),
 * which holds the Record audio permission Pixel Launcher lacks: it is bound only while a
 * visualizer is on screen, and writes into shared memory the view reads each frame.
 */
object MusicVisualizer {

    const val OFF = "off"
    const val BARS = "bars"
    const val MIRROR = "mirror"
    const val WAVE = "wave"
    const val DOTS = "dots"

    /** Set by the Now playing card; read by the views. */
    @Volatile var style: String = BARS
    @Volatile var darkText = false
    @Volatile private var wanted = false

    private var modulePackage = ""
    private var logger: Logger? = null

    /**
     * Main thread: whether a card with a visualizer is out. When it is, the At a Glance views are
     * searched a few times over the next seconds, as the launcher binds the card's page after the
     * targets arrive and on its own schedule.
     */
    fun want(on: Boolean, modulePackage: String, logger: Logger, main: android.os.Handler) {
        wanted = on
        this.modulePackage = modulePackage
        this.logger = logger
        main.removeCallbacks(search)
        if (on) for (delay in SEARCH_DELAYS) main.postDelayed(search, delay)
    }

    private val search = Runnable { for (owner in watched.keys) attach(owner) }
    private val SEARCH_DELAYS = longArrayOf(100L, 400L, 1_000L, 2_500L)

    private val watched = java.util.WeakHashMap<View, Boolean>()

    /** Main thread, once per At a Glance view: remembered (weakly) for the searches [want] schedules. */
    fun watch(owner: View) {
        watched[owner] = true
    }

    /** Main thread: puts a view in each card frame that has none. */
    fun attach(root: View) {
        if (!wanted) return
        val frame = find(root, R.id.glance_music_viz) as? ViewGroup ?: return
        if (frame.childCount != 0) return
        frame.addView(VisualizerView(frame.context), ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        if (!announced) {
            announced = true
            logger?.info("Music visualizer view added to the Now playing card")
        }
    }

    private var announced = false

    /**
     * The view with [id] under [view]. Not `findViewById`: remote views mark their root as its own id
     * namespace, which `findViewById` does not search inside.
     */
    private fun find(view: View, id: Int): View? {
        if (view.id == id) return view
        if (view !is ViewGroup) return null
        for (i in 0 until view.childCount) find(view.getChildAt(i), id)?.let { return it }
        return null
    }

    // ---- The link to this module's app ------------------------------------------------------

    /** The levels as the module's app writes them; null while not linked. */
    @Volatile var levels: ByteBuffer? = null
        private set

    private var users = 0
    private var context: Context? = null
    private var memory: SharedMemory? = null

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            // The module app starts Android's visualizer before it answers: off the main thread.
            Thread({ link(service) }, "ple-visualizer-link").start()
        }

        override fun onServiceDisconnected(name: ComponentName) = unmap()
    }

    private fun link(service: IBinder) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            if (!service.transact(VisualizerWire.START, data, reply, 0) || reply.readInt() != 1) {
                logger?.warn("The music visualizer is off: this module's app may not read audio (Record audio permission)")
                return
            }
            val shared = SharedMemory.CREATOR.createFromParcel(reply)
            synchronized(this) {
                if (users == 0) return shared.close()
                memory = shared
                levels = shared.mapReadOnly()
                logger?.info("Music visualizer linked to this module's app")
            }
        } catch (e: Exception) {
            logger?.warn("The music visualizer could not link to this module's app", e)
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    /** Main thread: a view came on screen. */
    fun acquire(context: Context) {
        if (users++ > 0) return
        val app = context.applicationContext
        this.context = app
        val intent = Intent().setComponent(ComponentName(modulePackage, VisualizerService::class.java.name))
        val bound = runCatching { app.bindService(intent, connection, Context.BIND_AUTO_CREATE or Context.BIND_INCLUDE_CAPABILITIES) }
            .onFailure { logger?.warn("The music visualizer service could not be bound", it) }.getOrDefault(false)
        if (!bound) {
            users = 0
            this.context = null
        }
    }

    /** Main thread: a view left the screen. */
    fun release() {
        if (users == 0 || --users > 0) return
        runCatching { context?.unbindService(connection) }
        context = null
        unmap()
    }

    private fun unmap() = synchronized(this) {
        levels?.let { SharedMemory.unmap(it) }
        levels = null
        memory?.close()
        memory = null
    }
}

/**
 * Draws [MusicVisualizer.levels] in the chosen style, in Material You's accent and tertiary colours
 * with rounded, springy shapes. Frames run only while it is on screen and the levels move; nothing
 * is allocated per frame.
 */
class VisualizerView(context: Context) : View(context) {

    private val bands = VisualizerWire.BANDS
    private val shown = FloatArray(bands)
    private val wave = FloatArray(VisualizerWire.WAVE)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val density = resources.displayMetrics.density
    private var linked = false
    private var lastSequence = -1
    private var lastChange = 0L

    /** The two ends of the colour run, read again only when the text colour flips. */
    private var inkDark: Boolean? = null
    private var from = 0
    private var to = 0

    private fun color(index: Int, count: Int): Int {
        val dark = MusicVisualizer.darkText
        if (inkDark != dark) {
            inkDark = dark
            from = context.getColor(if (dark) android.R.color.system_accent1_600 else android.R.color.system_accent1_200)
            to = context.getColor(if (dark) android.R.color.system_accent3_600 else android.R.color.system_accent3_200)
        }
        return blend(from, to, if (count <= 1) 0f else index / (count - 1f))
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible && isAttachedToWindow && !linked) {
            linked = true
            MusicVisualizer.acquire(context)
            postInvalidateOnAnimation()
        } else if (!isVisible && linked) {
            linked = false
            MusicVisualizer.release()
        }
    }

    override fun onDetachedFromWindow() {
        if (linked) {
            linked = false
            MusicVisualizer.release()
        }
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val levels = MusicVisualizer.levels
        val now = SystemClock.uptimeMillis()
        var moving = false
        if (levels != null) {
            val sequence = levels.getInt(VisualizerWire.SEQUENCE)
            if (sequence != lastSequence) {
                lastSequence = sequence
                lastChange = now
            }
            val fresh = now - lastChange < STALE_MS
            for (i in 0 until bands) {
                val target = if (fresh) (levels.get(VisualizerWire.BANDS_AT + i).toInt() and 0xFF) / 255f else 0f
                // Quick to rise, slow to fall: the expressive spring of Material's motion, without a per-frame object.
                val k = if (target > shown[i]) RISE else FALL
                shown[i] += (target - shown[i]) * k
                if (shown[i] > 0.01f) moving = true
            }
            for (i in wave.indices) {
                val target = if (fresh) ((levels.get(VisualizerWire.WAVE_AT + i).toInt() and 0xFF) - 128) / 128f else 0f
                wave[i] += (target - wave[i]) * WAVE_EASE
            }
            moving = moving || fresh
        }
        when (MusicVisualizer.style) {
            MusicVisualizer.MIRROR -> bars(canvas, mirror = true)
            MusicVisualizer.WAVE -> wave(canvas)
            MusicVisualizer.DOTS -> dots(canvas)
            else -> bars(canvas, mirror = false)
        }
        // Silent or not linked yet: look again a few times a second rather than every frame.
        if (linked) if (moving) postInvalidateOnAnimation() else postInvalidateDelayed(IDLE_MS)
    }

    /** Rounded pill bars, grouped from the 32 bands to as many as fit at a comfortable width. */
    private fun bars(canvas: Canvas, mirror: Boolean) {
        val w = width.toFloat()
        val h = height.toFloat()
        val gap = 3f * density
        val count = ((w + gap) / (BAR_DP * density + gap)).toInt().coerceIn(4, bands)
        val bar = (w - gap * (count - 1)) / count
        val per = bands / count.toFloat()
        val radius = bar / 2f
        for (i in 0 until count) {
            val level = average((i * per).toInt(), ((i + 1) * per).toInt())
            val height = radius * 2f + (h - radius * 2f) * level
            val left = i * (bar + gap)
            val top = if (mirror) (h - height) / 2f else h - height
            paint.color = color(i, count)
            canvas.drawRoundRect(left, top, left + bar, top + height, radius, radius, paint)
        }
    }

    /**
     * The waveform as one smooth, thick line, rounded at its ends. Loud passages are softly limited
     * (x / (1 + |x|)), so the line bends toward the edges and never runs flat against them.
     */
    private fun wave(canvas: Canvas) {
        val w = width.toFloat()
        val mid = height / 2f
        stroke.strokeWidth = 3.5f * density
        val amp = mid - stroke.strokeWidth
        stroke.color = color(0, 2)
        path.rewind()
        val step = w / (wave.size - 1)
        path.moveTo(0f, mid + soft(wave[0]) * amp)
        for (i in 1 until wave.size) {
            val x0 = (i - 1) * step
            val y0 = mid + soft(wave[i - 1]) * amp
            val x1 = i * step
            val y1 = mid + soft(wave[i]) * amp
            path.quadTo(x0, y0, (x0 + x1) / 2f, (y0 + y1) / 2f)
        }
        canvas.drawPath(path, stroke)
    }

    private fun soft(v: Float): Float {
        val x = v * AMP_BOOST
        return x / (1f + Math.abs(x))
    }

    /**
     * A dot matrix: columns from bass to treble, each filling from the bottom as its band rises, every
     * dot swelling from a small seed to its full size as the level passes it.
     */
    private fun dots(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val target = DOT_DP * density
        val cols = (w / target).toInt().coerceIn(3, bands)
        val rows = (h / target).toInt().coerceAtLeast(1)
        val cellW = w / cols
        val cellH = h / rows
        val max = minOf(cellW, cellH) / 2f - DOT_GAP_DP * density
        val per = bands / cols.toFloat()
        for (c in 0 until cols) {
            val lit = average((c * per).toInt(), ((c + 1) * per).toInt()) * rows
            paint.color = color(c, cols)
            val x = cellW * c + cellW / 2f
            for (r in 0 until rows) {
                val fill = (lit - r).coerceIn(0f, 1f)
                canvas.drawCircle(x, h - cellH * r - cellH / 2f, max * (0.3f + 0.7f * fill), paint)
            }
        }
    }

    private fun average(from: Int, to: Int): Float {
        val end = maxOf(to, from + 1).coerceAtMost(bands)
        var sum = 0f
        for (i in from until end) sum += shown[i]
        return sum / (end - from)
    }

    private companion object {
        const val RISE = 0.55f
        const val FALL = 0.14f
        const val WAVE_EASE = 0.5f
        const val AMP_BOOST = 4f
        const val STALE_MS = 400L
        const val IDLE_MS = 300L
        const val BAR_DP = 6f
        const val DOT_DP = 12f
        const val DOT_GAP_DP = 1.5f

        fun blend(a: Int, b: Int, t: Float): Int {
            fun ch(shift: Int) = (((a shr shift) and 0xFF) + (((b shr shift) and 0xFF) - ((a shr shift) and 0xFF)) * t).toInt() and 0xFF
            return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
    }
}
