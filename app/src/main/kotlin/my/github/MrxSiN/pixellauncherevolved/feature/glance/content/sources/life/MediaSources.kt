package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life

import android.app.Notification
import android.app.PendingIntent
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

import java.util.concurrent.CopyOnWriteArrayList

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.core.Logger
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceItem
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOption
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOptions
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.more.NotificationFeed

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
        val controller: MediaController,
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
                override fun onMetadataChanged(metadata: MediaMetadata?) = pick()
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

    /** Main thread: a playing session first, otherwise the one that played last; told only on a change. */
    private fun pick() {
        val all = controllers.values
        val chosen = all.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: all.filter { it.metadata != null }.maxByOrNull { it.playbackState?.lastPositionUpdateTime ?: 0L }
        val before = track
        val next = chosen?.let { snapshot(it, before) }
        if (next?.title == before?.title && next?.artist == before?.artist && next?.playing == before?.playing && next?.pkg == before?.pkg) {
            if (next != null && before != null && next.controller !== before.controller) track = next
            return
        }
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
        val art = if (same) before!!.art else artOf(metadata)
        // A session first seen paused stopped when its state last changed, not when the launcher started.
        val pausedAt = when {
            playing -> 0L
            same && !before!!.playing -> before.pausedAt
            before != null && before.pkg == pkg && before.playing -> SystemClock.elapsedRealtime()
            else -> controller.playbackState?.lastPositionUpdateTime?.takeIf { it > 0 } ?: SystemClock.elapsedRealtime()
        }
        return Track(title, artist, app, pkg, art, playing, pausedAt, controller.sessionActivity, controller)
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

/** A source fed by [MediaWatch]; [build] runs on the main thread on each change of track or state. */
abstract class MediaSource(id: String, kind: Kind, title: Int, description: Int) : ItemSource(id, kind, title, description) {

    private val changed: () -> Unit = { publish(MediaWatch.track?.let(::build)) }

    protected abstract fun build(track: MediaWatch.Track): GlanceItem?

    override fun onStart() {
        MediaWatch.acquire(host.context, host.logger, host.main, changed)
        changed()
    }

    override fun onStop() = MediaWatch.release(changed)

    override fun onOptionsChanged() = changed()

    protected fun byline(track: MediaWatch.Track): String = track.artist?.let { host.string(R.string.glance_life_music_byline, it, track.app) } ?: track.app.toString()

    protected fun openApp(track: MediaWatch.Track): Intent? = if (track.open == null) launch(track.pkg) else null
}

/** The song playing now: its art, title, artist and app; a tap opens the player. */
class NowPlayingCard : MediaSource("now_playing", Kind.CARD, R.string.glance_life_now_playing_title, R.string.glance_life_now_playing_description) {
    override fun build(track: MediaWatch.Track): GlanceItem? {
        if (!track.playing) return null
        return GlanceItem(
            title = track.title,
            subtitle = byline(track),
            icon = track.art ?: host.icon(R.drawable.ic_glance_music),
            tintIcon = track.art == null,
            tap = track.open,
            tapIntent = openApp(track),
        )
    }
}

/** The song playing now beside the date, as short as At a Glance allows. */
class MusicExtra : MediaSource("music", Kind.EXTRA, R.string.glance_life_music_title, R.string.glance_life_music_description) {
    override fun build(track: MediaWatch.Track): GlanceItem? {
        if (!track.playing) return null
        return GlanceItem(title = track.title, icon = host.icon(R.drawable.ic_glance_music), tap = track.open, tapIntent = openApp(track))
    }
}

/**
 * "Resume <song>" for a while after music stops; a tap plays it again through its session, from a
 * broadcast only this process can send itself.
 */
class ResumeCard : MediaSource("resume", Kind.CARD, R.string.glance_life_resume_title, R.string.glance_life_resume_description) {

    override val options = listOf(
        GlanceOption(
            FOR, R.string.glance_option_resume_for, GlanceOption.Type.CHOICE, R.string.glance_option_resume_15,
            listOf(GlanceOption.Choice("5", R.string.glance_option_resume_5), GlanceOption.Choice("60", R.string.glance_option_resume_60)),
            R.plurals.glance_unit_minutes,
        ),
    )

    private var tap: PendingIntent? = null
    private val expire = Runnable { onOptionsChanged() }

    private val play = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            runCatching { MediaWatch.track?.controller?.transportControls?.play() }.onFailure { host.logger.warn("Music could not be resumed", it) }
        }
    }

    override fun onStart() {
        val context = host.context
        val action = context.packageName + ACTION_SUFFIX
        context.registerReceiver(play, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
        tap = PendingIntent.getBroadcast(context, 1, Intent(action).setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE)
        super.onStart()
    }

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
        return GlanceItem(
            title = host.string(R.string.glance_life_resume_song, track.title),
            subtitle = byline(track),
            icon = track.art ?: host.icon(R.drawable.ic_glance_music),
            tintIcon = track.art == null,
            tap = tap,
        )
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

    protected fun text(sbn: StatusBarNotification, key: String): CharSequence? = sbn.notification.extras?.getCharSequence(key)?.takeIf { it.isNotEmpty() }
}

