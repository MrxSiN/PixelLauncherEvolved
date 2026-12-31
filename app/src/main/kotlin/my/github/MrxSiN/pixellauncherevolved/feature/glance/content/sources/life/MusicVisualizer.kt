package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.SweepGradient
import android.os.Binder
import android.os.Bundle
import android.os.Parcel
import android.os.SharedMemory
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup

import java.nio.ByteBuffer

import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.bridge.Bridge
import my.github.MrxSiN.pixellauncherevolved.bridge.VisualizerWire
import my.github.MrxSiN.pixellauncherevolved.core.Logger
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScenes

/**
 * The Now playing card's visualizer, drawn from the music actually playing.
 *
 * The card is remote views, which cannot hold a view that draws every frame, so its layout keeps an
 * empty frame ([R.id.glance_music_viz]) and [attach] adds a [VisualizerView] to it from the
 * launcher's At a Glance layout pass. The levels come from SystemUI, which can hear what plays
 * without the microphone and Pixel Launcher cannot ([VisualizerWire]): it is asked only while a
 * visualizer is on screen, and writes into shared memory the view reads each frame.
 */
object MusicVisualizer {

    const val OFF = "off"
    const val BARS = "bars"
    const val MIRROR = "mirror"
    const val WAVE = "wave"
    const val DOTS = "dots"
    const val CIRCLE = "circle"
    const val BLOOM = "bloom"
    const val SPECTRUM = "spectrum"
    const val RING_BARS = "ring_bars"

    /** Whether [style] is round, so its frame is a square rather than a wide strip. */
    fun round(style: String): Boolean = style == CIRCLE || style == BLOOM || style == RING_BARS

    /** Set by the Now playing card; read by the views. */
    @Volatile var style: String = BARS
    @Volatile var darkText = false
    @Volatile private var wanted = false

    private var logger: Logger? = null

    /**
     * Main thread: whether a card with a visualizer is out. When it is, the At a Glance views are
     * searched a few times over the next seconds, as the launcher binds the card's page after the
     * targets arrive and on its own schedule.
     */
    fun want(on: Boolean, logger: Logger, main: android.os.Handler) {
        wanted = on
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
        // Every layout pass comes here: a frame already holding its view, still under [root], ends it
        // without walking the views.
        val known = frames[root]
        if (known != null && known.childCount != 0 && known.isAttachedToWindow && under(known, root)) return
        val frame = find(root, R.id.glance_music_viz) as? ViewGroup ?: return
        frames[root] = frame
        if (frame.childCount != 0) return
        GlanceScenes.put(frame, VisualizerView(frame.context))
        if (!announced) {
            announced = true
            logger?.info("Music visualizer view added to the Now playing card")
        }
    }

    /** Main thread: fills the visualizer frame of a music card shown in Settings; a [demo] moves by itself, without any sound read. */
    fun fill(card: View, demo: Boolean) {
        val frame = find(card, R.id.glance_music_viz) as? ViewGroup ?: return
        if (frame.visibility == View.VISIBLE && frame.childCount == 0) GlanceScenes.put(frame, VisualizerView(frame.context, demo))
    }

    private var announced = false

    /** The frame last found under each At a Glance view (weakly). */
    private val frames = java.util.WeakHashMap<View, ViewGroup>()

    private fun under(view: View, root: View): Boolean {
        var parent = view.parent
        while (parent != null) {
            if (parent === root) return true
            parent = parent.parent
        }
        return false
    }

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

    // ---- The link to SystemUI ---------------------------------------------------------------

    /** The levels as SystemUI writes them; null while no visualizer is on screen. */
    @Volatile var levels: ByteBuffer? = null
        private set

    /** The view last on screen, which one built in its place carries on from. Main thread. */
    internal var last = java.lang.ref.WeakReference<VisualizerView>(null)

    private val drop = Runnable { if (users == 0) close() }
    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

    private var users = 0
    private var worker: android.os.Handler? = null
    private var context: Context? = null
    private var link: Link? = null
    private var answering = false

