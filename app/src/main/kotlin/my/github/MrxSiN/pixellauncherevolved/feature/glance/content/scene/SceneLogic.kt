package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.PI

/** The pure rules behind the designed cards; tested without a launcher. */
internal object SceneLogic {

    // ---- Deliveries ------------------------------------------------------------------------------

    /** How far a parcel is, 0 (packed) to 1 (delivered) in thirds, from what its notification says; below 0 when it does not say. English words. */
    fun parcel(text: String): Float {
        val t = text.lowercase(Locale.ROOT)
        fun any(vararg words: String) = words.any { it in t }
        return when {
            // "Could not be delivered" is not delivered.
            any("not be delivered", "undelivered", "attempted", "failed", "delayed") -> 2f / 3
            any("out for delivery", "will be delivered", "to be delivered", "arriving today", "delivering", "nearby", "ready for pickup") -> 2f / 3
            any("delivered", "collected", "picked up by you") -> 1f
            any("shipped", "in transit", "departed", "dispatched", "on the way", "on its way", "arrived at") -> 1f / 3
            any("ordered", "order confirmed", "preparing", "packed", "label created") -> 0f
            else -> -1f
        }
    }

    // ---- Devices ---------------------------------------------------------------------------------

    enum class Device { PHONE, WATCH, EARBUDS, TABLET, LAPTOP, SPEAKER, CAR, GAMEPAD, OTHER }

    /** What a device is, from its Bluetooth class ([type]: `BluetoothClass.getDeviceClass`, 0 unknown), else from words in its [name]. */
    fun device(type: Int, name: String): Device = when (type) {
        0x0110, 0x011C -> Device.TABLET
        0x0404, 0x0408, 0x0418 -> Device.EARBUDS
        0x0414, 0x041C, 0x0428 -> Device.SPEAKER
        0x0420 -> Device.CAR
        0x0504, 0x0508 -> Device.GAMEPAD
        else -> when (type and 0x1F00) {
            0x0100 -> Device.LAPTOP
            0x0200 -> Device.PHONE
            0x0700 -> Device.WATCH
            else -> named(name.lowercase(Locale.ROOT))
        }
    }

    private fun named(name: String): Device {
        fun any(vararg words: String) = words.any { it in name }
        return when {
            any("watch", "band", "fitbit") -> Device.WATCH
            any("bud", "pod", "headphone", "headset", "earphone", "wh-", "wf-") -> Device.EARBUDS
            any("tablet", "ipad", " tab", "tab ") -> Device.TABLET
            any("laptop", "book", "computer") -> Device.LAPTOP
            any("speaker", "soundbar", "boom") -> Device.SPEAKER
            any("controller", "gamepad", "joy-con") -> Device.GAMEPAD
            any("phone", "pixel", "galaxy") -> Device.PHONE
            any("car ") || name == "car" -> Device.CAR
            else -> Device.OTHER
        }
    }

    // ---- To-do -----------------------------------------------------------------------------------

