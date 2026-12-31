package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life

import android.app.Notification
import android.app.PendingIntent
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.util.concurrent.CopyOnWriteArrayList
import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.core.Logger
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceItem
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceMoment
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOption
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOptions
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceWhen
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Art
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Strip
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.more.NotificationFeed
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.more.NotificationPick

/**
 * What is playing, from the system's media sessions, shared by the music sources.
 *
 * `MediaSessionManager.getActiveSessions` answers an app whose notification listener the person
 * allowed; Pixel Launcher's own listener (found by its service interface, not by name) holds that
 * access, so no permission is added. One sessions listener and one controller callback per session,
 * all on the main thread; [Track] snapshots are built only when a session's metadata or state
 * changes, never per At a Glance update. Counted users: watching runs from the first [acquire] to the
 * last [release].
 */
object MediaWatch {

    private const val SETTLE_MS = 600L
    private const val MAX_HOLD_MS = 1_500L

    class Track(
        val title: String,
        val artist: String?,
        val app: CharSequence,
        val pkg: String,
        val art: Icon?,
        val playing: Boolean,
        /** Elapsed realtime it last stopped playing; 0 while playing. */
        val pausedAt: Long,
        val open: PendingIntent?,
        /** Null only in an example. */
        val controller: MediaController?,
        /** [metadataChanges] when [art] was read; a later metadata change reads it again (a placeholder cover, then the real one). */
        val artRead: Int,
    )

    @Volatile var track: Track? = null
        private set

    private val users = CopyOnWriteArrayList<() -> Unit>()
    private var manager: MediaSessionManager? = null
    private var listener: ComponentName? = null
    private var context: Context? = null
    private var logger: Logger? = null
    private var main: Handler? = null
    private val controllers = HashMap<MediaSession, MediaController>()

    /** A session's token, as the key its callback is kept under. */
    private class MediaSession(val token: android.media.session.MediaSession.Token) {
        override fun equals(other: Any?) = other is MediaSession && other.token == token
        override fun hashCode() = token.hashCode()
    }

    private val callbacks = HashMap<MediaSession, MediaController.Callback>()

    /** Main thread: counts metadata changes, so a cover is scaled again only after one. */
    private var metadataChanges = 0

    private val sessions = MediaSessionManager.OnActiveSessionsChangedListener { list -> follow(list.orEmpty()) }

    /** Main thread. */
    fun acquire(context: Context, logger: Logger, main: Handler, user: () -> Unit) {
        users += user
        if (manager != null) return
        this.context = context
        this.logger = logger
        this.main = main
        val component = context.packageManager.queryIntentServices(
            Intent(NotificationListenerService.SERVICE_INTERFACE).setPackage(context.packageName), 0,
        ).firstOrNull()?.serviceInfo?.let { ComponentName(it.packageName, it.name) }
        if (component == null) {
            logger.warn("This launcher has no notification listener; the music sources show nothing")
            return
        }
        listener = component
        val sm = context.getSystemService(MediaSessionManager::class.java) ?: return
        runCatching {
            sm.addOnActiveSessionsChangedListener(sessions, component, main)
            manager = sm
            follow(sm.getActiveSessions(component))
        }.onFailure { logger.warn("Media sessions could not be read (is Pixel Launcher's notification access off?)", it) }
    }

    /** Main thread. */
    fun release(user: () -> Unit) {
        users -= user
        if (users.isNotEmpty()) return
        runCatching { manager?.removeOnActiveSessionsChangedListener(sessions) }
        for ((key, callback) in callbacks) controllers[key]?.unregisterCallback(callback)
        callbacks.clear()
        controllers.clear()
        manager = null
        track = null
    }

