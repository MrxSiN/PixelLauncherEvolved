package my.github.MrxSiN.pixellauncherevolved.feature.glance.content

import android.app.Notification

/**
 * When a source's content shows ("When to show"), rewritten from Smartspacer's Requirements that
 * need no permission the launcher lacks: a time of day (`TimeDateRequirement`, as fixed periods),
 * music playing (`MusicPlayingRequirement`), the kind of network (`WiFiRequirement` without a network
 * name, which needs location), and, beyond Smartspacer, charging, headphones, low battery, Battery
 * Saver, no internet, VPN, airplane mode, Do Not Disturb and what the cards themselves show on
 * (a call, a timer, a download, the torch and so on), weekdays or weekends, a Mode and a saved place.
 *
 * Stored per source as `glance_when_<id>`: absent is always, otherwise some of [values] ([GlanceRule]). Pure, so it
 * is tested without a launcher; [GlanceConditions] supplies the state it reads.
 */
internal object GlanceWhen {

    const val KEY_PREFIX = "glance_when_"
    const val MUSIC = "music"
    const val CHARGING = "charging"
    const val WIFI = "wifi"
    const val MOBILE = "mobile"
    const val HEADPHONES = "headphones"
    const val LOW_BATTERY = "low_battery"
    const val SAVER = "saver"
    const val OFFLINE = "offline"
    const val VPN = "vpn"
    const val AIRPLANE = "airplane"
    const val DND = "dnd"
    const val UNPLUGGED = "unplugged"
    const val FULL = "full"
    const val WIRELESS = "wireless_charging"
    const val HALF_BATTERY = "half_battery"
    const val HOT = "hot"
    const val BLUETOOTH = "bluetooth"
    const val CALL = "call"
    const val SILENT = "silent"
    const val VIBRATE = "vibrate"
    const val TORCH = "torch"
    const val DARK = "dark"
    const val LOW_STORAGE = "low_storage"
    const val SIGN_IN = "sign_in"
    const val ROAMING = "roaming"
    const val ALARM = "alarm"
    const val EVENT = "event"
    const val NOTIFICATION = "notification"
    const val NAVIGATION = "navigation"
    const val TIMER = "timer"
    const val PROGRESS = "progress"
    const val WEEKDAYS = "weekdays"
    const val WEEKENDS = "weekends"

    /** `mode:<id>`, a Mode that is on, and `place:<id>`, a place saved for Smart rotate that the phone is in. */
    const val MODE_PREFIX = "mode:"
    const val PLACE_PREFIX = "place:"
    const val MORNING = "morning"
    const val AFTERNOON = "afternoon"
    const val EVENING = "evening"
    const val NIGHT = "night"

    /**
     * A custom time: `time:<start>-<end>:<days>`, minutes of the day and a bit per day of the week
     * (bit 0 Sunday to bit 6 Saturday; 0 or 127 every day). An end at or before the start runs past
     * midnight, counted as the day it started.
     */
    const val CUSTOM_PREFIX = "time:"
    const val EVERY_DAY = 0x7F

    fun custom(start: Int, end: Int, days: Int): String = "$CUSTOM_PREFIX$start-$end:${days and EVERY_DAY}"

    /** A custom value's start, end and days, packed as `start | end << 11 | days << 22`; -1 when [value] is not one. */
    fun parseCustom(value: String?): Int {
        if (value == null || !value.startsWith(CUSTOM_PREFIX)) return -1
        var i = CUSTOM_PREFIX.length
        val parts = IntArray(3)
        var part = 0
        var digits = 0
        while (i < value.length) {
            val c = value[i++]
            if (c in '0'..'9') {
                parts[part] = parts[part] * 10 + (c - '0')
                if (++digits > 4) return -1
            } else if ((c == '-' && part == 0) || (c == ':' && part == 1)) {
                if (digits == 0) return -1
                part++
                digits = 0
            } else {
                return -1
            }
        }
        if (part != 2 || digits == 0) return -1
        val start = parts[0]
        val end = parts[1]
        val days = parts[2]
        if (start >= DAY || end > DAY || days > EVERY_DAY) return -1
        return start or (end shl 11) or (days shl 22)
    }

