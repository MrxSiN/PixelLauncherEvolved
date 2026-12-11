package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.SweepGradient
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
    const val CIRCLE = "circle"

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
        cardShown(main)
    }

    /** Main thread: a music card was published; find its views over the next seconds (see [want]). */
    fun cardShown(main: android.os.Handler) {
        main.removeCallbacks(search)
        for (delay in SEARCH_DELAYS) main.postDelayed(search, delay)
    }

    private val search = Runnable {
        for (owner in watched.keys) {
            attach(owner)
            marquee(owner, restart = false)
        }
    }
    private val SEARCH_DELAYS = longArrayOf(100L, 400L, 1_000L, 2_500L)

    private val watched = java.util.WeakHashMap<View, Boolean>()

    /** Main thread, once per At a Glance view: remembered (weakly) for the searches [want] schedules. */
    fun watch(owner: View) {
        if (watched.put(owner, true) != null) return
        // Back on the home screen (the launcher's window regains focus): long titles scroll once more.
        owner.viewTreeObserver.addOnWindowFocusChangeListener { focused -> if (focused) marquee(owner, restart = true) }
    }

    /**
     * Long titles and artists scroll once (the layout's marquee repeat limit), then rest at their
     * start: when their card shows (a card not yet selected, from the searches) and again on
     * [restart]. Selecting the launcher's own TextView starts its marquee; nothing is built.
     */
    private fun marquee(view: View, restart: Boolean) {
        if (view is android.widget.TextView && (view.id == R.id.glance_music_title || view.id == R.id.glance_music_artist)) {
            if (restart || !view.isSelected) {
                view.isSelected = false
                view.isSelected = true
            }
            return
        }
        if (view !is ViewGroup) return
        for (i in 0 until view.childCount) marquee(view.getChildAt(i), restart)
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
    private var lastFrame = 0L

    /** Radians the wavy lines' ripple has run: steadily, faster as the music grows. */
    private var phase = 0f

    /** How far the visualizer has come in since it was put on the card, 0 to 1 over [ARRIVE_MS]. */
    private var presence = 0f

    /** The two ends of the colour run, read again only when the text colour flips. */
    private var inkDark: Boolean? = null
    private var from = 0
    private var mid = 0
    private var to = 0

    /** The wave's and the ring's gradients, made again only when the size or the colours change. */
    private var shaderKey = 0L
    private var lineShader: Shader? = null
    private var ringShader: Shader? = null

    private fun inks() {
        val dark = MusicVisualizer.darkText
        if (inkDark == dark) return
        inkDark = dark
        from = context.getColor(if (dark) android.R.color.system_accent1_600 else android.R.color.system_accent1_200)
        mid = context.getColor(if (dark) android.R.color.system_accent2_600 else android.R.color.system_accent2_200)
        to = context.getColor(if (dark) android.R.color.system_accent3_600 else android.R.color.system_accent3_200)
        shaderKey = 0L
    }

    private fun color(index: Int, count: Int): Int = blend(from, to, if (count <= 1) 0f else index / (count - 1f))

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
        val now = SystemClock.uptimeMillis()
        // One frame's worth after an idle stretch, not the whole of it.
        val dt = (now - lastFrame).let { if (lastFrame == 0L || it > IDLE_GAP_MS) FRAME_MS else it.toFloat() }
        lastFrame = now
        val reduced = !android.animation.ValueAnimator.areAnimatorsEnabled()
        presence = if (reduced) 1f else minOf(1f, presence + dt / ARRIVE_MS)
        val levels = MusicVisualizer.levels
        var moving = presence < 1f
        var energy = 0f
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
                energy += shown[i]
            }
            moving = moving || fresh
        }
        if (!reduced) phase = (phase + dt / 1000f * (RIPPLE_REST + RIPPLE_ENERGY * energy / bands)) % TWO_PI
        inks()
        val alpha = (255 * minOf(1f, presence * FADE_LEAD)).toInt()
        paint.alpha = alpha
        when (MusicVisualizer.style) {
            MusicVisualizer.MIRROR -> bars(canvas, mirror = true, alpha)
            MusicVisualizer.WAVE -> wave(canvas, alpha)
            MusicVisualizer.DOTS -> dots(canvas, alpha)
            MusicVisualizer.CIRCLE -> circle(canvas, alpha)
            else -> bars(canvas, mirror = false, alpha)
        }
        // The wavy styles keep their gentle ripple running; the others look again a few times a second when silent.
        val wavy = MusicVisualizer.style == MusicVisualizer.WAVE || MusicVisualizer.style == MusicVisualizer.CIRCLE
        if (linked) if (moving || (wavy && !reduced)) postInvalidateOnAnimation() else postInvalidateDelayed(IDLE_MS)
    }

    /**
     * How much of the visualizer stands at [along] (0 the bass end, 1 the treble end) as it comes in:
     * a sweep from the bass, each part easing up (smoothstep), so it rises as one even stroke.
     */
    private fun reveal(along: Float): Float {
        val t = ((presence - along * SWEEP) / (1f - SWEEP)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** Rounded pill bars, grouped from the 32 bands to as many as fit at a comfortable width. */
    private fun bars(canvas: Canvas, mirror: Boolean, alpha: Int) {
        val w = width.toFloat()
        val h = height.toFloat()
        val gap = 3f * density
        val count = ((w + gap) / (BAR_DP * density + gap)).toInt().coerceIn(4, bands)
        val bar = (w - gap * (count - 1)) / count
        val per = bands / count.toFloat()
        val radius = bar / 2f
        for (i in 0 until count) {
            val along = if (count <= 1) 0f else i / (count - 1f)
            val shown = reveal(along)
            if (shown <= 0f) continue
            val level = average((i * per).toInt(), ((i + 1) * per).toInt())
            val height = (radius * 2f + (h - radius * 2f) * level) * shown
            val left = i * (bar + gap)
            val top = if (mirror) (h - height) / 2f else h - height
            paint.color = color(i, count)
            paint.alpha = alpha
            canvas.drawRoundRect(left, top, left + bar, top + height, radius, radius, paint)
        }
    }

    /**
     * Material's wavy line, as on the lock screen (PixelLockScreenEvolved): a ripple of a fixed
     * [WAVELENGTH_DP] running along the line, a gentle wiggle in quiet passages, each part as tall as
     * its bands are loud, the bass on the left, narrowing to a point at the treble end.
     */
    private fun wave(canvas: Canvas, alpha: Int) {
        val w = width.toFloat()
        val cy = height / 2f
        stroke.strokeWidth = WAVE_STROKE_DP * density
        val start = stroke.strokeWidth / 2f
        val length = w - stroke.strokeWidth
        val tall = cy - stroke.strokeWidth
        val quiet = QUIET_DP * density
        val wavelength = WAVELENGTH_DP * density
        val steps = (length / (WAVE_STEP_DP * density)).toInt().coerceAtLeast(2)
        path.rewind()
        for (k in 0..steps) {
            val along = k.toFloat() / steps
            val out = length * along
            val amplitude = (quiet + (tall - quiet) * level(along)) * taper(along) * reveal(along)
            val y = cy + amplitude * Math.sin((TWO_PI * out / wavelength - phase).toDouble()).toFloat()
            if (k == 0) path.moveTo(start + out, y) else path.lineTo(start + out, y)
        }
        shaders()
        stroke.shader = lineShader
        stroke.alpha = alpha
        canvas.drawPath(path, stroke)
    }

    /**
     * Material's circular wavy indicator, as round the lock screen's sensor: a ripple running round a
     * ring, taller where its band is louder, mirrored about the top (the bass meets itself there, the
     * treble at the bottom).
     */
    private fun circle(canvas: Canvas, alpha: Int) {
        val cx = width / 2f
        val cy = height / 2f
        stroke.strokeWidth = RING_STROKE_DP * density
        val outer = minOf(cx, cy) - stroke.strokeWidth
        val quiet = QUIET_DP * density
        val swing = outer * RING_SWING
        val middle = outer - swing - quiet
        val waves = maxOf(MIN_WAVES, Math.round(TWO_PI * middle / (RING_WAVELENGTH_DP * density)))
        val steps = maxOf(24, (TWO_PI * middle / (WAVE_STEP_DP * density)).toInt())
        path.rewind()
        for (i in 0..steps) {
            val angle = TWO_PI * i / steps
            val along = (angle / PI_F).let { if (it <= 1f) it else 2f - it }
            val amplitude = (quiet + swing * level(along)) * reveal(along)
            val r = middle + amplitude * Math.sin((waves * angle - phase).toDouble()).toFloat()
            val x = cx + r * Math.sin(angle.toDouble()).toFloat()
            val y = cy - r * Math.cos(angle.toDouble()).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        shaders()
        stroke.shader = ringShader
        stroke.alpha = alpha
        canvas.drawPath(path, stroke)
    }

    /** The gradients for this size and these colours: across the line, and round the ring. */
    private fun shaders() {
        val key = (width.toLong() shl 40) xor (height.toLong() shl 20) xor from.toLong() xor (to.toLong() shl 8)
        if (key == shaderKey && lineShader != null) return
        shaderKey = key
        lineShader = LinearGradient(0f, 0f, width.toFloat(), 0f, intArrayOf(from, mid, to), null, Shader.TileMode.CLAMP)
        ringShader = SweepGradient(width / 2f, height / 2f, intArrayOf(from, mid, to, mid, from), null).apply {
            // SweepGradient starts at 3 o'clock; turn it so the bass colour sits at the top.
            setLocalMatrix(android.graphics.Matrix().apply { setRotate(-90f, width / 2f, height / 2f) })
        }
    }

    /**
     * A dot matrix: columns from bass to treble, each filling from the bottom as its band rises, every
     * dot swelling from a small seed to its full size as the level passes it.
     */
    private fun dots(canvas: Canvas, alpha: Int) {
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
            val shown = reveal(if (cols <= 1) 0f else c / (cols - 1f))
            if (shown <= 0f) continue
            val lit = average((c * per).toInt(), ((c + 1) * per).toInt()) * rows
            paint.color = color(c, cols)
            paint.alpha = alpha
            val x = cellW * c + cellW / 2f
            for (r in 0 until rows) {
                val fill = (lit - r).coerceIn(0f, 1f)
                canvas.drawCircle(x, h - cellH * r - cellH / 2f, max * (0.3f + 0.7f * fill) * shown, paint)
            }
        }
    }

    /** The smoothed level at [along] the bands, 0 the lowest and 1 the highest, interpolated. */
    private fun level(along: Float): Float {
        val x = along.coerceIn(0f, 1f) * (bands - 1)
        val i = x.toInt().coerceIn(0, bands - 2)
        return shown[i] + (shown[i + 1] - shown[i]) * (x - i)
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
        const val STALE_MS = 400L
        const val IDLE_MS = 300L
        const val IDLE_GAP_MS = 100L
        const val FRAME_MS = 16f
        const val BAR_DP = 6f
        const val DOT_DP = 12f
        const val DOT_GAP_DP = 1.5f
        const val TWO_PI = (Math.PI * 2).toFloat()
        const val PI_F = Math.PI.toFloat()

        /** Material's wavy line, as on the lock screen: its wavelength, its wiggle in silence, its step. */
        const val WAVELENGTH_DP = 28f
        const val RING_WAVELENGTH_DP = 14f
        const val QUIET_DP = 2.5f
        const val WAVE_STEP_DP = 1.5f
        const val WAVE_STROKE_DP = 3.5f
        const val RING_STROKE_DP = 3f
        const val MIN_WAVES = 6

        /** How far the ring swings out and in at full level, as a share of its radius: Material keeps its waves low. */
        const val RING_SWING = 0.16f
        const val TAPER = 0.35f

        /** The ripple's speed in radians a second: at rest, plus this much at full level. */
        const val RIPPLE_REST = 4f
        const val RIPPLE_ENERGY = 6f

        /** Coming in: [ARRIVE_MS] for the whole sweep, [SWEEP] of it the front running from bass to treble. */
        const val ARRIVE_MS = 650f
        const val SWEEP = 0.6f
        const val FADE_LEAD = 1.6f

        /** All of the line at the bass end, narrowing to a point at the treble end. */
        fun taper(along: Float): Float = Math.pow(Math.cos(Math.PI / 2 * along).coerceAtLeast(0.0), TAPER.toDouble()).toFloat()

        fun blend(a: Int, b: Int, t: Float): Int {
            fun ch(shift: Int) = (((a shr shift) and 0xFF) + (((b shr shift) and 0xFF) - ((a shr shift) and 0xFF)) * t).toInt() and 0xFF
            return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
    }
}