    /** Main thread: one callback per session, dropped when its session goes. */
    private fun follow(list: List<MediaController>) {
        val live = HashSet<MediaSession>()
        for (controller in list) {
            val key = MediaSession(controller.sessionToken)
            live += key
            if (key in callbacks) continue
            val callback = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) = pick()
                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    metadataChanges++
                    pick()
                }
                override fun onSessionDestroyed() = pick()
            }
            controller.registerCallback(callback, main!!)
            callbacks[key] = callback
            controllers[key] = controller
        }
        for (key in callbacks.keys.filter { it !in live }) {
            controllers.remove(key)?.unregisterCallback(callbacks.getValue(key))
            callbacks.remove(key)
        }
        pick()
    }

    /** Uptime the current hold began ([pick]); 0 while nothing is held. */
    private var holdSince = 0L
    private val settle = Runnable { pick(settled = true) }

    /**
     * Main thread: a playing session first, otherwise the one that played last; told only on a change.
     * A change that is likely passing is held up to [MAX_HOLD_MS], looked at again [SETTLE_MS] after
     * the last callback: a player skipping songs reports itself stopped for a moment and sends the new
     * song with a placeholder cover (Spotify: a grey disc) before its own, and the cards would flash to
     * Resume and to the placeholder in between.
     */
    private fun pick(settled: Boolean = false) {
        val all = controllers.values
        val chosen = all.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: all.filter { it.metadata != null }.maxByOrNull { it.playbackState?.lastPositionUpdateTime ?: 0L }
        val before = track
        val next = chosen?.let { snapshot(it, before) }
        if (next?.title == before?.title && next?.artist == before?.artist && next?.playing == before?.playing && next?.pkg == before?.pkg &&
            next?.art === before?.art
        ) {
            if (next != null && before != null && next.controller !== before.controller) track = next
            holdSince = 0L
            main?.removeCallbacks(settle)
            return
        }
        val passing = !settled && before != null && next != null &&
            ((before.playing && !next.playing) || next.title != before.title)
        if (passing) {
            val now = SystemClock.uptimeMillis()
            if (holdSince == 0L) holdSince = now
            if (now - holdSince < MAX_HOLD_MS) {
                main?.removeCallbacks(settle)
                main?.postDelayed(settle, SETTLE_MS)
                return
            }
        }
        holdSince = 0L
        main?.removeCallbacks(settle)
        track = next
        for (user in users) runCatching { user() }
    }

    private fun snapshot(controller: MediaController, before: Track?): Track? {
        val metadata = controller.metadata ?: return null
        val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() } ?: return null
        val artist = (metadata.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST))?.takeIf { it.isNotBlank() }
        val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
        val pm = context!!.packageManager
        val pkg = controller.packageName
        val app = runCatching { pm.getApplicationInfo(pkg, 0).loadLabel(pm) }.getOrDefault(pkg)
        val same = before != null && before.pkg == pkg && before.title == title
        val art = if (same && before!!.artRead == metadataChanges) before.art else artOf(metadata)
        // A session first seen paused stopped when its state last changed, not when the launcher started.
        val pausedAt = when {
            playing -> 0L
            same && !before!!.playing -> before.pausedAt
            before != null && before.pkg == pkg && before.playing -> SystemClock.elapsedRealtime()
            else -> controller.playbackState?.lastPositionUpdateTime?.takeIf { it > 0 } ?: SystemClock.elapsedRealtime()
        }
        return Track(title, artist, app, pkg, art, playing, pausedAt, controller.sessionActivity, controller, metadataChanges)
    }

    /** The album art, scaled down once per track so a card never carries a full-size bitmap. */
    private fun artOf(metadata: MediaMetadata): Icon? {
        val bitmap = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: return null
        val side = ART_SIZE
        val scaled = if (bitmap.width <= side && bitmap.height <= side) bitmap else Bitmap.createScaledBitmap(bitmap, side, side, true)
        return Icon.createWithBitmap(scaled)
    }

    private const val ART_SIZE = 128
}

/**
 * A source fed by [MediaWatch]. Cards are this module's own layout as remote views
 * ([R.layout.glance_music_card]): cover, app, song and artist. Their text follows the wallpaper's
 * dark-text hint, read on the shared worker and again only when the wallpaper's colours change.
 */
abstract class MediaSource(id: String, kind: Kind, title: Int, description: Int) : ItemSource(id, kind, title, description) {

    /** What both music cards let the person choose. */
    protected val cardOptions = listOf(
        GlanceOption(
            COVER, R.string.glance_option_music_cover, GlanceOption.Type.CHOICE, R.string.glance_option_music_cover_square,
            listOf(GlanceOption.Choice(ROUND, R.string.glance_option_music_cover_round)),
        ),
        GlanceOptions.toggle(APP, R.string.glance_option_music_app),
        GlanceOptions.toggle(ARTIST, R.string.glance_option_music_by),
    )

