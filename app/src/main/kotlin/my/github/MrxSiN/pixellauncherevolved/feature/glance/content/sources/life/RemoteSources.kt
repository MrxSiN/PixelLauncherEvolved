package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.ContactsContract

import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceItem
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOption
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOptions
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.cards.GlanceCardTimes
import my.github.MrxSiN.pixellauncherevolved.glance.LifeWire

/**
 * A source that asks this module's app ([LifeWire]) on the shared worker: on start, on an option
 * change, each time the screen turns on once [every] has passed, and every [every] while it is on.
 */
abstract class RemoteSource(id: String, kind: Kind, title: Int, description: Int) : ItemSource(id, kind, title, description) {

    /** How often to ask again while the screen is on. */
    protected open val every: Long = 30 * 60_000L

    private var screenOn = false
    private var askedAt = 0L

    private val ask = Runnable {
        askedAt = SystemClock.elapsedRealtime()
        publish(runCatching { fetch() }.onFailure { host.logger.warn("At a Glance $id could not be read from this module's app", it) }.getOrNull())
        if (screenOn) runOnWorker(again, every)
    }
    private val again: Runnable = Runnable { if (screenOn) ask.run() }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val on = intent.action == Intent.ACTION_SCREEN_ON
            worker?.post {
                screenOn = on
                if (!on) worker?.removeCallbacks(again, this@RemoteSource)
                else if (SystemClock.elapsedRealtime() - askedAt >= every) runOnWorker(ask)
                else runOnWorker(again, every - (SystemClock.elapsedRealtime() - askedAt))
            }
        }
    }

    /** Worker thread: one call into this module's app, answered as what to show. */
    protected abstract fun fetch(): GlanceItem?

    override fun onStart() {
        val filter = IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) }
        host.context.registerReceiver(screen, filter, Context.RECEIVER_NOT_EXPORTED)
        worker?.post {
            screenOn = host.context.getSystemService(PowerManager::class.java)?.isInteractive == true
            runOnWorker(ask)
        }
    }

    override fun onStop() {
        runCatching { host.context.unregisterReceiver(screen) }
    }

    override fun onOptionsChanged() = runOnWorker(ask)

    /** Calls [method] in this module's app; null when it is denied, fails or cannot be reached. */
    protected fun call(method: String, arg: String? = null, extras: Bundle? = null): Bundle? =
        LifeWire.ok(host.context.contentResolver.call(LifeWire.authority(host.modulePackage), method, arg, extras))
}

/**
 * Today's weather for a place the person names: the high and low, or the hour rain is likely, and
 * now's temperature and sky. From Open-Meteo through this module's app (Pixel Launcher has no
 * Internet access); only the place name and its coordinates leave the phone.
 */
class WeatherCard : RemoteSource("weather", Kind.CARD, R.string.glance_life_weather_title, R.string.glance_life_weather_description) {

    override val options = listOf(
        GlanceOption(PLACE, R.string.glance_option_place, GlanceOption.Type.TEXT, R.string.glance_option_place_hint),
        GlanceOption(
            UNIT, R.string.glance_option_weather_unit, GlanceOption.Type.CHOICE, R.string.glance_option_weather_celsius,
            listOf(GlanceOption.Choice(FAHRENHEIT, R.string.glance_option_weather_fahrenheit)),
        ),
    )

