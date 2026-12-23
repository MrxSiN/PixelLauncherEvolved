package my.github.MrxSiN.pixellauncherevolved.feature.wallpaper

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.transition.TransitionManager
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedDispatcher

import kotlin.math.max
import kotlin.math.roundToInt

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.core.ExpressiveMotion
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveRole
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveSlider
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveType
import my.github.MrxSiN.pixellauncherevolved.feature.settings.Surface
import my.github.MrxSiN.pixellauncherevolved.feature.settings.dpOf
import my.github.MrxSiN.pixellauncherevolved.wallpaper.WallpaperPlan
import my.github.MrxSiN.pixellauncherevolved.wallpaper.WallpaperSpec

/**
 * The picture on a near full screen phone, with the screen's icons over it, to
 * move, zoom and dim: by dragging and pinching, or with the sliders under Exact.
 *
 * @param picture the stored picture, decoded.
 * @param icons the launcher's own picture of the page, without a background, or null.
 * @param blur home's blur radius at full screen size, so legibility is judged as home shows it.
 */
internal class WallpaperAdjustDialog(
    private val context: Context,
    private val resources: Resources,
    private val picture: Bitmap,
    private val icons: Bitmap?,
    private val screenWidth: Int,
    private val screenHeight: Int,
    private val blur: Int,
    private var spec: WallpaperSpec,
    private val onDone: (WallpaperSpec) -> Unit,
) {
    private lateinit var shown: PictureView
    private val sliders = HashMap<Int, SeekBar>()

    fun show() {
        val dialog = Dialog(context, android.R.style.Theme_DeviceDefault_NoActionBar)
        val page = page(dialog)
        dialog.setContentView(page)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(ExpressiveRole.SURFACE_CONTAINER.of(context)))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        dialog.show()
        dialog.onBackInvokedDispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT,
            object : OnBackAnimationCallback {
                override fun onBackProgressed(backEvent: BackEvent) = shrink(page, backEvent.progress)
                override fun onBackCancelled() = shrink(page, 0f)
                override fun onBackInvoked() = dialog.dismiss()
            },
        )
        if (!ValueAnimator.areAnimatorsEnabled()) return
        page.scaleX = ENTER_SCALE
        page.scaleY = ENTER_SCALE
        page.alpha = 0f
        page.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(ENTER_MILLIS)
            .setInterpolator(ExpressiveMotion.spatialSpring(ENTER_MILLIS)).start()
    }

    private fun shrink(page: View, progress: Float) {
        page.scaleX = 1f - BACK_SHRINK * progress
        page.scaleY = 1f - BACK_SHRINK * progress
    }

    private fun page(dialog: Dialog): View {
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24f), dp(8f), dp(24f), dp(16f))
        }
        val height = (context.resources.displayMetrics.heightPixels * STAGE_SHARE).roundToInt()
        column.addView(stage(), LinearLayout.LayoutParams((height.toLong() * screenWidth / screenHeight).toInt(), height))
        column.addView(text(R.string.wallpapers_adjust_hint, ExpressiveType.BODY_MEDIUM, ExpressiveRole.ON_SURFACE_VARIANT).apply {
            gravity = Gravity.CENTER
        }, row(top = 12f))
        slider(column, DIM, R.string.wallpapers_dim, 0, WallpaperSpec.MAX_DIM, spec.dim)

        val exact = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        slider(exact, ACROSS, R.string.wallpapers_horizontal, 0, 100, spec.x)
        slider(exact, DOWN, R.string.wallpapers_vertical, 0, 100, spec.y)
        slider(exact, ZOOM, R.string.wallpapers_zoom, WallpaperSpec.MIN_ZOOM, WallpaperSpec.MAX_ZOOM, spec.zoom)
        column.addView(pill(R.string.wallpapers_exact, filled = false) { view ->
            TransitionManager.beginDelayedTransition(column)
            val open = exact.visibility != View.VISIBLE
            exact.visibility = if (open) View.VISIBLE else View.GONE
            view.isSelected = open
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        column.addView(exact, row(top = 0f))

        column.addView(LinearLayout(context).apply {
            gravity = Gravity.END
            addView(pill(android.R.string.cancel, filled = false) { dialog.dismiss() })
            addView(pill(R.string.wallpapers_done, filled = true) {
                it.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                dialog.dismiss()
                onDone(spec)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8f) })
        }, row(top = 16f))

        return ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            addView(column)
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
    }

    /** The phone: the picture, blurred as home blurs it, with the icons sharp over it. */
    private fun stage(): View = FrameLayout(context).apply {
        clipToOutline = true
        val corner = dp(32f).toFloat()
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, corner)
        }
        shown = PictureView(context)
        addView(shown)
        addView(object : View(context) {
            private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            private val bounds = Rect()

            override fun onDraw(canvas: Canvas) {
                bounds.set(0, 0, width, height)
                icons?.let { canvas.drawBitmap(it, null, bounds, paint) }
            }
        })
        contentDescription = resources.getString(R.string.wallpapers_adjust_picture)
    }

    @SuppressLint("ViewConstructor", "ClickableViewAccessibility")
    private inner class PictureView(context: Context) : View(context) {
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val from = Rect()
        private val to = RectF()
        private var lastX = 0f
        private var lastY = 0f

        /** The finger that moves the picture; another one lifting does not make it jump. */
        private var pointer = 0

        /** Where the picture stands, in fractions, so slow drags are not lost to whole percents. */
        private var across = spec.x.toFloat()
        private var down = spec.y.toFloat()
        private var zoom = spec.zoom.toFloat()

        private val pinch = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                zoom = (zoom * detector.scaleFactor).coerceIn(WallpaperSpec.MIN_ZOOM.toFloat(), WallpaperSpec.MAX_ZOOM.toFloat())
                set(ZOOM, zoom.roundToInt())
                return true
            }
        })

        fun follow() {
            if (across.roundToInt() != spec.x) across = spec.x.toFloat()
            if (down.roundToInt() != spec.y) down = spec.y.toFloat()
            if (zoom.roundToInt() != spec.zoom) zoom = spec.zoom.toFloat()
            invalidate()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            val radius = blur.toFloat() * w / screenWidth
            if (radius > 0f) setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP))
        }

        override fun onDraw(canvas: Canvas) {
            val wide = width * (1f + WallpaperPlan.PARALLAX)
            val crop = WallpaperPlan.crop(picture.width, picture.height, wide.toInt(), height, spec.x, spec.y, spec.zoom)
            from.set(crop[0].roundToInt(), crop[1].roundToInt(), crop[2].roundToInt(), crop[3].roundToInt())
            val margin = (wide - width) / 2f
            to.set(-margin, 0f, width + margin, height.toFloat())
            canvas.drawBitmap(picture, from, to, paint)
            if (spec.dim > 0) canvas.drawColor(Color.argb(spec.dim * 255 / 100, 0, 0, 0))
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            pinch.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                    parent.requestDisallowInterceptTouchEvent(true)
                    val kept = if (event.actionMasked == MotionEvent.ACTION_POINTER_UP && event.actionIndex == 0) 1 else 0
                    pointer = event.getPointerId(kept)
                    lastX = event.getX(kept)
                    lastY = event.getY(kept)
                }
                MotionEvent.ACTION_MOVE -> {
                    val index = event.findPointerIndex(pointer).coerceAtLeast(0)
                    val x = event.getX(index)
                    val y = event.getY(index)
                    if (!pinch.isInProgress) drag(x - lastX, y - lastY)
                    lastX = x
                    lastY = y
                }
            }
            return true
        }

        /** The picture follows the finger: what is off the screen on each axis is what the percents cover. */
        private fun drag(dx: Float, dy: Float) {
            val wide = width * (1f + WallpaperPlan.PARALLAX)
            val scale = max(wide / picture.width, height.toFloat() / picture.height) * spec.zoom / 100f
            val overAcross = picture.width * scale - wide
            val overDown = picture.height * scale - height
            if (overAcross > 0f) {
                across = (across - dx / overAcross * 100f).coerceIn(0f, 100f)
                set(ACROSS, across.roundToInt())
            }
            if (overDown > 0f) {
                down = (down - dy / overDown * 100f).coerceIn(0f, 100f)
                set(DOWN, down.roundToInt())
            }
        }
    }

    private fun set(which: Int, value: Int) {
        spec = when (which) {
            DIM -> spec.copy(dim = value)
            ACROSS -> spec.copy(x = value)
            DOWN -> spec.copy(y = value)
            else -> spec.copy(zoom = value)
        }
        sliders[which]?.let {
            val minimum = if (which == ZOOM) WallpaperSpec.MIN_ZOOM else 0
            it.progress = value - minimum
            it.stateDescription = percent(value)
        }
        shown.follow()
    }

    private fun slider(column: LinearLayout, which: Int, label: Int, from: Int, to: Int, at: Int) {
        column.addView(text(label, ExpressiveType.LABEL_LARGE, ExpressiveRole.ON_SURFACE), row(top = 8f))
        val bar = SeekBar(context).apply {
            max = to - from
            progress = at - from
            contentDescription = resources.getString(label)
            stateDescription = percent(at)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (fromUser) set(which, from + progress)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
            })
        }
        ExpressiveSlider.applyTo(bar)
        sliders[which] = bar
        column.addView(bar, row(top = 0f))
    }

    private fun percent(value: Int): CharSequence = resources.getString(R.string.wallpapers_percent, value)

    private fun text(id: Int, type: ExpressiveType, role: ExpressiveRole) = TextView(context).apply {
        text = resources.getString(id)
        type.applyTo(this, role)
    }

    private fun pill(label: Int, filled: Boolean, onClick: (View) -> Unit) = TextView(context).apply {
        // Cancel is the platform's own word, read from the launcher's resources; the rest are this module's.
        text = if (label == android.R.string.cancel) context.getString(label) else resources.getString(label)
        ExpressiveType.LABEL_LARGE.applyTo(this, if (filled) ExpressiveRole.ON_PRIMARY else ExpressiveRole.PRIMARY)
        gravity = Gravity.CENTER
        minHeight = dp(48f)
        minWidth = dp(88f)
        setPadding(dp(24f), 0, dp(24f), 0)
        background = Surface(context, if (filled) ExpressiveRole.PRIMARY.of(context) else 0, dp(24f).toFloat()).drawable
        isClickable = true
        isFocusable = true
        setOnClickListener(onClick)
    }

    private fun row(top: Float) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        .apply { topMargin = dp(top) }

    private fun dp(value: Float): Int = context.dpOf(value)

    private companion object {
        const val DIM = 0
        const val ACROSS = 1
        const val DOWN = 2
        const val ZOOM = 3
        const val STAGE_SHARE = 0.56f
        const val ENTER_SCALE = 0.82f
        const val ENTER_MILLIS = 500L
        const val BACK_SHRINK = 0.1f
    }
}