    @Volatile private var darkText = false

    private val changed: () -> Unit = { publish(MediaWatch.track?.let(::build), force = true) }

    private val colors = WallpaperManager.OnColorsChangedListener { colors, which ->
        if (which and WallpaperManager.FLAG_SYSTEM != 0) {
            darkText = dark(colors)
            host.main.post(changed)
        }
    }

    protected abstract fun build(track: MediaWatch.Track): GlanceItem?

    /** The last song, else a made-up one. */
    protected fun exampleTrack(): MediaWatch.Track = MediaWatch.track ?: MediaWatch.Track(
        host.string(R.string.studio_sample_song), host.string(R.string.studio_sample_artist), host.string(R.string.studio_sample_player), host.modulePackage,
        art = null, playing = true, pausedAt = 0L, open = null, controller = null, artRead = 0,
    )

    override fun onStart() {
        MediaWatch.acquire(host.context, host.logger, host.main, changed)
        changed()
        if (kind != Kind.CARD) return
        val handler = worker ?: return
        handler.post {
            runCatching {
                val manager = host.context.getSystemService(WallpaperManager::class.java) ?: return@runCatching
                manager.addOnColorsChangedListener(colors, handler)
                darkText = dark(manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM))
                host.main.post(changed)
            }.onFailure { host.logger.warn("Wallpaper colours could not be read for the music cards", it) }
        }
    }

    override fun onStop() {
        MediaWatch.release(changed)
        if (kind == Kind.CARD) runCatching { host.context.getSystemService(WallpaperManager::class.java)?.removeOnColorsChangedListener(colors) }
    }

    override fun onOptionsChanged() = changed()

    override fun onCardSizeChanged() = changed()

    private fun dark(colors: WallpaperColors?): Boolean = colors != null && colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0

    protected fun byline(track: MediaWatch.Track): String = track.artist?.let { host.string(R.string.glance_life_music_byline, it, track.app) } ?: track.app.toString()

    /** Demo: a plain music item for when nothing is playing for real, named by [title]. */
    protected fun standIn(@androidx.annotation.StringRes title: Int) = GlanceItem(title = host.string(title), icon = host.icon(R.drawable.ic_glance_music))

    protected fun openApp(track: MediaWatch.Track): Intent? = if (track.open == null) launch(track.pkg) else null

    /**
     * The music card for [track]: a [visualizer] frame while [playing] (null for none), else a play
     * button that sends [play]. Cover, text and visualizer are sized from the card's measured room
     * ([GlanceHost.cardSize]), the text in dp scaled by the font size, so nothing is clipped.
     */
    protected fun card(track: MediaWatch.Track, caption: CharSequence, playing: Boolean, play: PendingIntent?, visualizer: String? = null): GlanceItem {
        val context = host.context
        val open = track.open ?: launch(track.pkg)?.let { PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE) }
        val ink = if (darkText) DARK_INK else LIGHT_INK
        MusicVisualizer.darkText = darkText
        val room = host.cardSize
        val roomHeight = (room?.height ?: DEFAULT_HEIGHT_DP).toFloat()
        val roomWidth = (room?.width ?: DEFAULT_WIDTH_DP).toFloat()
        val art = (roomHeight - 2 * VERTICAL_DP).coerceIn(MIN_ART_DP, MAX_ART_DP)
        // Caption, title and artist take about 0.96 of their summed sizes in line height; keep them inside the cover's height.
        val fontScale = context.resources.configuration.fontScale.coerceAtMost(MAX_FONT_SCALE)
        val textScale = minOf(1f, art / ((CAPTION_DP + TITLE_DP + ARTIST_DP) * LINE * fontScale))
        val views = RemoteViews(host.modulePackage, R.layout.glance_music_card).apply {
            setViewPadding(R.id.glance_music_root, 0, 0, 0, host.cardInset)
            if (option(COVER) == ROUND) setInt(R.id.glance_music_art, "setBackgroundResource", R.drawable.glance_music_art_round)
            setViewLayoutWidth(R.id.glance_music_art, art, TypedValue.COMPLEX_UNIT_DIP)
            setViewLayoutHeight(R.id.glance_music_art, art, TypedValue.COMPLEX_UNIT_DIP)
            setTextViewTextSize(R.id.glance_music_caption, TypedValue.COMPLEX_UNIT_DIP, CAPTION_DP * textScale * fontScale)
            setTextViewTextSize(R.id.glance_music_title, TypedValue.COMPLEX_UNIT_DIP, TITLE_DP * textScale * fontScale)
            setTextViewTextSize(R.id.glance_music_artist, TypedValue.COMPLEX_UNIT_DIP, ARTIST_DP * textScale * fontScale)
            if (playing && visualizer != null) {
                setViewVisibility(R.id.glance_music_viz, View.VISIBLE)
                // The round styles: a square as tall as the cover; the others a wide strip.
                val round = MusicVisualizer.round(visualizer)
                setViewLayoutWidth(R.id.glance_music_viz, if (round) art else (roomWidth * VIZ_SHARE).coerceIn(MIN_VIZ_DP, MAX_VIZ_DP), TypedValue.COMPLEX_UNIT_DIP)
                setViewLayoutHeight(R.id.glance_music_viz, if (round) art else art * VIZ_HEIGHT, TypedValue.COMPLEX_UNIT_DIP)
            }
            if (track.art != null) {
                setImageViewIcon(R.id.glance_music_art, track.art)
            } else {
                val pad = (context.resources.displayMetrics.density * NO_ART_PADDING_DP).toInt()
                setImageViewIcon(R.id.glance_music_art, host.icon(R.drawable.ic_glance_music))
                setViewPadding(R.id.glance_music_art, pad, pad, pad, pad)
                setInt(R.id.glance_music_art, "setColorFilter", context.getColor(android.R.color.system_accent1_800))
            }
            setTextViewText(R.id.glance_music_caption, caption)
            setViewVisibility(R.id.glance_music_caption, if (on(APP)) View.VISIBLE else View.GONE)
            setTextViewText(R.id.glance_music_title, track.title)
            setTextViewText(R.id.glance_music_artist, track.artist ?: "")
            setViewVisibility(R.id.glance_music_artist, if (track.artist == null || !on(ARTIST)) View.GONE else View.VISIBLE)
            for (text in TEXTS) setTextColor(text, ink)
            setContentDescription(R.id.glance_music_root, listOfNotNull(caption, track.title, track.artist).joinToString(", "))
            if (open != null) setOnClickPendingIntent(R.id.glance_music_root, open)
            if (!playing && play != null) {
                setViewVisibility(R.id.glance_music_play, View.VISIBLE)
                setOnClickPendingIntent(R.id.glance_music_play, play)
            }
        }
        return GlanceItem(
            title = track.title,
            subtitle = byline(track),
            icon = track.art ?: host.icon(R.drawable.ic_glance_music),
            tintIcon = track.art == null,
            tap = open,
            remoteViews = views,
        )
    }

    private companion object {
        const val COVER = "cover"
        const val ROUND = "round"
        const val APP = "app"
        const val ARTIST = "artist"
        const val LIGHT_INK = 0xFFFFFFFF.toInt()
        const val DARK_INK = 0xE6000000.toInt()
        const val NO_ART_PADDING_DP = 14f
        const val DEFAULT_WIDTH_DP = 400
        const val DEFAULT_HEIGHT_DP = 96
        const val VERTICAL_DP = 6f
        const val MIN_ART_DP = 44f
        const val MAX_ART_DP = 132f
        const val CAPTION_DP = 14f
        const val TITLE_DP = 22f
        const val ARTIST_DP = 16f
        const val LINE = 1.32f
        const val MAX_FONT_SCALE = 1.3f
        const val VIZ_SHARE = 0.24f
        const val MIN_VIZ_DP = 56f
        const val MAX_VIZ_DP = 140f
        const val VIZ_HEIGHT = 0.62f
        val TEXTS = intArrayOf(R.id.glance_music_caption, R.id.glance_music_title, R.id.glance_music_artist)
    }
}

