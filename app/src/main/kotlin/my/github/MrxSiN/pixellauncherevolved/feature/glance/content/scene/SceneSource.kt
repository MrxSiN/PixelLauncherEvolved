package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene

import android.app.PendingIntent
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.net.Uri
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceItem
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceMoment
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOptions
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Art
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Pill
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Strip
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.RemoteSource
import my.github.MrxSiN.pixellauncherevolved.settings.LauncherSettings

/** What a designed card shows: two texts and a [scene]. [action] names what a tap on its picture does ([SceneSource.onTap]). */
internal data class SceneCard(
    val title: String,
    val detail: String?,
    val scene: GlanceScene,
    @param:StringRes val action: Int = 0,
    val live: Boolean = false,
) {
    // Outside the constructor: neither compares, so a card read again with a new Intent is still the same card.
    var tap: PendingIntent? = null
    var open: Intent? = null
}

/** The picture and strip a kind of card has unless its data says otherwise. */
internal class SceneLook(val art: Art, @param:DrawableRes val icon: Int, val lobes: Int, val strip: Strip = Strip.WAVE)

/**
 * A designed card ([GlanceScene]). [read] gives its own content; with a [category], a card a plugin sent
 * ([GlanceInbox]) comes before it, in the same design.
 */
internal abstract class SceneSource(
    id: String,
    title: Int,
    description: Int,
    private val category: String?,
    protected val look: SceneLook,
) : RemoteSource(id, Kind.CARD, title, description) {

    @Volatile private var card: SceneCard? = null
    @Volatile private var item: GlanceItem? = null
    private var changed = false
    override val redrawn: Boolean get() = changed

    private val icons = java.util.concurrent.ConcurrentHashMap<Int, Icon>()
    private val told: () -> Unit = { askIn(0L) }
    private val redraw = Runnable { card?.let { publish(draw(it, id).also { drawn -> item = drawn }, force = true) } }

    /** Worker thread: what to show now, or null for nothing. */
    protected abstract fun read(): SceneCard?

    /** The card Demo shows while there is nothing real. */
    protected abstract fun sample(): SceneCard

    /** Worker thread: the card's picture was tapped, on a card with an action. */
    protected open fun onTap() {}

    /** Plugins' card in this source's design. */
    protected open fun pushed(): SceneCard? {
        val push = category?.let { GlanceInbox.card(it) } ?: return null
        askIn((push.until - System.currentTimeMillis()).coerceAtLeast(0L) + 1_000L)
        return SceneCard(push.title, push.text, scene(push)).also { it.open = open(push.open) }
    }

    private fun scene(push: GlancePush): GlanceScene = GlanceScene(
        art = look.art.takeIf { push.progress >= 0f || it == Art.COOKIE } ?: Art.COOKIE,
        strip = when {
            push.items.isNotEmpty() -> Strip.PILLS
            push.values.size > 1 -> Strip.SPARK
            push.progress >= 0f && look.strip != Strip.PILLS && look.strip != Strip.SPARK -> look.strip
            else -> Strip.NONE
        },
        icon = icon(look.icon), lobes = look.lobes, progress = push.progress, values = push.values, pills = push.items.map(::pill),
    )

    protected fun pill(item: Pair<String, String>) = Pill("${item.first} ${item.second}".trim(), GlancePush.level(item.second))

    /** A web or map address, or an app by its package; nothing else may be started from a card. */
    private fun open(target: String?): Intent? {
        if (target == null) return null
        val uri = Uri.parse(target)
        return if (uri.scheme in WEB) Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) else launch(target)
    }

    /** One Icon per drawable, so equal cards compare equal. */
    protected fun icon(@DrawableRes res: Int): Icon = icons.getOrPut(res) { host.icon(res) }

    protected fun look(progress: Float = -1f, strip: Strip = Strip.NONE, steps: Int = 4) =
        GlanceScene(look.art, strip, icon(look.icon), progress = progress, lobes = look.lobes, steps = steps)

    final override fun fetch(): GlanceItem? {
        val next = pushed() ?: read()
        changed = next != card
        if (next == null) {
            item = null
            GlanceScenes.forget(id)
        } else if (changed || item == null) {
            item = draw(next, id)
        }
        card = next
        return item
    }

    override fun preview(moment: GlanceMoment): GlanceItem? = content() ?: draw(sample(), "$id#demo")

    // ---- Life ---------------------------------------------------------------------------------

    private val taps = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            worker?.post {
                runCatching { onTap() }.onFailure { host.logger.warn("At a Glance $id could not take a tap", it) }
                askIn(0L)
            }
        }
    }

    private val colors = WallpaperManager.OnColorsChangedListener { colors, which -> if (which and WallpaperManager.FLAG_SYSTEM != 0) ink(colors) }

    override fun onStart() {
        host.context.registerReceiver(taps, IntentFilter(tapAction()), Context.RECEIVER_NOT_EXPORTED)
        if (category != null) GlanceInbox.acquire(host.context, host.logger, told)
        worker?.post {
            runCatching {
                val manager = host.context.getSystemService(WallpaperManager::class.java) ?: return@runCatching
                manager.addOnColorsChangedListener(colors, worker!!)
                ink(manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM))
            }.onFailure { host.logger.warn("Wallpaper colours could not be read for At a Glance $id", it) }
        }
        super.onStart()
    }

    override fun onStop() {
        super.onStop()
        if (category != null) GlanceInbox.release(told)
        runCatching { host.context.unregisterReceiver(taps) }
        runCatching { host.context.getSystemService(WallpaperManager::class.java)?.removeOnColorsChangedListener(colors) }
        GlanceScenes.forget(id)
        card = null
        item = null
    }

    override fun onCardSizeChanged() = runOnWorker(redraw)

    private fun ink(colors: WallpaperColors?) {
        val dark = colors != null && colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
        if (dark == GlanceScenes.darkInk && item != null) return
        GlanceScenes.darkInk = dark
        runOnWorker(redraw)
    }

    private fun tapAction() = "${host.context.packageName}.PLE_GLANCE_TAP_$id"

    /** What this card counts for itself, kept over a launcher restart and in no backup. */
    protected var state: String?
        get() = LauncherSettings.preferences(host.context).getString(GlanceOptions.STATE_PREFIX + id, null)
        set(value) = LauncherSettings.preferences(host.context).edit().putString(GlanceOptions.STATE_PREFIX + id, value).apply()

    protected fun store(name: String, value: String) =
        LauncherSettings.preferences(host.context).edit().putString(GlanceOptions.key(id, name), value).apply()

    // ---- Drawing ------------------------------------------------------------------------------

    /**
     * [card] as remote views, sized from the room a card has ([GlanceHost.cardSize]): the picture is as
     * tall as the card, and the three lines (or two and the strip) share its height.
     */
    private fun draw(card: SceneCard, key: String): GlanceItem {
        val context = host.context
        val scene = card.scene
        GlanceScenes.put(key, scene)
        val strip = scene.strip != Strip.NONE
        val ink = if (GlanceScenes.darkInk) DARK_INK else LIGHT_INK
        val art = ((host.cardSize?.height ?: DEFAULT_HEIGHT_DP).toFloat() - 2 * VERTICAL_DP).coerceIn(MIN_ART_DP, MAX_ART_DP)
        val stripHeight = if (strip) art * STRIP_SHARE else 0f
        val font = context.resources.configuration.fontScale.coerceAtMost(MAX_FONT_SCALE)
        val lines = CAPTION_DP + TITLE_DP + if (strip) 0f else DETAIL_DP
        val scale = minOf(1f, (art - stripHeight - if (strip) STRIP_GAP_DP else 0f) / (lines * LINE * font))
        // With a strip the detail moves up beside the card's name, so nothing said is lost.
        val name = host.string(titleRes)
        val caption = if (strip && card.detail != null) card.detail else name
        val open = card.tap ?: card.open?.let { PendingIntent.getActivity(context, id.hashCode(), it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        val views = RemoteViews(host.modulePackage, R.layout.glance_scene_card).apply {
            setTextViewText(R.id.glance_scene_key, key)
            setViewPadding(R.id.glance_scene_root, 0, 0, 0, host.cardInset)
            setViewLayoutWidth(R.id.glance_scene_art, art, TypedValue.COMPLEX_UNIT_DIP)
            setViewLayoutHeight(R.id.glance_scene_art, art, TypedValue.COMPLEX_UNIT_DIP)
            fun line(view: Int, text: String?, size: Float) {
                setViewVisibility(view, if (text.isNullOrEmpty()) View.GONE else View.VISIBLE)
                setTextViewText(view, text)
                setTextColor(view, ink)
                setTextViewTextSize(view, TypedValue.COMPLEX_UNIT_DIP, size * scale * font)
            }
            line(R.id.glance_scene_caption, caption, CAPTION_DP)
            line(R.id.glance_scene_title, card.title, TITLE_DP)
            line(R.id.glance_scene_detail, card.detail.takeIf { !strip }, DETAIL_DP)
            setViewVisibility(R.id.glance_scene_strip, if (strip) View.VISIBLE else View.GONE)
            if (strip) setViewLayoutHeight(R.id.glance_scene_strip, stripHeight, TypedValue.COMPLEX_UNIT_DIP)
            setContentDescription(R.id.glance_scene_root, (listOf(name, card.title, card.detail) + scene.pills.map { it.label }).filterNotNull().joinToString(", "))
            if (open != null) setOnClickPendingIntent(R.id.glance_scene_root, open)
            if (card.action != 0) {
                setContentDescription(R.id.glance_scene_art, host.string(card.action))
                setOnClickPendingIntent(
                    R.id.glance_scene_art,
                    PendingIntent.getBroadcast(context, 0, Intent(tapAction()).setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE),
                )
            }
        }
        return GlanceItem(title = card.title, subtitle = card.detail, icon = icon(look.icon), tap = open, remoteViews = views, live = card.live)
    }

    private companion object {
        val WEB = setOf("https", "http", "geo")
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
        const val LINE = 1.32f
        const val MAX_FONT_SCALE = 1.3f
    }
}
