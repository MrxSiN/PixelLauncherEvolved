package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life

import android.Manifest
import android.content.BroadcastReceiver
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
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceMoment
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOption
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOptions
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceWhen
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
        val item = runCatching { fetch() }.onFailure { host.logger.warn("At a Glance $id could not be read from this module's app", it) }.getOrNull()
        publish(item, force = redrawn)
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

    /** Whether the last [fetch] answered a card that changed in more than its text. */
    protected open val redrawn: Boolean get() = false

    /** Asks again in [delay] ms, whether or not the screen is on. */
    protected fun askIn(delay: Long) = runOnWorker(ask, delay)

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
    @Volatile private var placeName: String? = null
    @Volatile private var latitude = 0.0
    @Volatile private var longitude = 0.0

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
        val now = System.currentTimeMillis()
        val event = upcoming(now) ?: return null
        runOnWorker(next, event.first - now + 1_000L)
        return item(event)
    }

    /** Demo: the next sunrise or sunset after the moment's time of day, once the place is known. */
    override fun preview(moment: GlanceMoment): GlanceItem? = upcoming(moment.millis())?.let(::item)

    /** The next sun event after [now] as its time and whether it is a sunrise. */
    private fun upcoming(now: Long): Pair<Long, Boolean>? {
        if (placeName == null) return null
        val today = java.time.Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
        return listOfNotNull(
            LifeLogic.sun(today, latitude, longitude, true)?.let { it to true },
            LifeLogic.sun(today, latitude, longitude, false)?.let { it to false },
            LifeLogic.sun(today.plusDays(1), latitude, longitude, true)?.let { it to true },
        ).filter { it.first > now }.minByOrNull { it.first }
    }

    private fun item(event: Pair<Long, Boolean>) = GlanceItem(
        title = host.string(if (event.second) R.string.glance_life_sunrise else R.string.glance_life_sunset, clock(event.first)),
        icon = host.icon(R.drawable.ic_glance_greeting),
    )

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

    override val moduleAccess = listOf(Manifest.permission.READ_CONTACTS)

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

    override val moduleAccess = listOf(Manifest.permission.BLUETOOTH_CONNECT)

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

    /** Demo: shown while the moment has headphones connected: the real reading, else the source's name over the headphones icon. */
    override fun preview(moment: GlanceMoment): GlanceItem? {
        if (!moment.has(GlanceWhen.HEADPHONES)) return null
        return content() ?: GlanceItem(title = host.string(R.string.glance_life_buds_title), icon = host.icon(R.drawable.ic_glance_headphones))
    }
}