/**
 * The song playing now: its cover, title, artist and app, with a visualizer of the sound itself
 * ([MusicVisualizer], in the style chosen, or none); a tap opens the player.
 */
class NowPlayingCard : MediaSource("now_playing", Kind.CARD, R.string.glance_life_now_playing_title, R.string.glance_life_now_playing_description) {

    override val options = listOf(
        GlanceOption(
            VISUALIZER, R.string.glance_option_visualizer, GlanceOption.Type.CHOICE, R.string.glance_option_visualizer_bars,
            listOf(
                GlanceOption.Choice(MusicVisualizer.MIRROR, R.string.glance_option_visualizer_mirror),
                GlanceOption.Choice(MusicVisualizer.WAVE, R.string.glance_option_visualizer_wave),
                GlanceOption.Choice(MusicVisualizer.DOTS, R.string.glance_option_visualizer_dots),
                GlanceOption.Choice(MusicVisualizer.CIRCLE, R.string.glance_option_visualizer_circle),
                GlanceOption.Choice(MusicVisualizer.BLOOM, R.string.glance_option_visualizer_bloom),
                GlanceOption.Choice(MusicVisualizer.SPECTRUM, R.string.glance_option_visualizer_spectrum),
                GlanceOption.Choice(MusicVisualizer.RING_BARS, R.string.glance_option_visualizer_ring_bars),
                GlanceOption.Choice(MusicVisualizer.OFF, R.string.glance_option_visualizer_off),
            ),
        ),
    ) + cardOptions

