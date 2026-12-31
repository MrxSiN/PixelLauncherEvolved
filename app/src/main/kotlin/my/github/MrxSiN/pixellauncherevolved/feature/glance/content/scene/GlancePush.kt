package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene

import org.json.JSONArray
import org.json.JSONObject

/**
 * One card sent to At a Glance by another app: the plugin contract (docs/GLANCE_PLUGINS.md), read from
 * text values only, so Tasker, MacroDroid, Home Assistant and `adb` can all send it. Everything in it is
 * untrusted: [parse] cuts text to length, drops what it cannot read and refuses a card with no title.
 */
internal data class GlancePush(
    val category: String,
    val id: String,
    val title: String,
    val text: String?,
    /** 0 to 1; below 0 for none. */
    val progress: Float,
    val values: List<Float>,
    /** Names and readings, "Door" to "Open". */
    val items: List<Pair<String, String>>,
    /** What a tap opens: a package, or a web or map address. */
    val open: String?,
    /** Wall-clock time it goes at. */
    val until: Long,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put(CATEGORY, category); put(ID, id); put(TITLE, title); putOpt(TEXT, text); putOpt(OPEN, open)
        put(PROGRESS, progress.toDouble())
        put(UNTIL, until)
        put(VALUES, JSONArray(values.map { it.toDouble() }))
        put(ITEMS, JSONArray(items.map { JSONArray(listOf(it.first, it.second)) }))
    }

    companion object {
        const val ACTION = "my.github.MrxSiN.pixellauncherevolved.action.GLANCE"

        /** `glance://<category>?title=…`, for an app that can send one address but few extras. */
        const val SCHEME = "glance"

        const val KEY = "key"
        const val CATEGORY = "category"
        const val ID = "id"
        const val TITLE = "title"
        const val TEXT = "text"
        const val PROGRESS = "progress"
        const val VALUES = "values"
        const val ITEMS = "items"
        const val MINUTES = "minutes"
        const val OPEN = "open"
        const val CLEAR = "clear"
        private const val UNTIL = "until"

        const val HOME = "home"
        const val FITNESS = "fitness"
        const val TRAVEL = "travel"
        const val DELIVERY = "delivery"
        const val TASKS = "tasks"
        const val DEVICES = "devices"
        const val FINANCE = "finance"
        const val AUTOMATION = "automation"
        val CATEGORIES = listOf(HOME, FITNESS, TRAVEL, DELIVERY, TASKS, DEVICES, FINANCE, AUTOMATION)

        private const val MAX_TITLE = 80
        private const val MAX_TEXT = 160
        private const val MAX_ID = 40
        private const val MAX_OPEN = 500
        private const val MAX_NAME = 24
        const val MAX_ITEMS = 4
        private const val MAX_VALUES = 60
        private const val DEFAULT_MINUTES = 240
        private const val MAX_MINUTES = 7 * 24 * 60

        /** The category [read] names; an unknown one is [AUTOMATION], the card for anything. */
        fun category(read: (String) -> String?): String = read(CATEGORY)?.trim()?.lowercase()?.takeIf { it in CATEGORIES } ?: AUTOMATION

        fun id(read: (String) -> String?): String = clean(read(ID), MAX_ID).orEmpty()

        /** The card [read]'s values describe as of [now], or null without a title. */
        fun parse(now: Long, read: (String) -> String?): GlancePush? {
            val title = clean(read(TITLE), MAX_TITLE) ?: return null
            return GlancePush(
                category = category(read),
                id = id(read),
                title = title,
                text = clean(read(TEXT), MAX_TEXT),
                progress = read(PROGRESS)?.trim()?.removeSuffix("%")?.toFloatOrNull()?.takeIf { it.isFinite() }?.let { (it / 100f).coerceIn(0f, 1f) } ?: -1f,
                values = read(VALUES).orEmpty().take(MAX_VALUES * 16).split(',').mapNotNull { v -> v.trim().toFloatOrNull()?.takeIf { it.isFinite() } }.takeLast(MAX_VALUES),
                items = read(ITEMS).orEmpty().take(MAX_ITEMS * 64).split(';').mapNotNull { item ->
                    val name = clean(item.substringBefore('='), MAX_NAME) ?: return@mapNotNull null
                    name to clean(item.substringAfter('=', ""), MAX_NAME).orEmpty()
                }.take(MAX_ITEMS),
                open = clean(read(OPEN), MAX_OPEN),
                until = now + (read(MINUTES)?.trim()?.toIntOrNull()?.coerceIn(1, MAX_MINUTES) ?: DEFAULT_MINUTES) * 60_000L,
            )
        }

        fun ofJson(json: JSONObject): GlancePush? = runCatching {
            val values = json.getJSONArray(VALUES)
            val items = json.getJSONArray(ITEMS)
            GlancePush(
                json.getString(CATEGORY), json.getString(ID), json.getString(TITLE), json.optString(TEXT).ifEmpty { null },
                json.getDouble(PROGRESS).toFloat(), List(values.length()) { values.getDouble(it).toFloat() },
                List(items.length()) { items.getJSONArray(it).let { pair -> pair.getString(0) to pair.getString(1) } },
                json.optString(OPEN).ifEmpty { null }, json.getLong(UNTIL),
            )
        }.getOrNull()

        /** One line of plain text no longer than [max], or null for nothing. */
        private fun clean(value: String?, max: Int): String? =
            value?.take(max * 2)?.replace(CONTROL, " ")?.trim()?.take(max)?.takeIf { it.isNotEmpty() }

        // Line breaks and other control characters, and the marks that turn text direction around.
        private val CONTROL = Regex("[\\p{Cntrl}\\u202A-\\u202E\\u2066-\\u2069]+")

        /** [reading] as a level when it is a percentage ("80%"), else below 0. */
        fun level(reading: String): Float = reading.trim().takeIf { it.endsWith("%") }?.dropLast(1)?.trim()?.toFloatOrNull()?.let { (it / 100f).coerceIn(0f, 1f) } ?: -1f
    }
}
