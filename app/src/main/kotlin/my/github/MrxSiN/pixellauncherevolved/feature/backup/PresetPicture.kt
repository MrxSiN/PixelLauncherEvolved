package my.github.MrxSiN.pixellauncherevolved.feature.backup

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

import my.github.MrxSiN.pixellauncherevolved.catalog.LayoutMode
import my.github.MrxSiN.pixellauncherevolved.catalog.Settings
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveRole
import my.github.MrxSiN.pixellauncherevolved.feature.settings.withAlpha

/**
 * A small phone drawn from a preset's own values: its grid, icon size and shape, labels, widget
 * stack, At a Glance line, blur, dock and taskbar, in colours picked from its name so that no two
 * look alike. Decorative: the card it sits on says in words what the preset holds.
 */
internal class PresetPicture(context: Context) : View(context) {

    private var values = SettingsSnapshot.DEFAULTS
    private var seed = 0
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val screen = RectF()
    private val clip = Path()
    private val hsv = FloatArray(3)
    private var sky: Shader? = null
    private val frame = ExpressiveRole.ON_SURFACE.of(context)
    private val night = context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
        android.content.res.Configuration.UI_MODE_NIGHT_YES

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun show(values: SettingsSnapshot, name: String) {
        this.values = values
        seed = (name.hashCode() and Int.MAX_VALUE) % 360
        sky = null
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        sky = null
    }

    /** A tone of the preset's own hue, [turn] degrees round the wheel. */
    private fun tone(turn: Int, saturation: Float, light: Float, dark: Float): Int {
        hsv[0] = ((seed + turn) % 360).toFloat()
        hsv[1] = saturation
        hsv[2] = if (night) dark else light
        return Color.HSVToColor(hsv)
    }

    private fun on(setting: my.github.MrxSiN.pixellauncherevolved.catalog.BoolSetting) = values.switches[setting] ?: setting.default