    override fun build(track: MediaWatch.Track): GlanceItem? {
        val style = option(VISUALIZER) ?: MusicVisualizer.BARS
        val shown = track.playing && style != MusicVisualizer.OFF
        MusicVisualizer.style = style
        host.main.post { MusicVisualizer.want(shown, host.logger, host.main) }
        return if (track.playing) card(track, track.app, playing = true, play = null, visualizer = style.takeIf { shown }) else null
    }

    override fun example(): GlanceItem? {
        val style = option(VISUALIZER) ?: MusicVisualizer.BARS
        MusicVisualizer.style = style
        return exampleTrack().let { card(it, it.app, playing = true, play = null, visualizer = style.takeIf { it != MusicVisualizer.OFF }) }
    }

    override fun onStop() {
        host.main.post { MusicVisualizer.want(false, host.logger, host.main) }
        super.onStop()
    }

    /** Demo: shown while the moment has music playing: the real card, else the last song as if playing, else a plain card. */
    override fun preview(moment: GlanceMoment): GlanceItem? {
        if (!moment.has(GlanceWhen.MUSIC)) return null
        return content() ?: MediaWatch.track?.let { card(it, it.app, playing = true, play = null) } ?: standIn(R.string.glance_life_now_playing_title)
    }

    private companion object {
        const val VISUALIZER = "visualizer"
    }
}

/** The song playing now beside the date, as short as At a Glance allows. */
class MusicExtra : MediaSource("music", Kind.EXTRA, R.string.glance_life_music_title, R.string.glance_life_music_description) {
    override val options = listOf(
        GlanceOption(
            SHOW, R.string.glance_option_music_show, GlanceOption.Type.CHOICE, R.string.glance_option_music_song,
            listOf(GlanceOption.Choice(ARTIST, R.string.glance_option_music_artist), GlanceOption.Choice(BOTH, R.string.glance_option_music_both)),
        ),
    )

    override fun build(track: MediaWatch.Track): GlanceItem? = if (track.playing) item(track) else null

    override fun example(): GlanceItem? = item(exampleTrack())

    private fun said(track: MediaWatch.Track): String = when (option(SHOW)) {
        ARTIST -> track.artist ?: track.title
        BOTH -> listOfNotNull(track.title, track.artist).joinToString(" · ")
        else -> track.title
    }

    private companion object {
        const val SHOW = "show"
        const val ARTIST = "artist"
        const val BOTH = "both"
    }

    private fun item(track: MediaWatch.Track) = GlanceItem(title = said(track), icon = host.icon(R.drawable.ic_glance_music), tap = track.open, tapIntent = openApp(track))

    /** Demo: shown while the moment has music playing: the real item, else the last song as if playing, else a plain one. */
    override fun preview(moment: GlanceMoment): GlanceItem? {
        if (!moment.has(GlanceWhen.MUSIC)) return null
        return content() ?: MediaWatch.track?.let(::item) ?: standIn(R.string.glance_life_music_title)
    }
}

/**
 * "Continue listening" for a while after music stops: the cover, song and artist with a play
 * button that plays it again through its session, from a broadcast only this process can send
 * itself; the rest of the card opens the player.
 */