/**
 * The song Pixel's Now Playing heard nearby, from its notification, found by its channel (its id
 * names "ambientmusic") rather than by package, so a renamed app still matches.
 */
class AmbientMusicCard : FeedSource("ambient_music", Kind.CARD, R.string.glance_life_ambient_title, R.string.glance_life_ambient_description) {
    override fun pick(list: Array<StatusBarNotification>): GlanceItem? {
        val sbn = list.filter { it.notification.channelId?.contains(CHANNEL_MARK, ignoreCase = true) == true }.maxByOrNull { it.postTime } ?: return null
        val title = text(sbn, Notification.EXTRA_TITLE) ?: return null
        return GlanceItem(
            title = title,
            subtitle = text(sbn, Notification.EXTRA_TEXT) ?: host.string(R.string.glance_life_ambient_heard),
            icon = host.icon(R.drawable.ic_glance_music),
            tap = sbn.notification.contentIntent,
        )
    }

    private companion object {
        const val CHANNEL_MARK = "ambientmusic"
    }
}

/**
 * What is going on right now: the newest promoted ongoing notification (Android's Live Updates:
 * directions, a delivery or ride on its way), else an ongoing call, navigation, stopwatch or
 * progress notification (not media players: the music sources cover those); its title, text and progress, a tap opening it.
 */
class LiveActivityCard : FeedSource("live", Kind.CARD, R.string.glance_life_live_title, R.string.glance_life_live_description) {
    override fun pick(list: Array<StatusBarNotification>): GlanceItem? {
        val own = host.context.packageName
        val candidates = list.filter { it.isOngoing && it.packageName != own && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
        val sbn = candidates.filter { it.notification.flags and Notification.FLAG_PROMOTED_ONGOING != 0 }.maxByOrNull { it.postTime }
            ?: candidates.filter { it.notification.category in LIVE_CATEGORIES }.maxByOrNull { it.postTime }
            ?: return null
        val n = sbn.notification
        val title = text(sbn, Notification.EXTRA_TITLE) ?: n.shortCriticalText ?: return null
        val extras = n.extras
        val max = extras?.getInt(Notification.EXTRA_PROGRESS_MAX) ?: 0
        val progress = if (max > 0) host.string(R.string.glance_life_live_progress, (extras!!.getInt(Notification.EXTRA_PROGRESS) * 100L / max).toInt()) else null
        val body = text(sbn, Notification.EXTRA_TEXT)?.toString()
        return GlanceItem(
            title = title,
            subtitle = listOfNotNull(body, progress).joinToString(" · ").ifEmpty { null },
            icon = n.smallIcon,
            tap = n.contentIntent,
        )
    }

    private companion object {
        val LIVE_CATEGORIES = setOf(Notification.CATEGORY_NAVIGATION, Notification.CATEGORY_CALL, Notification.CATEGORY_STOPWATCH, Notification.CATEGORY_PROGRESS)
    }
}