    /**
     * What SystemUI is handed to ask for the memory with, one per time on screen. [release] and a
     * late [VisualizerWire.TAKE] on a binder thread take the same lock, so a closed memory is never
     * written to a reply.
     */
    private class Link(private val memory: SharedMemory) : Binder() {
        private var released = false

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code != VisualizerWire.TAKE || reply == null) return super.onTransact(code, data, reply, flags)
            synchronized(this) {
                if (released) {
                    reply.writeInt(0)
                } else {
                    reply.writeInt(1)
                    memory.writeToParcel(reply, 0)
                }
            }
            return true
        }

        fun release() = synchronized(this) {
            released = true
            memory.close()
        }
    }

    /** Main thread: a view came on screen. */
    fun acquire(context: Context) {
        main.removeCallbacks(drop)
        if (users++ > 0 || levels != null) return
        val app = context.applicationContext
        runCatching {
            val memory = SharedMemory.create("ple-visualizer", VisualizerWire.SIZE)
            levels = memory.mapReadWrite().apply { putInt(VisualizerWire.WANTED, 1) }
            link = Link(memory)
            this.context = app
            worker = GlanceWorker.acquire()
            ask()
            answerSystemUi(app)
        }.onFailure { logger?.warn("The music visualizer could not be set up", it) }
    }

    /** Main thread: a view left the screen. The link stays a moment, for a view built in its place. */
    fun release() {
        if (users == 0 || --users > 0) return
        main.postDelayed(drop, GlanceScenes.REBUILT_MS)
    }

    private fun close() {
        levels?.let {
            it.putInt(VisualizerWire.WANTED, 0)
            SharedMemory.unmap(it)
        }
        levels = null
        link?.release()
        link = null
        context = null
        if (worker != null) {
            worker = null
            GlanceWorker.release(this)
        }
    }

    /** Asks SystemUI to listen, off the main thread. */
    private fun ask() {
        val context = context ?: return
        val link = link ?: return
        worker?.post {
            val intent = Intent(Bridge.VISUALIZER)
                .setPackage(Bridge.SYSTEM_UI_PACKAGE)
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                .putExtras(Bundle().apply { putBinder(Bridge.EXTRA_LINK, link) })
            runCatching { context.sendBroadcast(intent) }
                .onFailure { logger?.warn("SystemUI could not be asked for the music visualizer", it) }
        }
    }

    /** SystemUI restarts on its own sometimes ([Bridge.ASK]): a card on screen then asks again. Registered once. */
    private fun answerSystemUi(context: Context) {
        if (answering) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = ask()
        }
        context.registerReceiver(receiver, IntentFilter(Bridge.ASK), Bridge.PERMISSION, null, Context.RECEIVER_EXPORTED)
        answering = true
    }
}

/**
 * Draws [MusicVisualizer.levels] in the chosen style, in Material You's accent and tertiary colours
 * with rounded, springy shapes. Frames run only while it is on screen and the levels move; nothing
 * is allocated per frame.
 */
class VisualizerView(context: Context, private val demo: Boolean = false) : View(context) {

    private val bands = VisualizerWire.BANDS
    private val shown = FloatArray(bands)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

    /** The spectrum's peak caps, one per column; the circular bars' ends; how far Bloom has turned, in radians. */
    private val peaks = VisualizerPeaks(bands)
    private val lines = FloatArray(MAX_RING_BARS * 4)
    private var drift = 0f
    private val density = resources.displayMetrics.density
    private var linked = false
    private var lastSequence = -1
    private var lastChange = 0L
    private var lastFrame = 0L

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

    private var leftAt = 0L