    override fun fetch(): GlanceItem? {
        val place = option(PLACE)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val answer = call(LifeWire.METHOD_WEATHER, place, Bundle(1).apply { putBoolean(LifeWire.FAHRENHEIT, option(UNIT) == FAHRENHEIT) }) ?: return null
        val hours = answer.getLongArray(LifeWire.HOURS) ?: LongArray(0)
        val chances = answer.getIntArray(LifeWire.CHANCES) ?: IntArray(0)
        val now = System.currentTimeMillis()
        val from = hours.indexOfFirst { it + 3_600_000L > now }.coerceAtLeast(0)
        val rain = LifeLogic.rainAt(chances, from, RAIN_HOURS, RAIN_PERCENT)
        val high = Math.round(answer.getDouble(LifeWire.HIGH))
        val low = Math.round(answer.getDouble(LifeWire.LOW))
        val title = if (rain >= 0 && rain < hours.size) {
            host.string(R.string.glance_life_weather_rain, clock(hours[rain]), chances[rain])
        } else {
            host.string(R.string.glance_life_weather_range, high, low)
        }
        val sky = host.string(SKY[LifeLogic.sky(answer.getInt(LifeWire.CODE))])
        return GlanceItem(
            title = title,
            subtitle = host.string(R.string.glance_life_weather_now, Math.round(answer.getDouble(LifeWire.NOW)), sky, answer.getString(LifeWire.NAME) ?: place),
            icon = host.icon(R.drawable.ic_glance_weather),
        )
    }

    private companion object {
        const val PLACE = "place"
        const val UNIT = "unit"
        const val FAHRENHEIT = "f"
        const val RAIN_HOURS = 12
        const val RAIN_PERCENT = 50

        /** By [LifeLogic.sky]. */
        val SKY = intArrayOf(
            R.string.glance_life_sky_clear, R.string.glance_life_sky_cloudy, R.string.glance_life_sky_fog, R.string.glance_life_sky_drizzle,
            R.string.glance_life_sky_rain, R.string.glance_life_sky_snow, R.string.glance_life_sky_showers, R.string.glance_life_sky_storm,
            R.string.glance_life_sky_unknown,
        )
    }
}

/**
 * The next sunrise or sunset beside the date ("Sunset 18:52"). The place is looked up once through
 * this module's app; the times are worked out on the phone ([LifeLogic.sun]), so no further request
 * is made, and the item changes only at each sunrise or sunset.
 */
class SunExtra : RemoteSource("sun", Kind.EXTRA, R.string.glance_life_sun_title, R.string.glance_life_sun_description) {

    override val options = listOf(GlanceOption(PLACE, R.string.glance_option_place, GlanceOption.Type.TEXT, R.string.glance_option_place_hint))

    /** The place answered for [placeName]; kept so each sunrise or sunset needs no request. */
    private var placeName: String? = null
    private var latitude = 0.0
    private var longitude = 0.0

    /** Only the sun's next event needs a new answer, not the place. */
    override val every: Long = 6 * 60 * 60_000L

    private val next = Runnable { publish(build()) }

    override fun fetch(): GlanceItem? {
        val place = option(PLACE)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (place != placeName) {
            val answer = call(LifeWire.METHOD_PLACE, place) ?: return null
            latitude = answer.getDouble(LifeWire.LATITUDE)
            longitude = answer.getDouble(LifeWire.LONGITUDE)
            placeName = place
        }
        return build()
    }

    /** Worker thread. */
    private fun build(): GlanceItem? {
        if (placeName == null) return null
        val now = System.currentTimeMillis()
        val today = LocalDate.now(ZoneId.systemDefault())
        val events = listOfNotNull(
            LifeLogic.sun(today, latitude, longitude, true)?.let { it to true },
            LifeLogic.sun(today, latitude, longitude, false)?.let { it to false },
            LifeLogic.sun(today.plusDays(1), latitude, longitude, true)?.let { it to true },
        ).filter { it.first > now }.minByOrNull { it.first } ?: return null
        runOnWorker(next, events.first - now + 1_000L)
        return GlanceItem(
            title = host.string(if (events.second) R.string.glance_life_sunrise else R.string.glance_life_sunset, clock(events.first)),
            icon = host.icon(R.drawable.ic_glance_greeting),
        )
    }

    private companion object {
        const val PLACE = "place"
    }
}

/**
 * Birthdays from Contacts: today's (or within the days chosen), "Alex's birthday today". Read through
 * this module's app, which holds the Contacts permission; once on start, after midnight and on screen
 * on twice a day at most. A tap opens the contact.
 */
class BirthdayCard : RemoteSource("birthdays", Kind.CARD, R.string.glance_life_birthday_title, R.string.glance_life_birthday_description) {

