package my.github.MrxSiN.pixellauncherevolved.feature.glance.content

/**
 * A source's whole "When to show", as stored in `glance_when_<id>`: any number of [GlanceWhen] values
 * separated by commas, so one value reads as it always did. With [ALL] first, every state has to hold
 * at once, and one of the times, of the day kinds, of the Modes and of the places wherever any is set,
 * as the moment is only ever in one of them; without it any single value is enough. No values is always.
 *
 * Read once when the setting changes: asking [holds], at every At a Glance update, allocates nothing.
 */
internal class GlanceRule(values: Collection<String>, val all: Boolean = false) {

    val times: List<String> = values.filter { GlanceWhen.needsClock(it) && it !in GlanceWhen.dayValues }.distinct()
    val days: List<String> = GlanceWhen.dayValues.filter { it in values }
    val states: List<String> = GlanceWhen.stateValues.filter { it in values }
    val modes: List<String> = values.filter { it.startsWith(GlanceWhen.MODE_PREFIX) }.distinct()
    val places: List<String> = values.filter { it.startsWith(GlanceWhen.PLACE_PREFIX) }.distinct()
    val values: List<String> = times + days + states + modes + places

    /** What "all" asks for together: each state alone, and any one of the times, days, Modes and places. */
    val groups: List<List<String>> = (listOf(times, days) + states.map { listOf(it) } + listOf(modes, places)).filter { it.isNotEmpty() }

    private val bits = states.fold(0) { bits, value -> bits or GlanceWhen.bit(value) }
    private val timeArray = times.toTypedArray()
    private val dayArray = days.toTypedArray()
    private val modeIds = modes.map { it.removePrefix(GlanceWhen.MODE_PREFIX) }.toTypedArray()
    private val placeIds = places.map { it.removePrefix(GlanceWhen.PLACE_PREFIX) }.toTypedArray()

    /** Whether [holds] reads the time. */
    val needsClock: Boolean get() = timeArray.isNotEmpty() || dayArray.isNotEmpty()

    /** Whether [all] makes any difference to these values. */
    val canMatchAll: Boolean get() = groups.size > 1

    /** [modesOn] are the ids of the Modes that are on, [placesIn] of the saved places the phone is in. */
    fun holds(
        minuteOfDay: Int,
        state: Int,
        dayOfWeek: Int = -1,
        modesOn: Set<String> = emptySet(),
        placesIn: Set<String> = emptySet(),
    ): Boolean = when {
        values.isEmpty() -> true
        all -> state and bits == bits &&
            (timeArray.isEmpty() || any(timeArray, minuteOfDay, dayOfWeek)) &&
            (dayArray.isEmpty() || any(dayArray, minuteOfDay, dayOfWeek)) &&
            (modeIds.isEmpty() || any(modeIds, modesOn)) &&
            (placeIds.isEmpty() || any(placeIds, placesIn))
        else -> state and bits != 0 || any(timeArray, minuteOfDay, dayOfWeek) || any(dayArray, minuteOfDay, dayOfWeek) ||
            any(modeIds, modesOn) || any(placeIds, placesIn)
    }

    private fun any(clocked: Array<String>, minuteOfDay: Int, dayOfWeek: Int): Boolean {
        for (value in clocked) if (GlanceWhen.holds(value, minuteOfDay, 0, dayOfWeek)) return true
        return false
    }

    private fun any(ids: Array<String>, on: Set<String>): Boolean {
        for (id in ids) if (id in on) return true
        return false
    }

    /** What is stored; null, stored as nothing, for always. */
    fun format(): String? = when {
        values.isEmpty() -> null
        all && canMatchAll -> (listOf(ALL) + values).joinToString(SEPARATOR)
        else -> values.joinToString(SEPARATOR)
    }

    companion object {
        const val ALL = "all"
        private const val SEPARATOR = ","

        fun parse(text: String?): GlanceRule {
            val parts = text.orEmpty().split(SEPARATOR).filter { it.isNotBlank() }
            return GlanceRule(parts.filter { it != ALL }, all = ALL in parts)
        }
    }
}
