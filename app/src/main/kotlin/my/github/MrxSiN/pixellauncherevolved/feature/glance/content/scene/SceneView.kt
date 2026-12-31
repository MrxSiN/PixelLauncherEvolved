package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.view.View

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceMotion
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Art
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Strip

/**
 * Draws one half of a card's [GlanceScene]: its art, or its strip.
 *
 * It moves only for a moment: when the scene changes (levels spring on from the last one) and when it
 * comes back on screen (its waves roll once and rest). After [ROLL_MS] no frame is drawn, so a card
 * left on the home screen costs nothing. With the system's animations off it draws at rest.
 */
internal class SceneView(context: Context, private val key: String, private val strip: Boolean) : View(context) {

    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create("google-sans-medium", android.graphics.Typeface.NORMAL)
    }
    private val path = Path()
    private val other = Path()
    private val box = RectF()
    private val measure = PathMeasure()
    private val at = FloatArray(2)
    private val along = FloatArray(2)

    private val dark = GlanceScenes.darkInk
    private val main = context.getColor(if (dark) android.R.color.system_accent1_600 else android.R.color.system_accent1_200)
    private val onMain = context.getColor(if (dark) android.R.color.system_accent1_0 else android.R.color.system_accent1_800)
    private val third = context.getColor(if (dark) android.R.color.system_accent3_600 else android.R.color.system_accent3_200)
    private val ink = if (dark) 0xE6000000.toInt() else 0xFFFFFFFF.toInt()

    /** Room for what is not reached yet: dark enough to hold its own on a busy wallpaper. */
    private val track = if (dark) 0x33000000 else 0x4D000000
    private val rest = if (dark) 0x59000000 else 0x80FFFFFF.toInt()

    private var icon: Drawable? = null
    private var iconOf: GlanceScene? = null
    private var gradient: Shader? = null
    private var gradientHeight = 0

    /** When the current movement began; far in the past at rest. */
    private var movedAt = if (ValueAnimator.areAnimatorsEnabled()) SystemClock.uptimeMillis() else 0L
    private var shown = false

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible && !shown && ValueAnimator.areAnimatorsEnabled()) {
            movedAt = SystemClock.uptimeMillis()
            invalidate()
        }
        shown = isVisible
    }

    override fun onDraw(canvas: Canvas) {
        val now = GlanceScenes.get(key) ?: return
        val scene = now.scene
        val elapsed = (SystemClock.uptimeMillis() - movedAt).coerceAtLeast(0L)
        // How far in: past 1 while the spring overshoots.
        if (now.drawnAt == 0L) now.drawnAt = SystemClock.uptimeMillis()
        val arriving = movedAt - now.drawnAt < JUST_MS
        val enter = if (arriving) SPRING.getInterpolation(min(1f, elapsed / SPRING.duration.toFloat())) else 1f
        // Levels start from the scene before only if it just gave way; otherwise they fill from empty.
        val from = if (now.before != null && now.drawnAt - now.at < JUST_MS) now.before.progress.coerceAtLeast(0f) else 0f
        val level = from + (scene.progress - from) * enter
        // Eases to a stop, so the waves come to rest rather than being cut off.
        val left = 1f - min(1f, elapsed / ROLL_MS.toFloat())
        val roll = (1f - left * left * left) * TURNS

        val saved = canvas.save()
        if (strip) {
            // Strips run with the reading direction; those with words lay themselves out instead.
            if (layoutDirection == LAYOUT_DIRECTION_RTL && scene.strip != Strip.PILLS && scene.strip != Strip.SPARK) canvas.scale(-1f, 1f, width / 2f, 0f)
            when (scene.strip) {
                Strip.NONE -> Unit
                Strip.ROAD -> road(canvas, scene, level, roll)
                Strip.FLIGHT -> flight(canvas, scene, level)
                Strip.PILLS -> pills(canvas, scene, enter, roll)
                Strip.SPARK -> spark(canvas, scene, min(1f, enter))
                Strip.WAVE -> wave(canvas, level, roll)
                Strip.SEGMENTS -> segments(canvas, scene, elapsed)
            }
        } else {
            val size = min(width, height) / 2f
            val cx = width / 2f
            val cy = height / 2f
            when (scene.art) {
                Art.RING -> ring(canvas, scene, cx, cy, size, level, roll)
                Art.COOKIE -> cookie(canvas, scene, cx, cy, size, enter)
                Art.LIQUID -> liquid(canvas, scene, cx, cy, size, level, roll)
                Art.MOON -> moon(canvas, scene, cx, cy, size, enter)
                Art.GAUGE -> gauge(canvas, scene, cx, cy, size, level)
            }
        }
        canvas.restoreToCount(saved)
        if (elapsed < ROLL_MS) postInvalidateOnAnimation()
    }

    // ---- Art ---------------------------------------------------------------------------------

    /** Progress as a wavy ring round the icon; full, it closes into a filled cookie. */
    private fun ring(canvas: Canvas, scene: GlanceScene, cx: Float, cy: Float, size: Float, level: Float, roll: Float) {
        if (level >= 0.999f) return cookie(canvas, scene, cx, cy, size, 1f, roll / TURNS)
        val width = size * 0.15f
        val radius = size - width
        fill.color = track
        canvas.drawCircle(cx, cy, size, fill)
        val sweep = level.coerceIn(0f, 1f) * 2f * PI.toFloat()
        stroke.strokeWidth = width
        stroke.color = rest
        // The part still to go, clear of both ends of the wave.
        val gap = 2.2f * width / radius
        if (sweep + 2 * gap < 2 * PI) {
            box.set(cx - radius, cy - radius, cx + radius, cy + radius)
            stroke.alpha = 0x40
            canvas.drawArc(box, degrees(sweep + gap) - 90f, degrees(2 * PI.toFloat() - sweep - 2 * gap), false, stroke)
        }
        stroke.color = main
        path.rewind()
        val points = 4 + (sweep * 24).toInt()
        for (i in 0..points) {
            val angle = sweep * i / points
            val r = radius + width * 0.32f * sin(angle * WAVES + roll)
            val x = cx + r * sin(angle)
            val y = cy - r * cos(angle)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, stroke)
        mark(canvas, scene, cx, cy, size * 0.42f, ink)
    }

    /** The icon on a cookie that spins in. */
    private fun cookie(canvas: Canvas, scene: GlanceScene, cx: Float, cy: Float, size: Float, enter: Float, turn: Float = enter) {
        Cookie.path(path, cx, cy, size * (0.6f + 0.4f * enter), scene.lobes, enter, turn * PI.toFloat() / 2f)
        fill.color = main
        canvas.drawPath(path, fill)
        mark(canvas, scene, cx, cy, size * 0.46f, onMain)
    }

    /** A cookie filling with water, two waves deep. */
    private fun liquid(canvas: Canvas, scene: GlanceScene, cx: Float, cy: Float, size: Float, level: Float, roll: Float) {
        Cookie.path(other, cx, cy, size, scene.lobes, 1f, 0f)
        fill.color = track
        canvas.drawPath(other, fill)
        val saved = canvas.save()
        canvas.clipPath(other)
        val top = cy + size - 2f * size * level.coerceIn(0f, 1.05f)
        if (level > 0.001f) for (layer in 0..1) {
            path.rewind()
            path.moveTo(cx - size, cy + size)
            for (i in 0..WATER_POINTS) {
                val x = cx - size + 2f * size * i / WATER_POINTS
                path.lineTo(x, top + size * 0.07f * sin(i * 0.42f + roll * (1.3f - layer * 0.5f) + layer * 2f) - (1 - layer) * size * 0.08f)
            }
            path.lineTo(cx + size, cy + size)
            path.close()
            fill.color = if (layer == 0) third else main
            if (layer == 0) fill.alpha = 0x99
            canvas.drawPath(path, fill)
        }
        canvas.restoreToCount(saved)
        mark(canvas, scene, cx, cy, size * 0.42f, if (level > 0.55f) onMain else ink)
    }

    /** The moon as it is tonight, its shadow sliding into place, among a few stars. */
    private fun moon(canvas: Canvas, scene: GlanceScene, cx: Float, cy: Float, size: Float, enter: Float) {
        val phase = (scene.values.firstOrNull() ?: 0.5f) * min(1f, enter)
        val r = size * 0.8f
        fill.color = main
        for (i in STARS.indices step 3) {
            fill.alpha = (0xCC * min(1f, enter)).toInt()
            canvas.drawCircle(cx + size * STARS[i], cy + size * STARS[i + 1], size * STARS[i + 2], fill)
        }
        fill.color = track
        canvas.drawCircle(cx, cy, r, fill)
        // Lit on the right while it grows, on the left while it shrinks; the edge between is half an ellipse.
        val growing = phase < 0.5f
        val across = cos(phase * 2f * PI.toFloat()) * r
        path.rewind()
        box.set(cx - r, cy - r, cx + r, cy + r)
        path.arcTo(box, -90f, if (growing) 180f else -180f, true)
        val lean = if (growing) across else -across
        for (i in 0..MOON_POINTS) {
            val angle = PI.toFloat() * (0.5f - i / MOON_POINTS.toFloat())
            path.lineTo(cx + lean * cos(angle), cy + r * sin(angle))
        }
        path.close()
        fill.color = main
        canvas.drawPath(path, fill)
        val saved = canvas.save()
        canvas.clipPath(path)
        fill.color = onMain
        fill.alpha = 0x2E
        for (i in CRATERS.indices step 3) canvas.drawCircle(cx + r * CRATERS[i], cy + r * CRATERS[i + 1], r * CRATERS[i + 2], fill)
        canvas.restoreToCount(saved)
    }

    /** An open dial with a dot at the reading, and the reading in it. */
    private fun gauge(canvas: Canvas, scene: GlanceScene, cx: Float, cy: Float, size: Float, level: Float) {
        val width = size * 0.18f
        val radius = size - width
        fill.color = track
        canvas.drawCircle(cx, cy, size, fill)
        box.set(cx - radius, cy - radius, cx + radius, cy + radius)
        stroke.strokeWidth = width
        stroke.color = rest
        stroke.alpha = 0x40
        canvas.drawArc(box, GAUGE_FROM, GAUGE_SWEEP, false, stroke)
        val reach = GAUGE_SWEEP * level.coerceIn(0f, 1f)
        stroke.color = if (level > GAUGE_HIGH) third else main
        canvas.drawArc(box, GAUGE_FROM, reach.coerceAtLeast(0.1f), false, stroke)
        val angle = Math.toRadians((GAUGE_FROM + reach).toDouble()).toFloat()
        fill.color = ink
        canvas.drawCircle(cx + radius * cos(angle), cy + radius * sin(angle), width * 0.75f, fill)
        mark(canvas, scene, cx, cy, size * 0.44f, ink)
    }

    /** The scene's glyph, or its icon, [half] tall either side of the middle. */
    private fun mark(canvas: Canvas, scene: GlanceScene, cx: Float, cy: Float, half: Float, color: Int) {
        val glyph = scene.glyph
        if (glyph != null) {
            text.color = color
            text.textSize = half * 1.5f
            val wide = text.measureText(glyph)
            if (wide > half * 2.5f) text.textSize *= half * 2.5f / wide
            canvas.drawText(glyph, cx, cy - (text.ascent() + text.descent()) / 2f, text)
            return
        }
        val drawable = iconFor(scene) ?: return
        drawable.setTint(color)
        drawable.setBounds((cx - half).toInt(), (cy - half).toInt(), (cx + half).toInt(), (cy + half).toInt())
        drawable.draw(canvas)
    }

    private fun iconFor(scene: GlanceScene): Drawable? {
        if (iconOf !== scene) {
            iconOf = scene
            icon = runCatching { scene.icon?.loadDrawable(context)?.mutate() }.getOrNull()
        }
        return icon
    }

    // ---- Strips ------------------------------------------------------------------------------

    /** A road of stops: rolling hills behind the parcel, straight ahead of it, and the parcel tumbling along. */
    private fun road(canvas: Canvas, scene: GlanceScene, level: Float, roll: Float) {
        val mid = height / 2f
        val half = height * 0.4f
        val from = half
        val length = width - 2 * half
        val x = from + length * level.coerceIn(0f, 1f)
        val lift = height * 0.14f
        stroke.strokeWidth = 4f * density
        stroke.color = rest
        if (x + half < from + length) canvas.drawLine(x + half, mid, from + length, mid, stroke)
        stroke.color = main
        path.rewind()
        path.moveTo(from, mid + lift * sin(roll))
        var at = from
        while (at < x) {
            path.lineTo(at, mid + lift * sin((at - from) / (7f * density) + roll))
            at += density
        }
        canvas.drawPath(path, stroke)
        for (i in 0 until scene.steps) {
            val stop = from + length * i / (scene.steps - 1)
            if (abs(stop - x) < half * 1.4f) continue
            fill.color = if (stop < x) main else ink
            canvas.drawCircle(stop, mid, 4f * density, fill)
        }
        // A quarter turn between stops, so it lies flat at each of them.
        val saved = canvas.save()
        canvas.rotate(90f * level * (scene.steps - 1), x, mid)
        box.set(x - half, mid - half, x + half, mid + half)
        fill.color = third
        canvas.drawRoundRect(box, half * 0.45f, half * 0.45f, fill)
        fill.color = onMain
        canvas.drawRect(x - half * 0.14f, mid - half, x + half * 0.14f, mid + half * 0.1f, fill)
        canvas.restoreToCount(saved)
    }

    /** From one point to another on an arc: flown solid, still to fly dotted, the icon at its head. */
    private fun flight(canvas: Canvas, scene: GlanceScene, level: Float) {
        val dot = 4f * density
        val base = height - dot - 1f
        path.rewind()
        path.moveTo(dot, base)
        path.quadTo(width / 2f, -height * 0.45f, width - dot, base)
        measure.setPath(path, false)
        val reach = measure.length * level.coerceIn(0f, 1f)
        stroke.strokeWidth = 2.5f * density
        stroke.color = rest
        stroke.pathEffect = dashes
        canvas.drawPath(path, stroke)
        stroke.pathEffect = null
        stroke.color = main
        other.rewind()
        measure.getSegment(0f, reach, other, true)
        canvas.drawPath(other, stroke)
        fill.color = main
        canvas.drawCircle(dot, base, dot, fill)
        fill.color = if (level >= 0.999f) main else ink
        canvas.drawCircle(width - dot, base, dot, fill)
        val drawable = iconFor(scene) ?: return
        measure.getPosTan(reach, at, along)
        val half = (9f * density).toInt()
        val x = at[0].coerceIn(half.toFloat(), (width - half).toFloat())
        val y = at[1].coerceAtLeast(half.toFloat())
        val saved = canvas.save()
        // The aeroplane icon points up; along the path it points ahead.
        canvas.rotate(degrees(atan2(along[1], along[0])) + 90f, x, y)
        drawable.setTint(third)
        drawable.setBounds((x - half).toInt(), (y - half).toInt(), (x + half).toInt(), (y + half).toInt())
        drawable.draw(canvas)
        canvas.restoreToCount(saved)
    }

    private val dashes = DashPathEffect(floatArrayOf(1f, 6f * density), 0f)

    /** Readings side by side, each a glass filled to its level. */
    private fun pills(canvas: Canvas, scene: GlanceScene, enter: Float, roll: Float) {
        val count = scene.pills.size.takeIf { it > 0 } ?: return
        val gap = 6f * density
        val each = (width - gap * (count - 1)) / count
        text.textSize = min(height * 0.5f, 13f * density * resources.configuration.fontScale)
        for (i in 0 until count) {
            val pill = scene.pills[i]
            val place = if (layoutDirection == LAYOUT_DIRECTION_RTL) count - 1 - i else i
            val left = place * (each + gap)
            val radius = height / 2f
            box.set(left, 0f, left + each, height.toFloat())
            // The outer ends stay round and the inner corners tighten, as a connected group has.
            other.rewind()
            other.addRoundRect(box, corners(place == 0, place == count - 1, radius, 8f * density), Path.Direction.CW)
            fill.color = track
            canvas.drawPath(other, fill)
            val saved = canvas.save()
            canvas.clipPath(other)
            if (pill.level >= 0f) {
                fill.color = if (pill.level <= LOW) third else main
                fill.alpha = 0x8C
                val edge = left + each * (pill.level * enter).coerceIn(0f, 1f)
                path.rewind()
                path.moveTo(left, 0f)
                for (s in 0..EDGE_POINTS) path.lineTo(edge + 2.5f * density * sin(s * 0.8f + roll), height * s / EDGE_POINTS.toFloat())
                path.lineTo(left, height.toFloat())
                path.close()
                canvas.drawPath(path, fill)
            }
            text.color = ink
            val label = TextUtils.ellipsize(pill.label, text, each - 14f * density, TextUtils.TruncateAt.END)
            canvas.drawText(label, 0, label.length, left + each / 2f, height / 2f - (text.ascent() + text.descent()) / 2f, text)
            canvas.restoreToCount(saved)
        }
    }

    private val radii = FloatArray(8)

    private fun corners(start: Boolean, end: Boolean, round: Float, tight: Float): FloatArray {
        val a = if (start) round else tight
        val b = if (end) round else tight
        radii[0] = a; radii[1] = a; radii[6] = a; radii[7] = a
        radii[2] = b; radii[3] = b; radii[4] = b; radii[5] = b
        return radii
    }

    /** A line drawn from its first value to its last, glowing underneath, with a dot at now. */
    private fun spark(canvas: Canvas, scene: GlanceScene, enter: Float) {
        val values = scene.values
        if (values.size < 2) return
        val low = values.min()
        val span = (values.max() - low).takeIf { it > 0f } ?: 1f
        val pad = 4f * density
        fun x(i: Int) = pad + (width - 2 * pad) * i / (values.size - 1)
        fun y(i: Int) = height - pad - (height - 2 * pad) * (values[i] - low) / span
        path.rewind()
        path.moveTo(x(0), y(0))
        for (i in 1 until values.size) {
            val middle = (x(i - 1) + x(i)) / 2f
            path.cubicTo(middle, y(i - 1), middle, y(i), x(i), y(i))
        }
        measure.setPath(path, false)
        measure.getPosTan(measure.length * enter, at, along)
        other.set(path)
        other.lineTo(x(values.size - 1), height.toFloat())
        other.lineTo(x(0), height.toFloat())
        other.close()
        if (gradientHeight != height) {
            gradientHeight = height
            gradient = LinearGradient(0f, 0f, 0f, height.toFloat(), main and 0xFFFFFF or (0x80 shl 24), main and 0xFFFFFF, Shader.TileMode.CLAMP)
        }
        val saved = canvas.save()
        canvas.clipRect(0f, 0f, at[0], height.toFloat())
        fill.color = main
        fill.shader = gradient
        canvas.drawPath(other, fill)
        fill.shader = null
        stroke.strokeWidth = 2.5f * density
        stroke.color = main
        canvas.drawPath(path, stroke)
        canvas.restoreToCount(saved)
        fill.color = third
        canvas.drawCircle(at[0].coerceAtMost(width - pad), at[1], pad, fill)
    }

    /** Material 3 Expressive's wavy progress bar. */
    private fun wave(canvas: Canvas, level: Float, roll: Float) {
        val mid = height / 2f
        val cap = 3f * density
        val end = cap + (width - 2 * cap) * level.coerceIn(0f, 1f)
        stroke.strokeWidth = 2 * cap
        stroke.color = rest
        if (end + 4 * cap < width) canvas.drawLine(end + 3 * cap, mid, width - cap, mid, stroke)
        stroke.color = main
        path.rewind()
        path.moveTo(cap, mid + height * 0.2f * sin(roll))
        var at = cap
        while (at < end) {
            path.lineTo(at, mid + height * 0.2f * sin((at - cap) / (6f * density) + roll))
            at += density
        }
        canvas.drawPath(path, stroke)
    }

    /** A row of blocks filled up to now, popping up one after another. */
    private fun segments(canvas: Canvas, scene: GlanceScene, elapsed: Long) {
        val count = scene.steps.coerceAtLeast(1)
        val gap = 3f * density
        val each = (width - gap * (count - 1)) / count
        val done = scene.progress.coerceIn(0f, 1f) * count
        for (i in 0 until count) {
            val t = ((elapsed - i * SEGMENT_STEP_MS) / SPRING.duration.toFloat()).coerceIn(0f, 1f)
            val tall = height * (0.45f + 0.3f * SPRING.getInterpolation(t))
            val left = i * (each + gap)
            val radius = min(each, tall) / 2f
            box.set(left, (height - tall) / 2f, left + each, (height + tall) / 2f)
            fill.color = track
            canvas.drawRoundRect(box, radius, radius, fill)
            val share = (done - i).coerceIn(0f, 1f)
            if (share <= 0f) continue
            box.right = left + each * share
            // The block time is in now stands out.
            fill.color = if (share < 1f) third else main
            canvas.drawRoundRect(box, radius, radius, fill)
        }
    }

    private fun degrees(radians: Float): Float = radians * 180f / PI.toFloat()

    private companion object {
        val SPRING = GlanceMotion.Spring(0.6f, 120f)
        const val ROLL_MS = 2_200L
        const val JUST_MS = 1_000L
        const val TURNS = 9f
        const val WAVES = 9f
        const val WATER_POINTS = 24
        const val MOON_POINTS = 32
        const val EDGE_POINTS = 8
        const val SEGMENT_STEP_MS = 35L
        const val GAUGE_FROM = 135f
        const val GAUGE_SWEEP = 270f
        const val GAUGE_HIGH = 0.5f
        const val LOW = 0.2f

        /** Each three: across and down from the middle, then the radius, as shares of the picture's. */
        val STARS = floatArrayOf(-0.88f, -0.62f, 0.045f, 0.9f, -0.5f, 0.06f, 0.78f, 0.78f, 0.04f, -0.8f, 0.76f, 0.055f)
        val CRATERS = floatArrayOf(-0.35f, -0.3f, 0.2f, 0.3f, 0.1f, 0.26f, -0.15f, 0.5f, 0.14f, 0.35f, -0.55f, 0.12f)
    }
}