    override val moduleAccess: String = Manifest.permission.READ_CONTACTS

    override val options = listOf(
        GlanceOption(
            AHEAD, R.string.glance_option_birthday_ahead, GlanceOption.Type.CHOICE, R.string.glance_option_birthday_today,
            listOf(GlanceOption.Choice("1", R.string.glance_option_birthday_1), GlanceOption.Choice("7", R.string.glance_option_birthday_7)),
        ),
    )

    override val every: Long = 12 * 60 * 60_000L

    private val midnight = Runnable { onOptionsChanged() }

    override fun onStart() {
        super.onStart()
        scheduleMidnight()
    }

    override fun onStop() {
        super.onStop()
        host.main.removeCallbacks(midnight)
    }

    private fun scheduleMidnight() {
        host.main.removeCallbacks(midnight)
        val now = System.currentTimeMillis()
        host.main.postAtTime(midnight, SystemClock.uptimeMillis() + GlanceCardTimes.nextMidnight(now, TimeZone.getDefault()) - now + 1_000L)
    }

    override fun fetch(): GlanceItem? {
        host.main.post { scheduleMidnight() }
        val answer = call(LifeWire.METHOD_BIRTHDAYS) ?: return null
        val names = answer.getStringArray(LifeWire.NAMES) ?: return null
        val dates = answer.getStringArray(LifeWire.DATES) ?: return null
        val keys = answer.getStringArray(LifeWire.KEYS) ?: return null
        val ahead = option(AHEAD)?.toLongOrNull() ?: 0L
        val today = LocalDate.now()
        val soon = names.indices.mapNotNull { i ->
            LifeLogic.birthday(dates.getOrNull(i))?.let { LifeLogic.daysToBirthday(today, it) }?.takeIf { it <= ahead }?.let { i to it }
        }.sortedBy { it.second }
        val (first, days) = soon.firstOrNull() ?: return null
        val sameDay = soon.count { it.second == days }
        val who = if (sameDay > 1) host.string(R.string.glance_life_birthday_others, names[first], sameDay - 1) else names[first]
        val title = when (days) {
            0L -> host.string(R.string.glance_life_birthday_today, who)
            1L -> host.string(R.string.glance_life_birthday_tomorrow, who)
            else -> host.string(R.string.glance_life_birthday_in, who, days.toInt())
        }
        val key = keys.getOrNull(first)?.takeIf { it.isNotEmpty() }
        return GlanceItem(
            title = title,
            subtitle = host.string(R.string.glance_life_birthday_tap),
            icon = host.icon(R.drawable.ic_glance_cake),
            tapIntent = key?.let {
                Intent(Intent.ACTION_VIEW, Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_LOOKUP_URI, it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
    }

    private companion object {
        const val AHEAD = "ahead"
    }
}

/**
 * Connected headphones' battery beside the date ("Buds 80%"), read through this module's app, which
 * holds the Nearby devices permission. Asked every few minutes while the screen is on; nothing shows
 * with nothing connected or when the phone does not report a level.
 */
class HeadphoneBatteryExtra : RemoteSource("headphone_battery", Kind.EXTRA, R.string.glance_life_buds_title, R.string.glance_life_buds_description) {

    override val moduleAccess: String = Manifest.permission.BLUETOOTH_CONNECT

    override val every: Long = 5 * 60_000L

    override fun fetch(): GlanceItem? {
        val answer = call(LifeWire.METHOD_BLUETOOTH) ?: return null
        val names = answer.getStringArray(LifeWire.NAMES) ?: return null
        val levels = answer.getIntArray(LifeWire.LEVELS) ?: return null
        if (names.isEmpty() || levels.size != names.size) return null
        val low = levels.indices.minByOrNull { levels[it] } ?: return null
        return GlanceItem(
            title = host.string(R.string.glance_life_buds_level, names[low], levels[low]),
            icon = host.icon(R.drawable.ic_glance_headphones),
        )
    }
}

/**
 * What was just copied: a code, a link (tap opens it), a number (tap dials it) or the text, for a few
 * minutes. Android lets the launcher read the clipboard only while it is in front, so it is read when
 * the home screen comes back, once per copy, and Android shows its "pasted from your clipboard"
 * notice each time. Anything marked sensitive (a password) is never shown.
 */
class ClipboardCard : ItemSource("clipboard", Kind.CARD, R.string.glance_life_clip_title, R.string.glance_life_clip_description) {

    override val options = listOf(
        GlanceOption(
            FOR, R.string.glance_option_clip_for, GlanceOption.Type.CHOICE, R.string.glance_option_clip_5,
            listOf(GlanceOption.Choice("1", R.string.glance_option_clip_1), GlanceOption.Choice("15", R.string.glance_option_clip_15)),
            R.plurals.glance_unit_minutes,
        ),
        GlanceOption(
            TEXT, R.string.glance_option_message_title, GlanceOption.Type.CHOICE, R.string.glance_option_message_shown,
            listOf(GlanceOption.Choice(HIDDEN, R.string.glance_option_clip_hidden)),
        ),
    )

    private var seen = 0L
    private val expire = Runnable { publish(null) }
    private val check = Runnable { read() }

    private val resumed = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityResumed(activity: Activity) {
            // After the window has focus, which reading needs.
            host.main.removeCallbacks(check)
            host.main.postDelayed(check, FOCUS_DELAY)
        }
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    override fun onStart() {
        (host.context.applicationContext as? Application)?.registerActivityLifecycleCallbacks(resumed)
    }

    override fun onStop() {
        (host.context.applicationContext as? Application)?.unregisterActivityLifecycleCallbacks(resumed)
        host.main.removeCallbacks(check)
        host.main.removeCallbacks(expire)
        seen = 0L
    }

    /** Main thread, with the launcher in front. */
    private fun read() {
        val clipboard = host.context.getSystemService(ClipboardManager::class.java) ?: return
        val description = clipboard.primaryClipDescription ?: return
        val at = description.timestamp
        if (at == seen) return
        seen = at
        val minutes = GlanceOptions.number(option(FOR), DEFAULT_MINUTES)
        val left = at + minutes * 60_000L - System.currentTimeMillis()
        val sensitive = description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true
        if (left <= 0 || sensitive || !description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) && !description.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML)) {
            return publish(null)
        }
        val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(host.context)?.toString()?.trim()
        if (text.isNullOrEmpty()) return publish(null)
        host.main.removeCallbacks(expire)
        host.main.postDelayed(expire, left)
        publish(build(text))
    }

    private fun build(text: String): GlanceItem {
        val hide = option(TEXT) == HIDDEN
        val shown = if (text.length > MAX_SHOWN) text.take(MAX_SHOWN) + "…" else text
        val icon = host.icon(R.drawable.ic_glance_clipboard)
        return when (LifeLogic.clipKind(text)) {
            LifeLogic.CLIP_CODE -> GlanceItem(title = if (hide) host.string(R.string.glance_life_clip_code_hidden) else host.string(R.string.glance_life_clip_code, text), icon = icon)
            LifeLogic.CLIP_LINK -> GlanceItem(
                title = host.string(R.string.glance_life_clip_link),
                subtitle = if (hide) null else shown,
                icon = icon,
                tapIntent = Intent(Intent.ACTION_VIEW, Uri.parse(if (text.startsWith("www.", true)) "https://$text" else text)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            LifeLogic.CLIP_PHONE -> GlanceItem(
                title = host.string(R.string.glance_life_clip_phone),
                subtitle = if (hide) null else shown,
                icon = icon,
                tapIntent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", text.filter { it.isDigit() || it == '+' }, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            else -> GlanceItem(title = host.string(R.string.glance_life_clip_text), subtitle = if (hide) null else shown, icon = icon)
        }
    }

    private companion object {
        const val FOR = "for"
        const val TEXT = "text"
        const val HIDDEN = "hidden"
        const val DEFAULT_MINUTES = 5
        const val MAX_SHOWN = 80
        const val FOCUS_DELAY = 400L
    }
}
