package my.github.MrxSiN.pixellauncherevolved.feature.settings

import android.app.smartspace.SmartspaceTarget
import android.app.smartspace.uitemplatedata.BaseTemplateData
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.TextView

import java.util.Date
import java.util.Locale

import kotlin.math.roundToInt

import my.github.MrxSiN.pixellauncherevolved.feature.focus.recordedWallpaper
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceItem
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScenes

/** At a Glance's pages as Settings draws them over the wallpaper: a card's remote views, or the launcher's template. */
internal class GlancePages(ui: GlanceUi) {

    private val context = ui.context

    /** [target] as a page to put in [parent]; null is the date alone. */
    fun card(target: SmartspaceTarget?, parent: ViewGroup): View {
        if (target == null) return template(null, emptyList())
        target.remoteViews?.let { views -> return views.apply(context, parent).also { GlanceScenes.attach(it) } }
        val data = target.templateData
        if (data != null) return template(data.primaryItem?.text?.text, listOfNotNull(data.subtitleItem, data.subtitleSupplementalItem).map { chip(it) })
        val header = target.headerAction
        return template(header?.title, listOf(Chip(header?.subtitle, header?.icon?.loadDrawable(context), true)))
    }

    private fun chip(item: BaseTemplateData.SubItemInfo): Chip {
        val icon = item.icon
        return Chip(item.text?.text, icon?.icon?.loadDrawable(context), icon?.shouldTint() ?: true)
    }

    /** One page: a title (today's date when the target has none, as the launcher's date card) and its items. */
    fun template(title: CharSequence?, chips: List<Chip>): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        addView(text(title?.takeIf { it.isNotEmpty() } ?: today(), ExpressiveType.HEADLINE_SMALL))
        val line = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        for (chip in chips) {
            if (chip.text.isNullOrEmpty() && chip.icon == null) continue
            chip.icon?.let { drawable ->
                if (chip.tint) drawable.mutate().setTint(Color.WHITE)
                line.addView(ImageView(context).apply { setImageDrawable(drawable) }, LayoutParams(dp(20f), dp(20f)).apply { marginEnd = dp(6f) })
            }
            if (!chip.text.isNullOrEmpty()) {
                line.addView(text(chip.text, ExpressiveType.BODY_LARGE), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(14f) })
            }
        }
        if (line.childCount > 0) addView(line, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6f) })
    }

    private fun text(value: CharSequence, type: ExpressiveType) = TextView(context).apply {
        text = value
        type.applyTo(this, ExpressiveRole.ON_SURFACE)
        setTextColor(Color.WHITE)
        setShadowLayer(dp(2f).toFloat(), 0f, dp(1f).toFloat(), SHADOW)
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
    }

    private fun today(): String =
        DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), DATE_SKELETON), Date()).toString()

    /** The launcher's own At a Glance pager height, by resource name; [PAGE_DP] if this build has none. */
    val height: Int
        get() {
            val res = context.resources
            val id = res.getIdentifier(PAGER_HEIGHT, "dimen", context.packageName)
            return if (id != 0) res.getDimensionPixelSize(id) else dp(PAGE_DP)
        }

    /** The date with [item] beside it, as an extra shows. */
    fun extra(item: GlanceItem): View =
        template(null, listOf(Chip(item.title, runCatching { item.icon?.loadDrawable(context) }.getOrNull(), item.tintIcon)))

    private fun dp(value: Float): Int = context.dpOf(value)

    class Chip(val text: CharSequence?, val icon: Drawable?, val tint: Boolean)

    /** The top of the home wallpaper, one screen of it, drifting sideways with the pages. */
    class Backdrop(context: Context) : Drawable() {
        private val wallpaper: Bitmap? = recordedWallpaper()
        private val fallback = ExpressiveRole.SURFACE_CONTAINER_HIGHEST.of(context)
        private val screen = context.resources.displayMetrics.let { android.util.Size(it.widthPixels, it.heightPixels) }
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val source = Rect()

        /** How far to slide, as a share of one screen of wallpaper. */
        var drift = 0f
            set(value) {
                field = value
                invalidateSelf()
            }

        override fun draw(canvas: Canvas) {
            val area = bounds
            val bitmap = wallpaper
            if (bitmap == null || bitmap.isRecycled || area.width() <= 0) {
                canvas.drawColor(fallback)
                return
            }
            // The wallpaper spans every page; the first page's slice is one screen wide, at its
            // left edge. The strip is taken from where At a Glance sits, near the top.
            val width = (bitmap.height.toLong() * screen.width / screen.height).toInt().coerceIn(1, bitmap.width)
            val height = (width.toLong() * area.height() / area.width()).toInt().coerceAtMost(bitmap.height)
            val top = (bitmap.height * TOP_SHARE).toInt().coerceAtMost(bitmap.height - height)
            val left = (drift * width).toInt().coerceIn(0, bitmap.width - width)
            source.set(left, top, left + width, top + height)
            canvas.drawBitmap(bitmap, source, area, paint)
            // A light scrim keeps white text and dots readable on a bright wallpaper.
            canvas.drawColor(SCRIM)
        }

        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) = Unit
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = android.graphics.PixelFormat.OPAQUE
    }

    private companion object {
        const val PAGER_HEIGHT = "enhanced_smartspace_height"
        /** Only when the launcher has no [PAGER_HEIGHT]: its value on CP4A. */
        const val PAGE_DP = 104f
        const val DATE_SKELETON = "EEEMMMd"
        const val SHADOW = 0x66000000
        const val SCRIM = 0x14000000
        /** Where At a Glance's strip starts down the wallpaper, as a share of its height. */
        const val TOP_SHARE = 0.03f
    }
}