    fun customStart(packed: Int): Int = packed and 0x7FF
    fun customEnd(packed: Int): Int = (packed shr 11) and 0x7FF
    fun customDays(packed: Int): Int = (packed shr 22).let { if (it == 0) EVERY_DAY else it }

    /** Whether a [packed] custom time holds at [minuteOfDay] on [dayOfWeek] (0 Sunday; -1 unknown, any day). */
    fun holdsCustom(packed: Int, minuteOfDay: Int, dayOfWeek: Int): Boolean {
        val start = customStart(packed)
        val end = customEnd(packed)
        val days = customDays(packed)
        fun on(day: Int) = day < 0 || days and (1 shl day) != 0
        val yesterday = if (dayOfWeek < 0) -1 else (dayOfWeek + 6) % 7
        return if (end > start) {
            minuteOfDay in start until end && on(dayOfWeek)
        } else {
            (minuteOfDay >= start && on(dayOfWeek)) || (minuteOfDay < end && on(yesterday))
        }
    }

    /**
     * Values that are not a time of day, so need no clock; a custom time needs one. Each one's index
     * is its [bit] in a state, so only append: the order is not stored, but tests pin it.
     */
    val stateValues = listOf(
        MUSIC, HEADPHONES, CHARGING, WIFI, MOBILE, LOW_BATTERY, SAVER, OFFLINE, VPN, AIRPLANE, DND,
        UNPLUGGED, FULL, WIRELESS, HALF_BATTERY, HOT, BLUETOOTH, CALL, SILENT, VIBRATE, TORCH, DARK,
        LOW_STORAGE, SIGN_IN, ROAMING, ALARM, EVENT, NOTIFICATION, NAVIGATION, TIMER, PROGRESS,
    )

    /** Which days of the week count; they need the clock, as the times do. */
    val dayValues = listOf(WEEKDAYS, WEEKENDS)

    /** Every fixed stored value; custom times, Modes and places are besides these. */
    val values = stateValues + listOf(MORNING, AFTERNOON, EVENING, NIGHT) + dayValues

    private val bits: Map<String, Int> = stateValues.withIndex().associate { (i, value) -> value to (1 shl i) }

    /** [value]'s bit in a state, or 0 when it is not a state value. */
    fun bit(value: String): Int = bits[value] ?: 0

    fun isState(value: String): Boolean = value in bits

    /** A Mode or a place: it names something on this phone, and holds only while that is there and current. */
    fun isScoped(value: String): Boolean = value.startsWith(MODE_PREFIX) || value.startsWith(PLACE_PREFIX)

    /** Whether asking about [value] reads the time or the day; an unknown value counts, as it may be a newer time. */
    fun needsClock(value: String): Boolean = !isState(value) && !isScoped(value)

    /** Start and end minute of the day for each period; night wraps past midnight. */
    private val periods = mapOf(
        MORNING to (5 * 60 until 12 * 60),
        AFTERNOON to (12 * 60 until 17 * 60),
        EVENING to (17 * 60 until 22 * 60),
        NIGHT to (22 * 60 until 29 * 60),
    )

    fun key(source: GlanceSource): String = KEY_PREFIX + source.id

    /** Whether [value] holds now. An unknown value reads as always, so a newer setting never hides content. */
    fun holds(value: String?, minuteOfDay: Int, state: Int, dayOfWeek: Int = -1): Boolean {
        if (value == null) return true
        // Modes and places are answered by [GlanceRule] from what is on; alone here they never hold, so a gone one is not "always".
        if (isScoped(value)) return false
        if (value == WEEKDAYS) return dayOfWeek < 0 || dayOfWeek in 1..5
        if (value == WEEKENDS) return dayOfWeek < 0 || dayOfWeek == 0 || dayOfWeek == 6
        val bit = bits[value]
        if (bit != null) return state and bit != 0
        val custom = parseCustom(value)
        if (custom >= 0) return holdsCustom(custom, minuteOfDay, dayOfWeek)
        return periods[value]?.let { minuteOfDay in it || minuteOfDay + DAY in it } ?: true
    }

