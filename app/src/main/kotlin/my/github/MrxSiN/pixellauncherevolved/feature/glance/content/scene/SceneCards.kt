package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene

import android.Manifest
import android.app.Notification
import android.content.Intent
import android.health.connect.HealthPermissions
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.ULocale
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.WeekFields
import java.util.Currency
import java.util.Locale

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOption
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOptions
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceSource
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Art
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Pill
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Strip
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.more.NotificationFeed
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.more.NotificationPick
import my.github.MrxSiN.pixellauncherevolved.glance.LifeWire

/** Group F: the designed cards, those plugins can send to among them. Every one is off until switched on. */
internal object SceneCards {
    val all: List<GlanceSource> = listOf(
        SmartHomeCard(), StepsCard(), TravelCard(), DeliveryCard(), TodoCard(), DevicesCard(), RatesCard(), AutomationCard(),
        FocusCard(), WaterCard(), AirCard(), MoonCard(), TimeLeftCard(),
    )
}

/** Home Assistant's readings: the first as the title, the rest as glasses under it. Asked of the person's own server by this module's app. */
internal class SmartHomeCard : SceneSource(
    "smart_home", R.string.scene_home_title, R.string.scene_home_description, GlancePush.HOME, SceneLook(Art.COOKIE, R.drawable.ic_scene_home, 6, Strip.PILLS),
) {
    override val options = listOf(
        GlanceOption(URL, R.string.scene_home_url, GlanceOption.Type.TEXT, R.string.scene_home_url_hint),
        GlanceOption(GlanceOptions.TOKEN, R.string.scene_home_token, GlanceOption.Type.SECRET, R.string.scene_home_token_hint),
        GlanceOption(ENTITIES, R.string.scene_home_entities, GlanceOption.Type.LINES, R.string.scene_home_entities_hint),
    )

    /** Reaching a server at home needs Android's local network permission. */
    override val moduleAccess = listOf(Manifest.permission.ACCESS_LOCAL_NETWORK)

    override val every = 60_000L

    override fun read(): SceneCard? {
        val url = SceneLogic.homeUrl(option(URL)) ?: return null
        val token = option(GlanceOptions.TOKEN)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val entities = SceneLogic.entities(option(ENTITIES)).ifEmpty { return null }
        val answer = call(LifeWire.METHOD_HOME, url, Bundle().apply {
            putString(LifeWire.TOKEN, token)
            putStringArray(LifeWire.KEYS, entities.toTypedArray())
        }) ?: return null
        val names = answer.getStringArray(LifeWire.NAMES) ?: return null
        val states = answer.getStringArray(LifeWire.STATES) ?: return null
        val kinds = answer.getStringArray(LifeWire.KINDS) ?: return null
        if (names.isEmpty() || states.size != names.size || kinds.size != names.size) return null
        val readings = names.indices.map { names[it] to word(states[it], kinds[it]) }
        return card(readings).also {
            it.open = launch(APP) ?: Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun card(readings: List<Pair<String, String>>): SceneCard {
        val rest = readings.drop(1).map(::pill)
        return SceneCard("${readings[0].first} ${readings[0].second}", null, look(strip = if (rest.isEmpty()) Strip.NONE else Strip.PILLS).copy(pills = rest))
    }

    /** A door is on or off to Home Assistant; to a person it is open or closed. */
    private fun word(state: String, kind: String): String = when {
        kind in DOORS && state == "on" -> host.string(R.string.scene_home_open)
        kind in DOORS && state == "off" -> host.string(R.string.scene_home_closed)
        else -> state.replace('_', ' ').replaceFirstChar { it.titlecase(Locale.getDefault()) }
    }

    override fun sample() = card(
        listOf(
            host.string(R.string.scene_home_sample_room) to "21.4 °C",
            host.string(R.string.scene_home_sample_door) to host.string(R.string.scene_home_closed),
            host.string(R.string.scene_home_sample_air) to "46%",
        ),
    )

    private companion object {
        const val URL = "url"
        const val ENTITIES = "entities"
        const val APP = "io.homeassistant.companion.android"
        val DOORS = setOf("door", "window", "garage_door", "opening", "garage", "gate", "blind", "shutter")
    }
}

/** Today's steps against a goal, with distance and exercise, from Health Connect through this module's app. */
internal class StepsCard : SceneSource(
    "steps", R.string.scene_steps_title, R.string.scene_steps_description, GlancePush.FITNESS, SceneLook(Art.RING, R.drawable.ic_scene_steps, 12, Strip.WAVE),
) {
    override val options = listOf(
        GlanceOption(
            GOAL, R.string.scene_steps_goal, GlanceOption.Type.CHOICE, R.string.scene_steps_goal_10000,
            listOf(GlanceOption.Choice("6000", R.string.scene_steps_goal_6000), GlanceOption.Choice("8000", R.string.scene_steps_goal_8000)),
            R.plurals.scene_steps,
        ),
    )

    override val moduleAccess = listOf(HealthPermissions.READ_STEPS, HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND)

    override val every = 10 * 60_000L

    override fun read(): SceneCard? {
        val answer = call(LifeWire.METHOD_STEPS) ?: return null
        return card(answer.getLong(LifeWire.STEPS), answer.getDouble(LifeWire.METRES), answer.getLong(LifeWire.EXERCISE))
            .also { it.open = Intent(HEALTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    }

    private fun card(steps: Long, metres: Double, exercise: Long): SceneCard {
        val goal = GlanceOptions.number(option(GOAL), DEFAULT_GOAL)
        val number = java.text.NumberFormat.getIntegerInstance()
        val format = MeasureFormat.getInstance(ULocale.getDefault(), MeasureFormat.FormatWidth.SHORT)
        val miles = Locale.getDefault().country in MILES
        val distance = if (metres < 1) null else format.format(
            Measure(Math.round(metres / (if (miles) 1609.344 else 1000.0) * 10) / 10.0, if (miles) MeasureUnit.MILE else MeasureUnit.KILOMETER),
        )
        val minutes = (exercise / 60_000L).takeIf { it > 0 }?.let { host.string(R.string.scene_steps_exercise, format.format(Measure(it, MeasureUnit.MINUTE))) }
        val toGo = goal - steps
        return SceneCard(
            (host.resources ?: host.context.resources).getQuantityString(R.plurals.scene_steps_text, steps.toInt(), number.format(steps)),
            listOfNotNull(
                if (toGo > 0) host.string(R.string.scene_steps_left, number.format(toGo)) else host.string(R.string.scene_goal_reached), distance, minutes,
            ).joinToString(" · "),
            look(progress = (steps.toFloat() / goal).coerceIn(0f, 1f)),
        )
    }

    override fun sample() = card(6_240, 4_300.0, 25 * 60_000L)

    private companion object {
        const val GOAL = "goal"
        const val DEFAULT_GOAL = 10_000
        const val HEALTH_SETTINGS = "android.health.connect.action.HEALTH_HOME_SETTINGS"
        val MILES = setOf("US", "GB", "LR", "MM")
    }
}

/** A card made from the notifications of apps the person picks; with none picked it shows only what plugins send. */
internal abstract class NoticeCard(id: String, title: Int, description: Int, apps: Int, category: String, look: SceneLook) : SceneSource(id, title, description, category, look) {

    override val options = listOf(GlanceOption(APPS, apps, GlanceOption.Type.APPS, R.string.scene_apps_none))

    private val posted: () -> Unit = { askIn(SETTLE_MS) }

    override fun onStart() {
        super.onStart()
        NotificationFeed.register(posted)
    }

    override fun onStop() {
        NotificationFeed.unregister(posted)
        super.onStop()
    }

    /** How far along [text] says things are, for a notification with no progress of its own; below 0 for not said. */
    protected abstract fun stage(text: String): Float

    override fun read(): SceneCard? {
        val apps = NotificationPick.apps(option(APPS)).ifEmpty { return null }
        val list = NotificationFeed.active() ?: return null
        val at = NotificationPick.newest(list.size, apps, { list[it].packageName }, { list[it].postTime }) { i ->
            val n = list[i].notification
            n == null || n.visibility == Notification.VISIBILITY_SECRET || n.flags and Notification.FLAG_GROUP_SUMMARY != 0
        }
        if (at < 0) return null
        val n = list[at].notification
        val extras = n.extras ?: return null
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.takeIf { it.isNotBlank() } ?: return null
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() }
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX)
        val progress = if (max > 0) (extras.getInt(Notification.EXTRA_PROGRESS).toFloat() / max).coerceIn(0f, 1f) else stage("$title $text")
        return SceneCard(title, text, look(progress, if (progress >= 0f) look.strip else Strip.NONE)).also {
            it.tap = n.contentIntent
            if (it.tap == null) it.open = launch(list[at].packageName)
        }
    }

    private companion object {
        const val APPS = "apps"
        /** A notification is often posted twice in a row as its picture arrives. */
        const val SETTLE_MS = 400L
    }
}

/** A parcel rolling along its road, from the notifications of the shops and couriers picked. */
internal class DeliveryCard : NoticeCard(
    "delivery", R.string.scene_delivery_title, R.string.scene_delivery_description, R.string.scene_delivery_apps,
    GlancePush.DELIVERY, SceneLook(Art.COOKIE, R.drawable.ic_scene_parcel, 7, Strip.ROAD),
) {
    override fun stage(text: String) = SceneLogic.parcel(text)
    override fun sample() = SceneCard(host.string(R.string.scene_delivery_sample), host.string(R.string.scene_delivery_sample_text), look(2f / 3, Strip.ROAD))
}

/** A trip on its way, from the notifications of the airline, train and taxi apps picked. */
internal class TravelCard : NoticeCard(
    "travel", R.string.scene_travel_title, R.string.scene_travel_description, R.string.scene_travel_apps,
    GlancePush.TRAVEL, SceneLook(Art.COOKIE, R.drawable.ic_when_airplane, 4, Strip.FLIGHT),
) {
    override fun stage(text: String) = -1f
    override fun sample() = SceneCard("KUL → NRT", host.string(R.string.scene_travel_sample_text), look(0.62f, Strip.FLIGHT))
}

/** A short list the person types; a tap on the ring ticks off the task shown. */
internal class TodoCard : SceneSource(
    "todo", R.string.scene_todo_title, R.string.scene_todo_description, GlancePush.TASKS, SceneLook(Art.RING, R.drawable.ic_scene_todo, 9, Strip.WAVE),
) {
    override val options = listOf(GlanceOption(TASKS, R.string.scene_todo_tasks, GlanceOption.Type.LINES, R.string.scene_todo_tasks_hint))

    override fun read(): SceneCard? {
        val left = SceneLogic.tasks(option(TASKS))
        val done = SceneLogic.countToday(state, LocalDate.now())
        if (left.isEmpty()) return if (done == 0) null else SceneCard(host.string(R.string.scene_todo_done), null, look(1f))
        return card(left, done)
    }

    private fun card(left: List<String>, done: Int) = SceneCard(
        left[0],
        if (left.size > 1) host.string(R.string.scene_todo_next, left[1]) else host.string(R.string.scene_todo_last),
        look(done / (done + left.size).toFloat()), action = R.string.scene_todo_action,
    )

    override fun onTap() {
        val left = SceneLogic.tasks(option(TASKS)).ifEmpty { return }
        val today = LocalDate.now()
        state = SceneLogic.storeToday(SceneLogic.countToday(state, today) + 1, today)
        store(TASKS, left.drop(1).joinToString("\n"))
    }

    override fun sample() = card(listOf(host.string(R.string.scene_todo_sample), host.string(R.string.scene_todo_sample_next)), 2)

    private companion object {
        const val TASKS = "tasks"
    }
}

/** The phone's battery and every connected device's, each a glass; plugins add what Bluetooth cannot read (a tablet, a watch). */
internal class DevicesCard : SceneSource(
    "devices", R.string.scene_devices_title, R.string.scene_devices_description, GlancePush.DEVICES, SceneLook(Art.RING, R.drawable.ic_scene_devices, 8, Strip.PILLS),
) {
    override val moduleAccess = listOf(Manifest.permission.BLUETOOTH_CONNECT)

    override val every = 5 * 60_000L

    /** A plugin's readings join the phone's own instead of replacing them. */
    override fun pushed(): SceneCard? = null

    override fun read(): SceneCard? {
        val phone = host.context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: return null
        val found = ArrayList<Pair<String, Int>>()
        if (phone in 0..100) found += host.string(R.string.scene_devices_phone) to phone
        call(LifeWire.METHOD_BLUETOOTH)?.let { answer ->
            val names = answer.getStringArray(LifeWire.NAMES).orEmpty()
            val levels = answer.getIntArray(LifeWire.LEVELS) ?: IntArray(0)
            for (i in 0 until minOf(names.size, levels.size)) found += names[i] to levels[i]
        }
        GlanceInbox.card(GlancePush.DEVICES)?.let { push ->
            for ((name, reading) in push.items) GlancePush.level(reading).takeIf { it >= 0f }?.let { found += name to Math.round(it * 100) }
            askIn((push.until - System.currentTimeMillis()).coerceAtLeast(0L) + 1_000L)
        }
        return card(found)
    }

    private fun card(found: List<Pair<String, Int>>): SceneCard? {
        val low = found.minByOrNull { it.second } ?: return null
        val pills = found.sortedBy { it.second }.take(GlancePush.MAX_ITEMS - 1).map { Pill("${it.first} ${it.second}%", it.second / 100f) }
        return SceneCard(
            host.string(R.string.scene_devices_level, low.first, low.second), host.string(R.string.scene_devices_lowest).takeIf { found.size > 1 },
            look(low.second / 100f, if (found.size > 1) Strip.PILLS else Strip.NONE).copy(pills = if (found.size > 1) pills else emptyList()),
        )
    }

    override fun sample() = card(
        listOf(host.string(R.string.scene_devices_phone) to 82, host.string(R.string.scene_devices_sample_watch) to 46, host.string(R.string.scene_devices_sample_buds) to 18),
    )!!
}

/** One currency in another over the last month (the European Central Bank's, or Coinbase's for a coin), as a line. */
internal class RatesCard : SceneSource(
    "rates", R.string.scene_rates_title, R.string.scene_rates_description, GlancePush.FINANCE, SceneLook(Art.COOKIE, R.drawable.ic_scene_rates, 9, Strip.SPARK),
) {
    override val options = listOf(GlanceOption(PAIR, R.string.scene_rates_pair, GlanceOption.Type.TEXT, R.string.scene_rates_pair_hint))

    override val every = 60 * 60_000L

    override fun read(): SceneCard? {
        val (from, to) = SceneLogic.pair(option(PAIR)) ?: default()
        val values = call(LifeWire.METHOD_RATE, "$from/$to")?.getDoubleArray(LifeWire.VALUES)?.takeIf { it.isNotEmpty() } ?: return null
        return card(from, to, values)
    }

    /** With no pair set: the dollar in the phone's own currency, or in euros where that is the dollar. */
    private fun default(): Pair<String, String> {
        val own = runCatching { Currency.getInstance(Locale.getDefault()).currencyCode }.getOrNull()
        return "USD" to (own?.takeIf { it != "USD" } ?: "EUR")
    }

    private fun card(from: String, to: String, values: DoubleArray): SceneCard {
        val locale = Locale.getDefault()
        val change = (values.last() / values.first() - 1) * 100
        val percent = java.text.DecimalFormat("+0.0;−0.0", java.text.DecimalFormatSymbols.getInstance(locale)).format(change)
        val sign = runCatching { Currency.getInstance(from).getSymbol(locale) }.getOrNull()?.takeIf { it.length <= 3 } ?: from
        return SceneCard(
            host.string(R.string.scene_rates_text, from, SceneLogic.rate(values.last(), locale), to), host.string(R.string.scene_rates_change, percent),
            look(strip = Strip.SPARK).copy(glyph = sign, values = values.map { it.toFloat() }),
        )
    }

    override fun sample() = card("USD", "MYR", doubleArrayOf(4.13, 4.16, 4.17, 4.19, 4.16, 4.14, 4.13, 4.10, 4.11, 4.08, 4.09, 4.05))

    private companion object {
        const val PAIR = "pair"
    }
}

/** Anything a plugin wants to say: Tasker, MacroDroid, Home Assistant or any other app. */
internal class AutomationCard : SceneSource(
    "automation", R.string.scene_automation_title, R.string.scene_automation_description, GlancePush.AUTOMATION, SceneLook(Art.COOKIE, R.drawable.ic_scene_bolt, 12),
) {
    override fun read(): SceneCard? = null
    override fun sample() = SceneCard(host.string(R.string.scene_automation_sample), host.string(R.string.scene_automation_sample_text), look(0.7f, Strip.WAVE))
}

/** A timer for one stretch of work; a tap on the ring starts or stops it. */
internal class FocusCard : SceneSource(
    "focus", R.string.scene_focus_title, R.string.scene_focus_description, null, SceneLook(Art.RING, R.drawable.ic_scene_focus, 12),
) {
    override val options = listOf(
        GlanceOption(
            LENGTH, R.string.scene_focus_length, GlanceOption.Type.CHOICE, R.string.scene_focus_25,
            listOf(GlanceOption.Choice("15", R.string.scene_focus_15), GlanceOption.Choice("50", R.string.scene_focus_50)), R.plurals.glance_unit_minutes,
        ),
    )

    override val every get() = if (state == null) 30 * 60_000L else TICK_MS

    private fun minutes() = GlanceOptions.number(option(LENGTH), DEFAULT_MINUTES)

    /** The stored end of the timer running, and how long it was set for. */
    private fun running(): Pair<Long, Long>? = state?.split('|')?.mapNotNull { it.toLongOrNull() }?.takeIf { it.size == 2 && it[1] > 0 }?.let { it[0] to it[1] }

    override fun read(): SceneCard {
        val (end, length) = running() ?: return idle()
        val left = end - System.currentTimeMillis()
        if (left <= 0) return SceneCard(host.string(R.string.scene_focus_over), host.string(R.string.scene_focus_over_text), look(1f), R.string.scene_focus_action_clear)
        askIn(minOf(TICK_MS, left + 500L))
        return going(((left + 59_999) / 60_000).toInt(), 1f - left / length.toFloat())
    }

    private fun idle() = SceneCard(minutesText(R.plurals.scene_focus_ready, minutes()), host.string(R.string.scene_focus_start), look(0f), R.string.scene_focus_action_start)

    private fun going(left: Int, progress: Float) =
        SceneCard(minutesText(R.plurals.scene_focus_left, left), host.string(R.string.scene_focus_going), look(progress), R.string.scene_focus_action_stop, live = true)

    private fun minutesText(plural: Int, count: Int): String = (host.resources ?: host.context.resources).getQuantityString(plural, count, count)

    override fun onTap() {
        val length = minutes() * 60_000L
        state = if (running() == null) "${System.currentTimeMillis() + length}|$length" else null
    }

    override fun sample() = going(16, 0.36f)

    private companion object {
        const val LENGTH = "length"
        const val DEFAULT_MINUTES = 25
        const val TICK_MS = 20_000L
    }
}

/** Glasses of water today; a tap on the drop adds one, and it fills up. */
internal class WaterCard : SceneSource(
    "water", R.string.scene_water_title, R.string.scene_water_description, null, SceneLook(Art.LIQUID, R.drawable.ic_scene_water, 7, Strip.SEGMENTS),
) {
    override val options = listOf(
        GlanceOption(
            GOAL, R.string.scene_water_goal, GlanceOption.Type.CHOICE, R.string.scene_water_8,
            listOf(GlanceOption.Choice("6", R.string.scene_water_6), GlanceOption.Choice("10", R.string.scene_water_10)), R.plurals.scene_water_glasses,
        ),
    )

    override fun read() = card(SceneLogic.countToday(state, LocalDate.now()))

    private fun card(drunk: Int): SceneCard {
        val goal = GlanceOptions.number(option(GOAL), DEFAULT_GOAL)
        return SceneCard(
            host.string(R.string.scene_water_text, drunk, goal), host.string(if (drunk >= goal) R.string.scene_goal_reached else R.string.scene_water_tap),
            look((drunk / goal.toFloat()).coerceIn(0f, 1f)), R.string.scene_water_action,
        )
    }

    override fun onTap() {
        val today = LocalDate.now()
        state = SceneLogic.storeToday(SceneLogic.countToday(state, today) + 1, today)
    }

    override fun sample() = card(5)

    private companion object {
        const val GOAL = "goal"
        const val DEFAULT_GOAL = 8
    }
}

/** Air quality on a dial, with fine dust and the UV index, from Open-Meteo through this module's app. */
internal class AirCard : SceneSource("air", R.string.scene_air_title, R.string.scene_air_description, null, SceneLook(Art.GAUGE, R.drawable.ic_scene_air, 8)) {

    override val options = listOf(GlanceOption(PLACE, R.string.glance_option_place, GlanceOption.Type.TEXT, R.string.glance_option_place_hint))

    override val every = 60 * 60_000L

    override fun read(): SceneCard? {
        val place = option(PLACE)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val answer = call(LifeWire.METHOD_AIR, place) ?: return null
        return card(answer.getInt(LifeWire.INDEX), answer.getDouble(LifeWire.DUST), answer.getDouble(LifeWire.UV))
    }

    private fun card(index: Int, dust: Double, uv: Double) = SceneCard(
        host.string(BANDS[SceneLogic.air(index)]), host.string(R.string.scene_air_text, Math.round(dust), Math.round(uv)),
        look(progress = (index / DIAL_END).coerceIn(0f, 1f)).copy(glyph = index.toString()),
    )

    override fun sample() = card(42, 9.0, 3.0)

    private companion object {
        const val PLACE = "place"
        const val DIAL_END = 200f
        val BANDS = intArrayOf(R.string.scene_air_good, R.string.scene_air_moderate, R.string.scene_air_sensitive, R.string.scene_air_unhealthy, R.string.scene_air_very, R.string.scene_air_hazardous)
    }
}

/** Tonight's moon, worked out on the phone. */
internal class MoonCard : SceneSource("moon", R.string.scene_moon_title, R.string.scene_moon_description, null, SceneLook(Art.MOON, R.drawable.ic_when_night, 8)) {

    override val every = 3 * 60 * 60_000L

    override fun read(): SceneCard {
        val phase = SceneLogic.moon(System.currentTimeMillis())
        val full = phase < 0.5f
        val days = SceneLogic.daysTo(phase, if (full) 0.5f else 1f)
        val resources = host.resources ?: host.context.resources
        return SceneCard(
            host.string(NAMES[SceneLogic.moonName(phase)]),
            host.string(R.string.scene_moon_text, SceneLogic.lit(phase), resources.getQuantityString(if (full) R.plurals.scene_moon_full_in else R.plurals.scene_moon_new_in, days, days)),
            look().copy(values = listOf(Math.round(phase * 100) / 100f)),
        )
    }

    override fun sample() = read()

    private companion object {
        val NAMES = intArrayOf(
            R.string.scene_moon_new, R.string.scene_moon_waxing_crescent, R.string.scene_moon_first, R.string.scene_moon_waxing_gibbous,
            R.string.scene_moon_full, R.string.scene_moon_waning_gibbous, R.string.scene_moon_last, R.string.scene_moon_waning_crescent,
        )
    }
}

/** How much of the year, month, week or day has gone, as a row of blocks. */
internal class TimeLeftCard : SceneSource(
    "time_left", R.string.scene_time_title, R.string.scene_time_description, null, SceneLook(Art.RING, R.drawable.ic_glance_hourglass, 12, Strip.SEGMENTS),
) {
    override val options = listOf(
        GlanceOption(
            SPAN, R.string.scene_time_span, GlanceOption.Type.CHOICE, R.string.scene_time_year,
            listOf(GlanceOption.Choice(MONTH, R.string.scene_time_month), GlanceOption.Choice(WEEK, R.string.scene_time_week), GlanceOption.Choice(DAY, R.string.scene_time_day)),
        ),
    )

    override val every = 15 * 60_000L

    override fun read(): SceneCard {
        val now = LocalDateTime.now()
        val chosen = option(SPAN)
        val (name, span) = when (chosen) {
            MONTH -> R.string.scene_time_month to SceneLogic.month(now)
            WEEK -> R.string.scene_time_week to SceneLogic.week(now, WeekFields.of(Locale.getDefault()).firstDayOfWeek)
            DAY -> R.string.scene_time_day to SceneLogic.day(now)
            else -> R.string.scene_time_year to SceneLogic.year(now)
        }
        val percent = java.text.NumberFormat.getPercentInstance().format((span.passed * 100).toInt() / 100.0)
        val resources = host.resources ?: host.context.resources
        return SceneCard(
            host.string(R.string.scene_time_text, host.string(name), percent),
            resources.getQuantityString(if (chosen == DAY) R.plurals.scene_time_hours_left else R.plurals.scene_time_days_left, span.left, span.left),
            look((span.passed * 200).toInt() / 200f, Strip.SEGMENTS, span.blocks),
        )
    }

    override fun sample() = read()

    private companion object {
        const val SPAN = "span"
        const val MONTH = "month"
        const val WEEK = "week"
        const val DAY = "day"
    }
}