    /** Goes on from the view this one was built to replace, rather than coming in again. */
    private fun carryOn() {
        val last = MusicVisualizer.last.get()
        MusicVisualizer.last = java.lang.ref.WeakReference(this)
        if (last == null || last === this || !last.linked && SystemClock.uptimeMillis() - last.leftAt > GlanceScenes.REBUILT_MS) return
        last.shown.copyInto(shown)
        presence = last.presence
        drift = last.drift
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible && isAttachedToWindow && !linked) {
            carryOn()
            linked = true
            if (!demo) MusicVisualizer.acquire(context)
            postInvalidateOnAnimation()
        } else if (!isVisible && linked) {
            linked = false
            leftAt = SystemClock.uptimeMillis()
            if (!demo) MusicVisualizer.release()
        }
    }

    override fun onDetachedFromWindow() {
        if (linked) {
            linked = false
            leftAt = SystemClock.uptimeMillis()
            if (!demo) MusicVisualizer.release()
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
        val levels = if (demo) null else MusicVisualizer.levels
        var moving = presence < 1f
        if (demo) {
            // A made-up beat: two slow waves running through the bands, still when animations are off.
            val at = if (reduced) 0f else now % DEMO_MS / DEMO_MS.toFloat() * TWO_PI
            for (i in 0 until bands) shown[i] = 0.5f + 0.28f * kotlin.math.sin(at * 3 + i * 0.9f) + 0.2f * kotlin.math.sin(at * 7 - i * 1.7f)
            moving = moving || !reduced
        }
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
            moving = moving || fresh
        }
        inks()
        val alpha = (255 * minOf(1f, presence * FADE_LEAD)).toInt()
        paint.alpha = alpha
        when (MusicVisualizer.style) {
            MusicVisualizer.MIRROR -> bars(canvas, mirror = true, alpha)
            MusicVisualizer.WAVE -> wave(canvas, alpha)
            MusicVisualizer.DOTS -> dots(canvas, alpha)
            MusicVisualizer.CIRCLE -> circle(canvas, alpha)
            // Bloom turns only while the music moves, so silence is as still as in the other styles.
            MusicVisualizer.BLOOM -> bloom(canvas, alpha, if (moving && !reduced) dt else 0f)
            // Frames go on while a peak is still falling.
            MusicVisualizer.SPECTRUM -> if (spectrum(canvas, alpha, dt, reduced)) moving = true
            MusicVisualizer.RING_BARS -> ringBars(canvas, alpha)
            else -> bars(canvas, mirror = false, alpha)
        }
        // Silent or not linked yet: look again a few times a second rather than every frame.
        if (linked) if (moving) postInvalidateOnAnimation() else postInvalidateDelayed(IDLE_MS)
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
        val gap = BAR_GAP_DP * density
        val count = columns(w, gap)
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

    /** How many pill columns fit [width] at a comfortable width, [gap] apart. */
    private fun columns(width: Float, gap: Float): Int = ((width + gap) / (BAR_DP * density + gap)).toInt().coerceIn(4, bands)

    /**
     * An analyser: the bars' columns as stacks of pill segments, brighter the higher, the floor one always lit, and
     * over each a peak cap that holds where the column reached and then falls. True while a cap is still falling.
     */
    private fun spectrum(canvas: Canvas, alpha: Int, dt: Float, reduced: Boolean): Boolean {
        val w = width.toFloat()
        val h = height.toFloat()
        val gap = BAR_GAP_DP * density
        val count = columns(w, gap)
        val bar = (w - gap * (count - 1)) / count
        val per = bands / count.toFloat()
        val segmentGap = SEGMENT_GAP_DP * density
        val pitch = SEGMENT_DP * density + segmentGap
        // One slot above the columns is left for the cap of a full one.
        val rows = VisualizerPeaks.segmentCount(h - pitch, pitch)
        val step = h / (rows + 1)
        val tall = step - segmentGap
        var falling = false
        for (i in 0 until count) {
            val along = if (count <= 1) 0f else i / (count - 1f)
            val level = average((i * per).toInt(), ((i + 1) * per).toInt())
            if (peaks.step(i, level, dt, reduced)) falling = true
            val shown = reveal(along)
            val lit = (VisualizerPeaks.litSegments(level, rows) * shown).roundToInt()
            if (lit == 0) continue
            val left = i * (bar + gap)
            paint.color = color(i, count)
            for (row in 0 until lit) {
                paint.alpha = (alpha * (SEGMENT_ALPHA + (1f - SEGMENT_ALPHA) * row / rows)).toInt()
                pill(canvas, left, h - row * step, bar, tall)
            }
            paint.alpha = alpha
            val cap = maxOf(lit.toFloat(), peaks.at[i] * rows * shown)
            pill(canvas, left, h - cap * step, bar, tall * CAP_SHARE)
        }
        return falling
    }

    private fun pill(canvas: Canvas, left: Float, bottom: Float, width: Float, height: Float) {
        val radius = minOf(width, height) / 2f
        canvas.drawRoundRect(left, bottom - height, left + width, bottom, radius, radius, paint)
    }

    /**
     * Three translucent cookies layered on one centre, back to front: the bass a big one of few scallops, the mids,
     * the treble a small one of many, each swelling and deepening with its own bands. [step] ms turn each against
     * its neighbour, faster as the music grows.
     */
    private fun bloom(canvas: Canvas, alpha: Int, step: Float) {
        // Each layer turns a whole number of times per turn of the drift, so wrapping it is unseen.
        drift = (drift + step / 1000f * (DRIFT_REST + DRIFT_ENERGY * average(0, bands))) % TWO_PI
        val cx = width / 2f
        val cy = height / 2f
        val outer = minOf(cx, cy)
        for (k in BLOOM_LOBES.indices) {
            var level = 0f
            for (b in BLOOM_BANDS[k] until BLOOM_BANDS[k + 1]) level = maxOf(level, shown[b])
            val crest = outer * (BLOOM_REST + (BLOOM_LOBES.size - 1 - k) * BLOOM_SPREAD + BLOOM_SWELL * level)
            val depth = outer * (BLOOM_LOBE_DEPTH + BLOOM_LOBE_DEEPEN * level) * BLOOM_DEPTH[k]
            val lobes = BLOOM_LOBES[k]
            val steps = lobes * LOBE_STEPS
            path.rewind()
            for (i in 0 until steps) {
                val angle = TWO_PI * i / steps
                val along = minOf(angle, TWO_PI - angle) / (TWO_PI / 2f)
                val r = (crest - depth * (1f - softLobe(lobes * (angle - BLOOM_TURNS[k] * drift)))) * reveal(along)
                val x = cx + r * sin(angle)
                val y = cy - r * cos(angle)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            paint.color = when (k) {
                0 -> to
                1 -> mid
                else -> from
            }
            paint.alpha = (alpha * BLOOM_ALPHA[k]).toInt()
            canvas.drawPath(path, paint)
        }
    }

    /** Pill bars standing out from an inner ring, mirrored about its top: the bass meets itself there, the treble below. */
    private fun ringBars(canvas: Canvas, alpha: Int) {
        val cx = width / 2f
        val cy = height / 2f
        stroke.strokeWidth = RING_BAR_DP * density
        val outer = minOf(cx, cy)
        val inner = outer * RING_BARS_INNER
        // Half a stroke: the shortest bar, and the room its round cap takes past a bar's end.
        val cap = stroke.strokeWidth / 2f
        val reach = outer - inner - cap
        // An even number, so the two halves mirror.
        val n = ((TWO_PI * inner / (RING_BAR_PITCH_DP * density)).toInt() / 2 * 2).coerceIn(MIN_RING_BARS, MAX_RING_BARS)
        val half = n / 2
        var j = 0
        for (i in 0 until n) {
            val along = (if (i < half) i else n - 1 - i).toFloat() / (half - 1)
            val shown = reveal(along)
            if (shown <= 0f) continue
            val angle = TWO_PI * (i + 0.5f) / n
            val x = sin(angle)
            val y = -cos(angle)
            val length = maxOf(cap, reach * level(along)) * shown
            lines[j++] = cx + x * inner
            lines[j++] = cy + y * inner
            lines[j++] = cx + x * (inner + length)
            lines[j++] = cy + y * (inner + length)
        }
        shaders()
        stroke.shader = ringShader
        stroke.alpha = alpha
        canvas.drawLines(lines, 0, j, stroke)
    }

    /**
     * The spectrum as one smooth line rising from a baseline at the bottom, as the bars stand, read as
     * a frequency response: 20 Hz on the left to 8 kHz on the right on a log scale, its height at each
     * point the level of the band there. In silence it is a straight line.
     */
    private fun wave(canvas: Canvas, alpha: Int) {
        val w = width.toFloat()
        stroke.strokeWidth = WAVE_STROKE_DP * density
        val start = stroke.strokeWidth / 2f
        val length = w - stroke.strokeWidth
        val base = height - stroke.strokeWidth / 2f
        val tall = base - stroke.strokeWidth / 2f
        val steps = (length / (WAVE_STEP_DP * density)).toInt().coerceAtLeast(2)
        path.rewind()
        for (k in 0..steps) {
            val along = k.toFloat() / steps
            val y = base - tall * level(along) * reveal(along)
            if (k == 0) path.moveTo(start, y) else path.lineTo(start + length * along, y)
        }
        shaders()
        stroke.shader = lineShader
        stroke.alpha = alpha
        canvas.drawPath(path, stroke)
    }

    /**
     * The spectrum round a ring: the bass at the top, the treble at the bottom, the same on both
     * sides so it has no seam, each point as far out as its band is loud, all the way round; a plain
     * circle in silence.
     */
    private fun circle(canvas: Canvas, alpha: Int) {
        val cx = width / 2f
        val cy = height / 2f
        stroke.strokeWidth = RING_STROKE_DP * density
        val outer = minOf(cx, cy) - stroke.strokeWidth
        val base = outer * RING_REST
        path.rewind()
        for (i in 0..RING_POINTS) {
            val turn = i / RING_POINTS.toFloat()
            val along = 1f - Math.abs(1f - turn * 2f)
            // Averaged with its neighbours so the edge stays smooth.
            val smooth = (level(along - RING_BLUR) + level(along) + level(along + RING_BLUR)) / 3f
            val r = base + (outer - base) * smooth * reveal(along)
            val x = cx + r * RING_SIN[i]
            val y = cy - r * RING_COS[i]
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
        const val DEMO_MS = 6_000L
        const val IDLE_MS = 300L
        const val IDLE_GAP_MS = 100L
        const val FRAME_MS = 16f
        const val BAR_DP = 6f
        const val BAR_GAP_DP = 3f
        const val DOT_DP = 12f
        const val DOT_GAP_DP = 1.5f
        const val TWO_PI = (Math.PI * 2).toFloat()

        const val WAVE_STEP_DP = 1.5f
        const val WAVE_STROKE_DP = 3.5f
        const val RING_STROKE_DP = 3f
        const val RING_POINTS = 120
        const val RING_REST = 0.55f

        /** Each ring point's direction, worked out once rather than every frame. */
        val RING_SIN = FloatArray(RING_POINTS + 1) { Math.sin(TWO_PI.toDouble() * it / RING_POINTS).toFloat() }
        val RING_COS = FloatArray(RING_POINTS + 1) { Math.cos(TWO_PI.toDouble() * it / RING_POINTS).toFloat() }
        const val RING_BLUR = 0.06f

        /** The analyser: segment height and gap, how faint the floor segment is, and the cap's height in segments. */
        const val SEGMENT_DP = 4f
        const val SEGMENT_GAP_DP = 2f
        const val SEGMENT_ALPHA = 0.55f
        const val CAP_SHARE = 0.7f

        /** Bloom's layers, back to front: scallops each, the bands each follows, and turns per turn of the drift. */
        val BLOOM_LOBES = intArrayOf(6, 9, 12)
        val BLOOM_BANDS = intArrayOf(0, 8, 20, VisualizerWire.BANDS)
        val BLOOM_TURNS = floatArrayOf(1f, -1f, 2f)
        val BLOOM_DEPTH = floatArrayOf(1f, 0.85f, 0.65f)
        val BLOOM_ALPHA = floatArrayOf(0.28f, 0.4f, 0.66f)

        /**
         * Shares of the view's radius: the front cookie at rest, how much further each layer behind stands, and the
         * swell, so the back one at full level reaches the edge; then the scallops' depth at rest and deepening.
         */
        const val BLOOM_REST = 0.45f
        const val BLOOM_SPREAD = 0.1f
        const val BLOOM_SWELL = 0.35f
        const val BLOOM_LOBE_DEPTH = 0.1f
        const val BLOOM_LOBE_DEEPEN = 0.12f
        const val LOBE_STEPS = 16
        const val LOBE_ROUNDING = 0.12f
        const val DRIFT_REST = 0.2f
        const val DRIFT_ENERGY = 0.6f

        /** Circular bars: their width, their spacing round the inner ring, and that ring's share of the radius. */
        const val RING_BAR_DP = 3f
        const val RING_BAR_PITCH_DP = 6f
        const val RING_BARS_INNER = 0.5f
        const val MIN_RING_BARS = 16
        const val MAX_RING_BARS = 64

        /** A cookie's edge at [angle] through one scallop, 1 on its crown and 0 in the valley: broad crowns, soft narrow valleys. */
        fun softLobe(angle: Float): Float {
            val low = sqrt(LOBE_ROUNDING)
            return (sqrt((1f + cos(angle)) / 2 + LOBE_ROUNDING) - low) / (sqrt(1f + LOBE_ROUNDING) - low)
        }

        /** Coming in: [ARRIVE_MS] for the whole sweep, [SWEEP] of it the front running from bass to treble. */
        const val ARRIVE_MS = 650f
        const val SWEEP = 0.6f
        const val FADE_LEAD = 1.6f

        fun blend(a: Int, b: Int, t: Float): Int {
            fun ch(shift: Int) = (((a shr shift) and 0xFF) + (((b shr shift) and 0xFF) - ((a shr shift) and 0xFF)) * t).toInt() and 0xFF
            return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
    }
}