class ResumeCard : MediaSource("resume", Kind.CARD, R.string.glance_life_resume_title, R.string.glance_life_resume_description) {

    override val options = listOf(
        GlanceOption(
            FOR, R.string.glance_option_resume_for, GlanceOption.Type.CHOICE, R.string.glance_option_resume_15,
            listOf(GlanceOption.Choice("5", R.string.glance_option_resume_5), GlanceOption.Choice("60", R.string.glance_option_resume_60)),
            R.plurals.glance_unit_minutes, number = 15,
        ),
    ) + cardOptions

    override val showsFor: Boolean get() = true

    private var tap: PendingIntent? = null
    private val expire = Runnable { onOptionsChanged() }

    private val play = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            runCatching { MediaWatch.track?.controller?.transportControls?.play() }.onFailure { host.logger.warn("Music could not be resumed", it) }
        }
    }

    override fun onStart() {
        val context = host.context
        context.registerReceiver(play, IntentFilter(context.packageName + ACTION_SUFFIX), Context.RECEIVER_NOT_EXPORTED)
        tap = playAgain()
        super.onStart()
    }

    private fun playAgain() = host.context.packageName.let { PendingIntent.getBroadcast(host.context, 1, Intent(it + ACTION_SUFFIX).setPackage(it), PendingIntent.FLAG_IMMUTABLE) }

    override fun example(): GlanceItem? = exampleTrack().let { card(it, caption(it), playing = false, play = playAgain()) }

    override fun onStop() {
        super.onStop()
        host.main.removeCallbacks(expire)
        runCatching { host.context.unregisterReceiver(play) }
    }

    override fun build(track: MediaWatch.Track): GlanceItem? {
        host.main.removeCallbacks(expire)
        if (track.playing) return null
        val left = track.pausedAt + GlanceOptions.number(option(FOR), DEFAULT_MINUTES) * 60_000L - SystemClock.elapsedRealtime()
        if (left <= 0) return null
        host.main.postDelayed(expire, left)
        host.main.post { MusicVisualizer.cardShown(host.main) }
        return card(track, caption(track), playing = false, play = tap)
    }

    private fun caption(track: MediaWatch.Track) = host.string(R.string.glance_life_resume_caption, track.app)

    /** Demo: hidden while the moment has music playing; otherwise the real card, else the last song as just stopped (nothing without one). */
    override fun preview(moment: GlanceMoment): GlanceItem? {
        if (moment.has(GlanceWhen.MUSIC)) return null
        return content() ?: MediaWatch.track?.let { card(it, caption(it), playing = false, play = tap) }
    }

    private companion object {
        const val FOR = "for"
        const val DEFAULT_MINUTES = 15
        const val ACTION_SUFFIX = ".PLE_GLANCE_RESUME"
    }
}

/**
 * A source fed by the launcher's notification listener ([NotificationFeed]), which runs only while
 * notification dots are on. A callback wakes the shared worker, which picks from
 * `getActiveNotifications()` ([pick]).
 */
abstract class FeedSource(id: String, kind: Kind, title: Int, description: Int) : ItemSource(id, kind, title, description) {

    private val read = Runnable { publish(NotificationFeed.active()?.let(::pick)) }
    private val changed: () -> Unit = { runOnWorker(read) }

    /** Worker thread. */
    protected abstract fun pick(list: Array<StatusBarNotification>): GlanceItem?

    override fun onStart() {
        NotificationFeed.register(changed)
        changed()
    }

    override fun onStop() = NotificationFeed.unregister(changed)

    override fun onOptionsChanged() = changed()

    protected fun text(sbn: StatusBarNotification, key: String): CharSequence? = sbn.notification.extras?.getCharSequence(key)?.takeIf { it.isNotEmpty() }
}

/**
 * The song Pixel's Now Playing heard nearby, from its notification, found by its channel (its id
 * names "ambientmusic") rather than by package, so a renamed app still matches.
 */
class AmbientMusicCard : FeedSource("ambient_music", Kind.CARD, R.string.glance_life_ambient_title, R.string.glance_life_ambient_description) {
    override val options = listOf(GlanceOptions.toggle(ARTIST, R.string.glance_option_ambient_artist))

