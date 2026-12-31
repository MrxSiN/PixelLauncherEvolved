package my.github.MrxSiN.pixellauncherevolved.feature.glance.content

/**
 * A source's whole "When to show", as stored in `glance_when_<id>`: any number of [GlanceWhen] values
 * separated by commas, so one value reads as it always did. With [ALL] first, every state has to hold
 * at once, and one of the times where any is set, as the day is only ever in one of them; without it
 * any single value is enough. No values is always.
 *
 * Read once when the setting changes: asking [holds], at every At a Glance update, allocates nothing.
 */
internal class GlanceRule(values: Collection<String>, val all: Boolean = false) {

    val times: List<String> = values.filter { !GlanceWhen.isState(it) }.distinct()
    val states: List<String> = GlanceWhen.stateValues.filter { it in values }
    val values: List<String> = times + states

    private val bits = states.fold(0) { bits, value -> bits or GlanceWhen.bit(value) }
    private val timeArray = times.toTypedArray()

    /** Whether [holds] reads the time. */
    val needsClock: Boolean get() = timeArray.isNotEmpty()

    /** Whether [all] makes any difference to these values. */
    val canMatchAll: Boolean get() = states.size + (if (times.isEmpty()) 0 else 1) > 1

    fun holds(minuteOfDay: Int, state: Int, dayOfWeek: Int = -1): Boolean = when {
        values.isEmpty() -> true
        all -> state and bits == bits && (timeArray.isEmpty() || inTime(minuteOfDay, dayOfWeek))
        else -> state and bits != 0 || inTime(minuteOfDay, dayOfWeek)
    }

    private fun inTime(minuteOfDay: Int, dayOfWeek: Int): Boolean {
        for (time in timeArray) if (GlanceWhen.holds(time, minuteOfDay, 0, dayOfWeek)) return true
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
