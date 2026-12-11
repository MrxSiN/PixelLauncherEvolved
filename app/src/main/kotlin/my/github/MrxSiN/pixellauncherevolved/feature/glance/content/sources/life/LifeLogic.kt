package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life

import java.time.LocalDate
import java.time.MonthDay
import java.time.ZoneId
import java.time.format.DateTimeParseException

/** The Android-free rules behind the life sources; tested without a launcher. */
internal object LifeLogic {

    /** A stored date (`yyyy-MM-dd`), or null for absent or unreadable. */
    fun date(value: String?): LocalDate? = try {
        value?.let(LocalDate::parse)
    } catch (_: DateTimeParseException) {
        null
    }

    fun daysUntil(today: LocalDate, target: LocalDate): Long = target.toEpochDay() - today.toEpochDay()

    /**
     * A time zone for what a person types: a zone id ("Europe/London") or a city as zone ids name it
     * ("london", "New York"), ignoring case; null when none matches.
     */
    fun zone(name: String?, ids: Collection<String> = ZoneId.getAvailableZoneIds()): String? {
        val wanted = name?.trim()?.replace(' ', '_')?.takeIf { it.isNotEmpty() } ?: return null
        ids.firstOrNull { it.equals(wanted, ignoreCase = true) }?.let { return it }
        return ids.filter { it.substringAfterLast('/').equals(wanted, ignoreCase = true) }.minByOrNull { it.length }
    }

    /** The city part of a zone id, for display: "Europe/London" is "London", "America/New_York" "New York". */
    fun city(zone: String): String = zone.substringAfterLast('/').replace('_', ' ')

    const val CLIP_TEXT = 0
    const val CLIP_LINK = 1
    const val CLIP_PHONE = 2
    const val CLIP_CODE = 3

    private val CODE = Regex("^\\d{4,8}$")
    private val PHONE = Regex("^\\+?[\\d\\s().-]{7,20}$")
    private val LINK = Regex("^(https?://|www\\.)\\S+$", RegexOption.IGNORE_CASE)

    /** What a copied text looks like: a one-time code, a phone number, a link or other text. */
    fun clipKind(text: String): Int {
        val t = text.trim()
        return when {
            CODE.matches(t) -> CLIP_CODE
            LINK.matches(t) -> CLIP_LINK
            PHONE.matches(t) && t.count { it.isDigit() } >= 7 -> CLIP_PHONE
            else -> CLIP_TEXT
        }
    }

    /** A contact's birthday as Contacts stores it (`yyyy-MM-dd` or `--MM-dd`), or null. */
    fun birthday(value: String?): MonthDay? {
        val v = value?.trim() ?: return null
        return try {
            if (v.startsWith("--")) MonthDay.parse(v) else MonthDay.from(LocalDate.parse(v.take(10)))
        } catch (_: Exception) {
            null
        }
    }

    /** Days from [today] to the next [day]; 0 is today. 29 February counts as 28 February outside leap years. */
    fun daysToBirthday(today: LocalDate, day: MonthDay): Long {
        var next = day.atYear(today.year)
        if (next.isBefore(today)) next = day.atYear(today.year + 1)
        return daysUntil(today, next)
    }

    /**
     * A WMO weather code (Open-Meteo's `weather_code`) as one of nine skies: 0 clear, 1 cloudy, 2 fog,
     * 3 drizzle, 4 rain, 5 snow, 6 showers, 7 thunderstorm, 8 unknown.
     */
    fun sky(code: Int): Int = when (code) {
        0, 1 -> 0
        2, 3 -> 1
        45, 48 -> 2
        in 51..57 -> 3
        in 61..67 -> 4
        in 71..77, 85, 86 -> 5
        in 80..82 -> 6
        in 95..99 -> 7
        else -> 8
    }

    /**
     * The first of the next [hours] hourly slots, from [from], whose chance of rain is at least
     * [percent]; -1 for none.
     */
    fun rainAt(chances: IntArray, from: Int, hours: Int, percent: Int): Int {
        for (i in from until minOf(chances.size, from + hours)) if (chances[i] >= percent) return i
        return -1
    }

    /**
     * Sunrise or sunset on [date] at [latitude], [longitude] (NOAA's simplified equations), in UTC
     * epoch milliseconds; null when the sun does not rise or set that day.
     */
    fun sun(date: LocalDate, latitude: Double, longitude: Double, rise: Boolean): Long? {
        val day = date.dayOfYear
        val gamma = 2 * Math.PI / 365 * (day - 1)
        val eqTime = 229.18 * (0.000075 + 0.001868 * Math.cos(gamma) - 0.032077 * Math.sin(gamma) -
            0.014615 * Math.cos(2 * gamma) - 0.040849 * Math.sin(2 * gamma))
        val decl = 0.006918 - 0.399912 * Math.cos(gamma) + 0.070257 * Math.sin(gamma) - 0.006758 * Math.cos(2 * gamma) +
            0.000907 * Math.sin(2 * gamma) - 0.002697 * Math.cos(3 * gamma) + 0.00148 * Math.sin(3 * gamma)
        val lat = Math.toRadians(latitude)
        val cosHa = Math.cos(Math.toRadians(90.833)) / (Math.cos(lat) * Math.cos(decl)) - Math.tan(lat) * Math.tan(decl)
        if (cosHa < -1 || cosHa > 1) return null
        val ha = Math.toDegrees(Math.acos(cosHa))
        val minutes = 720 - 4 * (longitude + if (rise) ha else -ha) - eqTime
        return date.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli() + (minutes * 60_000).toLong()
    }
}