    /** Minutes from [minuteOfDay] until a period in [used] starts or ends, or null when none is used. */
    fun minutesToNextBoundary(used: Collection<String>, minuteOfDay: Int): Int? {
        var best: Int? = null
        for (value in used) {
            val custom = parseCustom(value)
            val edges = when {
                // Midnight too when only some days count: the day changing can flip it.
                custom >= 0 -> if (customDays(custom) == EVERY_DAY) intArrayOf(customStart(custom), customEnd(custom)) else intArrayOf(customStart(custom), customEnd(custom), 0)
                value in dayValues -> intArrayOf(0)
                else -> periods[value]?.let { intArrayOf(it.first, it.last + 1) } ?: continue
            }
            for (edge in edges) {
                val at = edge % DAY
                val wait = ((at - minuteOfDay) % DAY + DAY) % DAY
                val minutes = if (wait == 0) DAY else wait
                if (best == null || minutes < best) best = minutes
            }
        }
        return best
    }

    private const val DAY = 24 * 60

    // ---- The rules behind the conditions [GlanceConditions] works out; pure, so tested without a phone. ----

    /** [plugged] is the broadcast's `EXTRA_PLUGGED`, [percent] -1 when unknown. */
    fun batteryBits(plugged: Int, full: Boolean, percent: Int, low: Boolean): Int =
        bitIf(plugged != 0, CHARGING) or
            bitIf(plugged == 0, UNPLUGGED) or
            bitIf(plugged == PLUGGED_WIRELESS, WIRELESS) or
            bitIf(full, FULL) or
            bitIf(percent in 0..49, HALF_BATTERY) or
            bitIf(low, LOW_BATTERY)

    /** What one notification says is happening; [own] is the launcher's, [progress] a progress bar. */
    fun notificationBits(own: Boolean, clearable: Boolean, ongoing: Boolean, category: String?, progress: Boolean): Int {
        var found = bitIf(clearable && !own, NOTIFICATION)
        if (!ongoing) return found
        found = found or when (category) {
            Notification.CATEGORY_NAVIGATION -> bit(NAVIGATION)
            Notification.CATEGORY_STOPWATCH, Notification.CATEGORY_ALARM -> bit(TIMER)
            // Calls and players have bars of their own; neither is a download.
            Notification.CATEGORY_CALL, Notification.CATEGORY_TRANSPORT -> 0
            else -> bitIf(progress, PROGRESS)
        }
        return found
    }

    /** Whether an event is on now or starts within [EVENT_LEAD_MS]. */
    fun eventHolds(begins: LongArray, ends: LongArray, now: Long): Boolean =
        begins.indices.any { now >= begins[it] - EVENT_LEAD_MS && now < ends[it] }

    /** The first moment after [now] at which [eventHolds] can change, or [otherwise] when there is none before it. */
    fun nextEventChange(begins: LongArray, ends: LongArray, now: Long, otherwise: Long): Long {
        var next = otherwise
        for (i in begins.indices) {
            val from = begins[i] - EVENT_LEAD_MS
            if (from in (now + 1) until next) next = from
            if (ends[i] in (now + 1) until next) next = ends[i]
        }
        return next
    }

    const val EVENT_LEAD_MS = 60 * 60 * 1000L

    /** `BatteryManager.BATTERY_PLUGGED_WIRELESS`. */
    private const val PLUGGED_WIRELESS = 4

    fun bitIf(holds: Boolean, value: String): Int = if (holds) bit(value) else 0
}
