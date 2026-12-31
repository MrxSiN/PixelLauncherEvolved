package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri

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
    var tap: PendingIntent? = null
    var open: Intent? = null
}

/** The picture and strip a kind of card has unless its data says otherwise. */
internal class SceneLook(
    val art: Art, @param:DrawableRes val icon: Int, val lobes: Int, val strip: Strip = Strip.WAVE
)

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

    private val told: () -> Unit = { askIn(0L) }

    /** Worker thread: what to show now, or null for nothing. */
    protected abstract fun read(): SceneCard?

    /** The card Demo shows while there is nothing real. */
    protected abstract fun sample(): SceneCard

    /** Worker thread: the card's picture was tapped, on a card with an action. */
    protected open fun onTap() {}

    /** Last word on how a card looks, a plugin's too. */
    protected open fun dressed(scene: GlanceScene): GlanceScene = scene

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
        icon = host.icon(look.icon), lobes = look.lobes, progress = push.progress, values = push.values, pills = push.items.map(::pill),
    )

    protected fun pill(item: Pair<String, String>) = Pill("${item.first} ${item.second}".trim(), GlancePush.level(item.second))

    /** A web or map address, or an app by its package; nothing else may be started from a card. */
    private fun open(target: String?): Intent? {
        if (target == null) return null
        val uri = Uri.parse(target)
        return if (uri.scheme in WEB) Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) else launch(target)
    }

    protected fun look(progress: Float = -1f, strip: Strip = Strip.NONE, steps: Int = 4) =
        GlanceScene(look.art, strip, host.icon(look.icon), progress = progress, lobes = look.lobes, steps = steps)

    final override fun fetch(): GlanceItem? = (pushed() ?: read())?.let(::item)

    private fun item(card: SceneCard) = GlanceItem(
        title = card.title, subtitle = card.detail, icon = host.icon(look.icon), tap = card.tap, tapIntent = card.open, live = card.live, scene = dressed(card.scene),
        action = if (card.action == 0) null else PendingIntent.getBroadcast(host.context, 0, Intent(tapAction()).setPackage(host.context.packageName), PendingIntent.FLAG_IMMUTABLE),
        actionRes = card.action,
    )

    override fun preview(moment: GlanceMoment): GlanceItem? = content() ?: item(sample())

    override fun example(): GlanceItem? = item(sample())

    // ---- Life ---------------------------------------------------------------------------------

    private val taps = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            worker?.post {
                runCatching { onTap() }.onFailure { host.logger.warn("At a Glance $id could not take a tap", it) }
                askIn(0L)
            }
        }
    }

    override fun onStart() {
        host.context.registerReceiver(taps, IntentFilter(tapAction()), Context.RECEIVER_NOT_EXPORTED)
        if (category != null) GlanceInbox.acquire(host.context, host.logger, told)
        super.onStart()
    }

    override fun onStop() {
        super.onStop()
        if (category != null) GlanceInbox.release(told)
        runCatching { host.context.unregisterReceiver(taps) }
    }

    private fun tapAction() = "${host.context.packageName}.PLE_GLANCE_TAP_$id"

    /** What this card counts for itself, kept over a launcher restart and in no backup. */
    protected var state: String?
        get() = LauncherSettings.preferences(host.context).getString(GlanceOptions.STATE_PREFIX + id, null)
        set(value) = LauncherSettings.preferences(host.context).edit().putString(GlanceOptions.STATE_PREFIX + id, value).apply()

    protected fun store(name: String, value: String) =
        LauncherSettings.preferences(host.context).edit().putString(GlanceOptions.key(id, name), value).apply()

    private companion object {
        val WEB = setOf("https", "http", "geo")
    }
}