    override fun onDraw(canvas: Canvas) {
        val h = minOf(height.toFloat(), width * ASPECT)
        val w = h / ASPECT
        val left = (width - w) / 2f
        val top = (height - h) / 2f
        val unit = w / 100f
        screen.set(left + 2 * unit, top + 2 * unit, left + w - 2 * unit, top + h - 2 * unit)

        clip.rewind()
        clip.addRoundRect(screen, 12 * unit, 12 * unit, Path.Direction.CW)
        val saved = canvas.save()
        canvas.clipPath(clip)

        // Wallpaper: a sky of the preset's hue with two shapes, hazier when it blurs.
        paint.shader = sky ?: LinearGradient(
            screen.left, screen.top, screen.right, screen.bottom,
            tone(0, 0.35f, 0.96f, 0.32f), tone(50, 0.45f, 0.86f, 0.18f), Shader.TileMode.CLAMP,
        ).also { sky = it }
        canvas.drawRect(screen, paint)
        paint.shader = null
        val blurred = on(Settings.HOME_BLUR_WALLPAPER)
        paint.color = tone(130, 0.5f, 0.9f, 0.5f).withAlpha(if (blurred) 45 else 110)
        canvas.drawCircle(screen.left + 20 * unit, screen.top + h * 0.62f, (if (blurred) 40 else 28) * unit, paint)
        paint.color = tone(210, 0.55f, 0.95f, 0.45f).withAlpha(if (blurred) 45 else 110)
        canvas.drawCircle(screen.right - 10 * unit, screen.top + h * 0.3f, (if (blurred) 36 else 24) * unit, paint)

        val ink = tone(0, 0.5f, 0.3f, 0.95f)
        var y = screen.top + 14 * unit
        if (values.glance.on.isNotEmpty()) {
            bar(canvas, screen.left + 8 * unit, y, 42 * unit, 5 * unit, ink)
            bar(canvas, screen.left + 8 * unit, y + 8 * unit, 28 * unit, 3 * unit, ink.withAlpha(150))
            y += 18 * unit
        }

        // Widget stack, with its dots.
        if (on(Settings.WIDGET_STACKS)) {
            rect.set(screen.left + 8 * unit, y, screen.right - 12 * unit, y + 34 * unit)
            paint.color = tone(30, 0.25f, 1f, 0.45f)
            canvas.drawRoundRect(rect, 9 * unit, 9 * unit, paint)
            paint.color = ink.withAlpha(120)
            for (dot in -1..1) canvas.drawCircle(screen.right - 7 * unit, rect.centerY() + dot * 5 * unit, (if (dot == 0) 1.8f else 1.2f) * unit, paint)
            y = rect.bottom + 6 * unit
        }

        var bottom = screen.bottom - 6 * unit
        if (values.layoutMode != LayoutMode.DEFAULT) {
            paint.color = tone(0, 0.3f, 0.75f, 0.12f)
            canvas.drawRect(screen.left, screen.bottom - 9 * unit, screen.right, screen.bottom, paint)
            bottom -= 8 * unit
        }
        // Search bar.
        bar(canvas, screen.left + 8 * unit, bottom - 11 * unit, screen.width() - 16 * unit, 11 * unit, tone(20, 0.15f, 1f, 0.35f))
        bottom -= 17 * unit

        val columns = (values.grid[Settings.GRID_COLUMNS] ?: 0).takeIf { it > 0 } ?: COLUMNS
        val rows = (values.grid[Settings.GRID_ROWS] ?: 0).takeIf { it > 0 } ?: ROWS
        val spacing = values.grid[Settings.GRID_SPACING_X] ?: 0
        val side = (8 - spacing * 4) * unit
        val cellWidth = (screen.width() - 2 * side) / columns
        val scale = (values.grid[Settings.GRID_ICON_SIZE] ?: 100) / 100f
        val squircle = values.useIconPack
        val labels = !on(Settings.LABELS_HIDE_HOME)

        if (!on(Settings.DOCK_HIDDEN)) {
            val count = if (values.dockIcons > 0) values.dockIcons else columns
            val dockWidth = (screen.width() - 2 * side) / count
            val radius = minOf(dockWidth * 0.36f, 7 * unit) * scale.coerceAtMost(1.15f)
            for (i in 0 until count) icon(canvas, screen.left + side + dockWidth * (i + 0.5f), bottom - 8 * unit, radius, i + 2, squircle)
            bottom -= 20 * unit
        }

        // The grid fills what is left, one row per grid row; only some cells hold an app.
        val cellHeight = (bottom - y) / rows
        val radius = minOf(cellWidth, cellHeight) * 0.32f * scale.coerceAtMost(1.3f)
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                val cell = row * columns + column
                if ((cell * 7 + seed) % 5 == 0) continue
                val x = screen.left + side + cellWidth * (column + 0.5f)
                val cy = y + cellHeight * (row + 0.45f)
                icon(canvas, x, cy, radius, cell, squircle)
                if (labels) bar(canvas, x - radius * 0.8f, cy + radius * 1.25f, radius * 1.6f, 1.6f * unit, ink.withAlpha(110))
            }
        }
        canvas.restoreToCount(saved)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.4f * unit
        paint.color = frame.withAlpha(90)
        canvas.drawRoundRect(screen, 12 * unit, 12 * unit, paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(screen.centerX(), screen.top + 6 * unit, 2 * unit, paint)
    }

    private fun icon(canvas: Canvas, x: Float, y: Float, radius: Float, index: Int, squircle: Boolean) {
        paint.color = tone(index * 47 % 360, 0.55f, 0.82f, 0.72f)
        if (squircle) {
            rect.set(x - radius, y - radius, x + radius, y + radius)
            canvas.drawRoundRect(rect, radius * 0.55f, radius * 0.55f, paint)
        } else {
            canvas.drawCircle(x, y, radius, paint)
        }
    }

    private fun bar(canvas: Canvas, x: Float, y: Float, width: Float, height: Float, color: Int) {
        paint.color = color
        rect.set(x, y, x + width, y + height)
        canvas.drawRoundRect(rect, height / 2f, height / 2f, paint)
    }

    private companion object {
        /** A phone's height over its width. */
        const val ASPECT = 2.05f

        /** Drawn for a grid left to the launcher. */
        const val COLUMNS = 4
        const val ROWS = 5
    }
}