    fun tasks(stored: String?): List<String> = stored.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }

    /** A count kept for one day, as stored: 0 once [today] is another day. */
    fun countToday(state: String?, today: LocalDate): Int =
        state?.split('|')?.takeIf { it.size == 2 && it[0] == today.toString() }?.get(1)?.toIntOrNull()?.coerceAtLeast(0) ?: 0

    fun storeToday(count: Int, today: LocalDate): String = "$today|$count"

    // ---- Moon ------------------------------------------------------------------------------------

    private const val MONTH = 29.530588853

    /** A new moon, 6 January 2000 18:14 UTC. */
    private const val NEW_MOON = 947_182_440_000L

    /** Where the moon is in its cycle at [now]: 0 new, 0.5 full. A mean cycle, within a day of the real one. */
    fun moon(now: Long): Float {
        val days = (now - NEW_MOON) / 86_400_000.0
        val phase = days % MONTH / MONTH
        return (if (phase < 0) phase + 1 else phase).toFloat()
    }

    /** The lit share of the disc, 0 to 100. */
    fun lit(phase: Float): Int = Math.round((1 - cos(2 * PI * phase)) / 2 * 100).toInt()

    /** 0 new, 1 waxing crescent, 2 first quarter, 3 waxing gibbous, 4 full, then the same back to new. */
    fun moonName(phase: Float): Int = Math.round(phase * 8) % 8

    /** Whole days until the cycle reaches [target]. */
    fun daysTo(phase: Float, target: Float): Int = Math.round(((target - phase + 1f) % 1f) * MONTH).toInt()

    // ---- Time left -------------------------------------------------------------------------------

    /** The share of the span around [now] that has passed, how many blocks it is drawn as, and the whole units left. */
    class Span(val passed: Float, val blocks: Int, val left: Int)

    fun year(now: LocalDateTime): Span = span(now, now.toLocalDate().withDayOfYear(1), { it.plusYears(1) }, 12)
    fun month(now: LocalDateTime): Span = span(now, now.toLocalDate().withDayOfMonth(1), { it.plusMonths(1) }, 10)

    fun week(now: LocalDateTime, first: java.time.DayOfWeek): Span =
        span(now, now.toLocalDate().with(java.time.temporal.TemporalAdjusters.previousOrSame(first)), { it.plusWeeks(1) }, 7)

    fun day(now: LocalDateTime): Span {
        val minutes = now.hour * 60 + now.minute
        return Span(minutes / 1440f, 24, 24 - now.hour)
    }

    private fun span(now: LocalDateTime, start: LocalDate, next: (LocalDate) -> LocalDate, blocks: Int): Span {
        val end = next(start)
        val all = ChronoUnit.MINUTES.between(start.atStartOfDay(), end.atStartOfDay())
        return Span(ChronoUnit.MINUTES.between(start.atStartOfDay(), now) / all.toFloat(), blocks, ChronoUnit.DAYS.between(now.toLocalDate(), end).toInt())
    }

    // ---- Rates -----------------------------------------------------------------------------------

    /** The two currencies in "USD MYR", "usd to myr" or "BTC/USD", or null. */
    fun pair(text: String?): Pair<String, String>? {
        val codes = text.orEmpty().uppercase(Locale.ROOT).split(Regex("[^A-Z0-9]+")).filter { it.length in 3..5 && it != "INTO" }
        return if (codes.size == 2 && codes[0] != codes[1]) codes[0] to codes[1] else null
    }

    /** [value] with as many decimals as its size needs: 98,120, 4.05, 0.000245. */
    fun rate(value: Double, locale: Locale): String = java.text.NumberFormat.getInstance(locale).apply {
        maximumFractionDigits = when {
            abs(value) >= 1000 -> 0
            abs(value) >= 1 -> 2
            abs(value) >= 0.01 -> 4
            else -> 6
        }
    }.format(value)

    // ---- Air -------------------------------------------------------------------------------------

    /** The US air quality index's band: 0 good, 1 moderate, 2 sensitive groups, 3 unhealthy, 4 very unhealthy, 5 hazardous. */
    fun air(index: Int): Int = when {
        index <= 50 -> 0
        index <= 100 -> 1
        index <= 150 -> 2
        index <= 200 -> 3
        index <= 300 -> 4
        else -> 5
    }

    // ---- Home Assistant ----------------------------------------------------------------------------

    private val ENTITY = Regex("[a-z0-9_]+\\.[a-z0-9_]+")

    fun entities(text: String?): List<String> =
        text.orEmpty().lowercase(Locale.ROOT).split(Regex("[\\s,;]+")).filter { it.matches(ENTITY) }.distinct().take(GlancePush.MAX_ITEMS)

    /** A Home Assistant address as typed, as a base for requests: with a scheme and without a path's last slash; null when it is not one. */
    fun homeUrl(text: String?): String? {
        val typed = text?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() } ?: return null
        val url = if ("://" in typed) typed else "http://$typed"
        val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return null
        return url.takeIf { uri.scheme in setOf("http", "https") && !uri.host.isNullOrEmpty() && uri.query == null && uri.userInfo == null }
    }
}