    override fun pick(list: Array<StatusBarNotification>): GlanceItem? {
        val sbn = list.filter { it.notification.channelId?.contains(CHANNEL_MARK, ignoreCase = true) == true }.maxByOrNull { it.postTime } ?: return null
        val title = text(sbn, Notification.EXTRA_TITLE) ?: return null
        return item(title, text(sbn, Notification.EXTRA_TEXT)).copy(icon = sbn.notification.smallIcon ?: host.icon(R.drawable.ic_glance_music), tap = sbn.notification.contentIntent)
    }

    override fun example(): GlanceItem? = item(host.string(R.string.studio_sample_song), host.string(R.string.studio_sample_artist))

    private fun item(title: CharSequence, artist: CharSequence?) = GlanceItem(
        title = title,
        subtitle = artist?.takeIf { on(ARTIST) } ?: host.string(R.string.glance_life_ambient_heard),
        icon = host.icon(R.drawable.ic_glance_music),
        scene = GlanceScene(Art.VINYL, icon = host.icon(R.drawable.ic_glance_music)),
    )

    private companion object {
        const val ARTIST = "artist"
        const val CHANNEL_MARK = "ambientmusic"
    }
}

/**
 * What is going on right now: the newest promoted ongoing notification (Android's Live Updates:
 * directions, a delivery or ride on its way), else an ongoing call, navigation, stopwatch or
 * progress notification (not media players: the music sources cover those); its title, text and progress, a tap opening it.
 */
class LiveActivityCard : FeedSource("live", Kind.CARD, R.string.glance_life_live_title, R.string.glance_life_live_description) {
    override val options = listOf(
        GlanceOption(APPS, R.string.glance_notification_apps_title, GlanceOption.Type.APPS, R.string.glance_notification_apps_all),
        GlanceOptions.toggle(PROGRESS, R.string.glance_option_live_progress),
        GlanceOptions.toggle(TEXT, R.string.glance_option_live_text),
    )

    override fun pick(list: Array<StatusBarNotification>): GlanceItem? {
        val own = host.context.packageName
        val apps = NotificationPick.apps(option(APPS))
        val candidates = list.filter { (apps.isEmpty() || it.packageName in apps) && it.isOngoing && it.packageName != own && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
        val sbn = candidates.filter { it.notification.flags and Notification.FLAG_PROMOTED_ONGOING != 0 }.maxByOrNull { it.postTime }
            ?: candidates.filter { it.notification.category in LIVE_CATEGORIES }.maxByOrNull { it.postTime }
            ?: return null
        val n = sbn.notification
        val title = text(sbn, Notification.EXTRA_TITLE) ?: n.shortCriticalText ?: return null
        val extras = n.extras
        val max = extras?.getInt(Notification.EXTRA_PROGRESS_MAX) ?: 0
        val percent = if (max > 0) (extras!!.getInt(Notification.EXTRA_PROGRESS) * 100L / max).toInt().coerceIn(0, 100) else -1
        return item(title, text(sbn, Notification.EXTRA_TEXT), percent).copy(icon = n.smallIcon, tap = n.contentIntent)
    }

    override fun example(): GlanceItem? =
        item(host.string(R.string.studio_sample_ride), host.string(R.string.studio_sample_ride_text), 70).copy(icon = host.icon(R.drawable.ic_glance_directions))

    private fun item(title: CharSequence, text: CharSequence?, done: Int): GlanceItem {
        val percent = if (on(PROGRESS)) done else -1
        val progress = if (percent >= 0) host.string(R.string.glance_life_live_progress, percent) else null
        val body = text?.toString()?.takeIf { on(TEXT) }
        return GlanceItem(
            title = title,
            subtitle = listOfNotNull(body, progress).joinToString(" · ").ifEmpty { null },
            live = true,
            scene = GlanceScene(Art.COOKIE, if (percent >= 0) Strip.WAVE else Strip.NONE, progress = percent / 100f, lobes = 9),
        )
    }

    private companion object {
        const val APPS = "apps"
        const val PROGRESS = "progress"
        const val TEXT = "text"
        val LIVE_CATEGORIES = setOf(Notification.CATEGORY_NAVIGATION, Notification.CATEGORY_CALL, Notification.CATEGORY_STOPWATCH, Notification.CATEGORY_PROGRESS)
    }
}
