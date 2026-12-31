package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene

import android.app.PendingIntent
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.util.Size
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceHost
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceItem
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceSource
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Strip

/**
 * Turns an item with a [GlanceScene] into the remote views At a Glance shows for it, in the text
 * colour the wallpaper wants, sized from the room a card has ([GlanceHost.cardSize]). An item without a
 * scene passes through. A card is drawn again only when what it depends on changed.
 */
internal class SceneDraw(private val host: GlanceHost, private val changed: () -> Unit) {

    private class Drawn(val item: GlanceItem, val dark: Boolean, val size: Size?, val inset: Int, val font: Float, val result: GlanceItem)

    private val drawn = ConcurrentHashMap<String, Drawn>()

    /** Whether the wallpaper under At a Glance wants dark text, as the launcher's own text does. */
    @Volatile private var dark = false

    private val colors = WallpaperManager.OnColorsChangedListener { colors, which -> if (which and WallpaperManager.FLAG_SYSTEM != 0) read(colors) }

    private val watching = AtomicBoolean()

    /** With the first card drawn; the wallpaper's colours come over Binder, so they are read off the main thread. */
    private fun watch() {
        if (!watching.compareAndSet(false, true)) return
        val manager = host.context.getSystemService(WallpaperManager::class.java) ?: return
        manager.addOnColorsChangedListener(colors, host.main)
        Thread({
            runCatching { read(manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)) }
                .onFailure { host.logger.warn("Wallpaper colours could not be read for At a Glance", it) }
        }, "ple-glance-colors").start()
    }

    private fun read(colors: WallpaperColors?) {
        val now = colors != null && colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
        if (now == dark) return
        dark = now
        changed()
    }

    fun forget(key: String) {
        drawn.remove(key)
        GlanceScenes.forget(key)
    }

    fun draw(source: GlanceSource, item: GlanceItem, key: String = source.id): GlanceItem {
        val scene = item.scene ?: return item
        watch()
        val ink = dark
        val font = host.context.resources.configuration.fontScale.coerceAtMost(MAX_FONT_SCALE)
        val size = host.cardSize
        val inset = host.cardInset
        drawn[key]?.let { if (it.item == item && it.dark == ink && it.size == size && it.inset == inset && it.font == font) return it.result }
        return build(source, item, scene.copy(icon = scene.icon ?: item.icon, dark = ink), key, font)
            .also { drawn[key] = Drawn(item, ink, size, inset, font, it) }
    }

    /** The picture is as tall as the card; the three lines (or two and the strip) share its height. */
    private fun build(source: GlanceSource, item: GlanceItem, scene: GlanceScene, key: String, font: Float): GlanceItem {
        val context = host.context
        GlanceScenes.put(key, scene)
        val strip = scene.strip != Strip.NONE
        val ink = if (scene.dark) DARK_INK else LIGHT_INK
        val art = ((host.cardSize?.height ?: DEFAULT_HEIGHT_DP).toFloat() - 2 * VERTICAL_DP).coerceIn(MIN_ART_DP, MAX_ART_DP)
        val stripHeight = if (strip) art * STRIP_SHARE else 0f
        val detail = item.subtitle?.takeIf { it.isNotEmpty() }
        val name = host.string(source.titleRes)
        // With a strip the detail moves up beside the card's name, so nothing said is lost.
        val caption = if (strip && detail != null) detail else scene.caption ?: name
        val lines = CAPTION_DP + TITLE_DP + if (strip || detail == null) 0f else DETAIL_DP
        val scale = minOf(1f, (art - stripHeight - if (strip) STRIP_GAP_DP else 0f) / (lines * LINE * font))
        val open = item.tap ?: item.tapIntent?.let {
            PendingIntent.getActivity(context, key.hashCode(), it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val views = RemoteViews(host.modulePackage, R.layout.glance_scene_card).apply {
            setTextViewText(R.id.glance_scene_key, key)
            setViewPadding(R.id.glance_scene_root, 0, 0, 0, host.cardInset)
            setViewLayoutWidth(R.id.glance_scene_art, art, TypedValue.COMPLEX_UNIT_DIP)
            setViewLayoutHeight(R.id.glance_scene_art, art, TypedValue.COMPLEX_UNIT_DIP)
            fun line(view: Int, text: CharSequence?, size: Float) {
                setViewVisibility(view, if (text.isNullOrEmpty()) View.GONE else View.VISIBLE)
                setTextViewText(view, text)
                setTextColor(view, ink)
                setTextViewTextSize(view, TypedValue.COMPLEX_UNIT_DIP, size * scale * font)
            }
            line(R.id.glance_scene_caption, caption, CAPTION_DP)
            line(R.id.glance_scene_title, item.title.takeIf { !scene.hand }, TITLE_DP)
            line(R.id.glance_scene_hand, item.title.takeIf { scene.hand }, TITLE_DP * HAND_SCALE)
            line(R.id.glance_scene_detail, detail.takeIf { !strip }, DETAIL_DP)
            setViewVisibility(R.id.glance_scene_strip, if (strip) View.VISIBLE else View.GONE)
            if (strip) setViewLayoutHeight(R.id.glance_scene_strip, stripHeight, TypedValue.COMPLEX_UNIT_DIP)
            val pills = if (scene.strip == Strip.PILLS) scene.pills.map { it.label } else emptyList()
            setContentDescription(R.id.glance_scene_root, (listOf(name, item.title, detail) + pills).filterNotNull().joinToString(", "))
            if (open != null) setOnClickPendingIntent(R.id.glance_scene_root, open)
            if (item.action != null) {
                setContentDescription(R.id.glance_scene_art, host.string(item.actionRes))
                setOnClickPendingIntent(R.id.glance_scene_art, item.action)
            }
        }
        return item.copy(tap = open, tapIntent = null, remoteViews = views)
    }

    private companion object {
        const val LIGHT_INK = 0xFFFFFFFF.toInt()
        const val DARK_INK = 0xE6000000.toInt()
        const val DEFAULT_HEIGHT_DP = 96
        const val VERTICAL_DP = 6f
        const val MIN_ART_DP = 48f
        const val MAX_ART_DP = 120f
        const val STRIP_SHARE = 0.32f
        const val STRIP_GAP_DP = 4f
        const val CAPTION_DP = 13f
        const val TITLE_DP = 20f
        const val DETAIL_DP = 15f
        const val HAND_SCALE = 1.2f
        const val LINE = 1.32f
        const val MAX_FONT_SCALE = 1.3f
    }
}
