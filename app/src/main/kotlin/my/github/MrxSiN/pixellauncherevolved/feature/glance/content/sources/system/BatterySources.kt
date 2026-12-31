package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system

import android.content.Intent
import android.os.BatteryManager
import android.os.SystemClock
import android.text.format.DateFormat
import java.util.Date
import java.util.Locale
import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceItem
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceMoment
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOption
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOptions
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceSource
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceWhen
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Art
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Pill
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Strip
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system.SystemLogic.Charge
import my.github.MrxSiN.pixellauncherevolved.settings.LauncherSettings

/**
 * A source fed by [SystemMeter]: [compose] builds what it shows on the meter's thread, and At a
 * Glance hears of it only when the title or subtitle changed. [content] reads one `@Volatile` item.
 */
abstract class MeterSource(id: String, kind: Kind, title: Int, description: Int) :
    GlanceSource(id, kind, title, description), SystemMeter.User {

    override val battery: Boolean get() = true

    @Volatile private var item: GlanceItem? = null

    /** On the meter's thread: what to show now, or null. */
    protected abstract fun compose(): GlanceItem?

    override fun start() {
        readOptions()
        onStart()
        SystemMeter.acquire(host.context, host.logger, this)
    }

    override fun stop() {
        SystemMeter.release(this)
        onStop()
        item = null
    }

    /** Main thread: copy the options [compose] reads into `@Volatile` fields, so it never reads preferences. */
    protected open fun readOptions() {}

    protected open fun onStart() {}

    protected open fun onStop() {}

    override fun content(): GlanceItem? = item

    override fun onMeter() = refresh()

    /** Any thread: rebuilds the item, telling At a Glance only when its text changed. */
    @Synchronized
    protected fun refresh() {
        val next = compose()
        val now = item
        if (next?.scene == now?.scene && next?.title?.toString() == now?.title?.toString() && next?.subtitle?.toString() == now?.subtitle?.toString()) return
        item = next
        host.changed()
    }

    override fun onOptionsChanged() {
        readOptions()
        refresh()
    }

    /** Whether watts are read to a tenth. */
    protected open val decimals: Boolean get() = true

    protected fun watts(milliwatts: Int): String = String.format(Locale.getDefault(), if (decimals) "%.1f W" else "%.0f W", milliwatts / 1000f)

    /** Watts into the battery now, or null without a reading. */
    protected fun power(): String? =
        SystemLogic.milliwatts(SystemMeter.microamps, SystemMeter.millivolts).takeIf { it != SystemLogic.UNKNOWN }?.let(::watts)

    /** The most watts into the battery since plugging in. */
    protected fun peak(): String? =
        SystemMeter.peakMilliwatts.takeIf { it != SystemLogic.UNKNOWN }?.let { host.string(R.string.glance_system_power_peak, watts(it)) }

    /** The most watts the charger agreed to supply. */
    protected fun charger(): String? =
        SystemLogic.chargerMilliwatts(SystemMeter.maxMicroamps, SystemMeter.maxMicrovolts).takeIf { it != SystemLogic.UNKNOWN }
            ?.let { host.string(R.string.glance_system_power_charger, watts(it)) }

    protected fun clock(wall: Long): String = DateFormat.getTimeFormat(host.context).format(Date(wall))

    protected fun celsius(tenths: Int): String = String.format(Locale.getDefault(), "%.1f °C", tenths / 10f)

    protected val batteryTap: Intent
        get() = Intent(Intent.ACTION_POWER_USAGE_SUMMARY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/**
 * While plugged in: Charging, Charging wirelessly, Extreme charging, Not charging or Charged, or what
 * Pixel's battery protection is doing ([SystemLogic.Charge]), with the percent, beside a
 * bolt that fills as the phone does. Under it, a pill for each reading the person switched on: the
 * power into the battery, its peak since plugging in, what the charger can supply, current and voltage,
 * battery temperature, what this plug-in added; over it, when Android expects it full.
 *
 * Watts, milliamps, volts and °C are the battery's own readings, so the battery side only. The
 * charger's number is the most it agreed to supply, not what flows. "Not charging" while plugged in says only that: with no
 * battery protection holding it Android does not say why (heat, a weak charger), so the card does not guess.
 */
class ChargingCard : MeterSource("charging", Kind.CARD, R.string.glance_system_charging_title, R.string.glance_system_charging_description) {

    override val options = listOf(
        GlanceOptions.toggle(NOW, R.string.glance_option_charging_now),
        GlanceOptions.toggle(PEAK, R.string.glance_option_charging_peak),
        GlanceOptions.toggle(CHARGER, R.string.glance_option_charging_charger, on = false),
        GlanceOptions.toggle(CURRENT, R.string.glance_option_charging_current, on = false),
        GlanceOptions.toggle(TEMPERATURE, R.string.glance_option_charging_temperature, on = false),
        GlanceOptions.toggle(SESSION, R.string.glance_option_charging_session, on = false),
        GlanceOptions.toggle(FULL_BY, R.string.glance_option_charging_full_by),
    )

    /** The names of the readings switched on. */
    @Volatile private var shown: Set<String> = emptySet()

    override fun readOptions() {
        // Before each reading had a switch, one choice named the reading shown.
        option(DETAIL)?.let { old ->
            val on = if (old == ALL) setOf(NOW, PEAK, CHARGER) else setOf(old)
            LauncherSettings.preferences(host.context).edit().apply {
                for (reading in options) putString(GlanceOptions.key(id, reading.name), if (reading.name in on) GlanceOptions.ON else GlanceOptions.OFF)
                remove(GlanceOptions.key(id, DETAIL))
            }.apply()
        }
        shown = options.map { it.name }.filterTo(HashSet(), ::on)
    }

    override fun compose(): GlanceItem? {
        val m = SystemMeter
        if (m.plugged == 0 || m.level < 0) return null
        val charge = SystemLogic.charge(m.charging, m.status == BatteryManager.BATTERY_STATUS_FULL, m.level, m.chargingState, m.limitOn, m.extreme)
        val state = when (charge) {
            Charge.FULL -> R.string.glance_system_charged
            Charge.AT_LIMIT -> R.string.glance_system_charged_to_limit
            Charge.ADAPTIVE -> R.string.glance_system_adaptive
            Charge.HELD -> R.string.glance_system_held
            Charge.NOT_CHARGING -> R.string.glance_system_not_charging
            Charge.EXTREME -> R.string.glance_system_extreme
            Charge.RECALIBRATING, Charge.CHARGING ->
                if (m.plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS) R.string.glance_system_charging_wirelessly else R.string.glance_system_charging
        }
        val by = if (FULL_BY !in shown || !m.charging || m.fullAt <= 0) null
        else host.string(if (SystemLogic.endsAtLimit(m.level, m.limitOn)) R.string.glance_system_done_by else R.string.glance_system_full_by, clock(m.fullAt))
        return card(
            host.string(state), m.level,
            listOfNotNull(if (charge == Charge.RECALIBRATING) host.string(R.string.glance_system_recalibrating) else null, by).joinToString(" · ").ifEmpty { null },
            readings(),
        )
    }

    private fun card(state: String, level: Int, detail: String?, readings: List<String>) = GlanceItem(
        title = host.string(R.string.glance_system_state_percent, state, level),
        subtitle = detail,
        icon = host.icon(R.drawable.ic_glance_extra_battery_charging),
        tapIntent = batteryTap,
        live = true,
        scene = GlanceScene(
            Art.LIQUID, if (readings.isEmpty()) Strip.NONE else Strip.PILLS, icon = host.icon(R.drawable.ic_scene_bolt), progress = level / 100f,
            pills = readings.map { Pill(it) },
        ),
    )

    /** Demo: shown while the moment is plugged in; unplugged for real, the state and percent without readings. */
    override fun preview(moment: GlanceMoment): GlanceItem? {
        if (!moment.has(GlanceWhen.CHARGING)) return null
        return content() ?: card(host.string(R.string.glance_system_charging), SystemMeter.level.coerceAtLeast(0), null, emptyList())
    }

    override fun example(): GlanceItem? {
        readOptions()
        val readings = listOfNotNull(
            watts(18_200).takeIf { NOW in shown },
            host.string(R.string.glance_system_power_peak, watts(27_000)).takeIf { PEAK in shown },
            host.string(R.string.glance_system_power_charger, watts(30_000)).takeIf { CHARGER in shown },
            host.string(R.string.glance_system_ma, 4_300).takeIf { CURRENT in shown },
            String.format(Locale.getDefault(), "%.2f V", 4.21f).takeIf { CURRENT in shown },
            celsius(312).takeIf { TEMPERATURE in shown },
            host.string(R.string.glance_system_session, 22, 35).takeIf { SESSION in shown },
        )
        val by = if (FULL_BY in shown) host.string(R.string.glance_system_full_by, clock(System.currentTimeMillis() + 50 * 60_000L)) else null
        return card(host.string(R.string.glance_system_charging), 64, by, readings)
    }

    /** What the battery and the charger read now, as short as a pill. */
    private fun readings(): List<String> {
        val m = SystemMeter
        val out = ArrayList<String>()
        if (m.charging) {
            if (NOW in shown) power()?.let { out += it }
            if (PEAK in shown) peak()?.let { out += it }
        }
        if (CHARGER in shown) charger()?.let { out += it }
        if (CURRENT in shown && m.charging) {
            SystemLogic.milliamps(m.microamps).takeIf { it != SystemLogic.UNKNOWN }?.let { out += host.string(R.string.glance_system_ma, it) }
            if (m.millivolts != SystemLogic.UNKNOWN) out += String.format(Locale.getDefault(), "%.2f V", m.millivolts / 1000f)
        }
        if (TEMPERATURE in shown && m.tenths != SystemLogic.UNKNOWN) out += celsius(m.tenths)
        if (SESSION in shown && m.sessionLevel >= 0) {
            out += host.string(R.string.glance_system_session, m.level - m.sessionLevel, ((SystemClock.elapsedRealtime() - m.sessionStart) / 60_000L).toInt())
        }
        return out
    }

    private companion object {
        /** The one choice there was before, and its value for three of them. */
        const val DETAIL = "detail"
        const val ALL = "all"
        const val NOW = "now"
        const val PEAK = "peak"
        const val CURRENT = "current"
        const val TEMPERATURE = "temperature"
        const val SESSION = "session"
        const val CHARGER = "charger"
        const val FULL_BY = "full_by"
    }
}

/** While charging, beside the date: the watts going into the battery (default), their peak, the charger's, milliamps, or Android's full-by time. */
class ChargingExtra : MeterSource("charging_speed", Kind.EXTRA, R.string.glance_system_speed_title, R.string.glance_system_speed_description) {

    override val options = listOf(
        GlanceOption(
            SHOW, R.string.glance_option_speed_title, GlanceOption.Type.CHOICE, R.string.glance_option_speed_watts,
            listOf(
                GlanceOption.Choice(PEAK, R.string.glance_option_power_peak),
                GlanceOption.Choice(CHARGER, R.string.glance_option_charging_detail_charger),
                GlanceOption.Choice(MILLIAMPS, R.string.glance_option_speed_ma),
                GlanceOption.Choice(FULL_BY, R.string.glance_option_speed_full_by),
            ),
        ),
        GlanceOptions.toggle(DECIMALS, R.string.glance_option_speed_decimals),
    )

    override val decimals: Boolean get() = tenths
    @Volatile private var tenths = true

    @Volatile private var show: String? = null

    override fun readOptions() {
        show = option(SHOW)
        tenths = on(DECIMALS)
    }

    override fun compose(): GlanceItem? {
        val m = SystemMeter
        if (!m.charging) return null
        val title = when (show) {
            MILLIAMPS -> SystemLogic.milliamps(m.microamps).takeIf { it != SystemLogic.UNKNOWN }?.let { host.string(R.string.glance_system_ma, it) }
            FULL_BY -> m.fullAt.takeIf { it > 0 }?.let { host.string(R.string.glance_system_full_by_short, clock(it)) }
            PEAK -> peak()
            CHARGER -> charger()
            else -> power()
        } ?: return null
        return item(title)
    }

    private fun item(title: String) = GlanceItem(title = title, icon = host.icon(R.drawable.ic_glance_extra_battery_charging), tapIntent = batteryTap)

    override fun example(): GlanceItem? {
        readOptions()
        return item(
            when (show) {
                MILLIAMPS -> host.string(R.string.glance_system_ma, 4_300)
                FULL_BY -> host.string(R.string.glance_system_full_by_short, clock(System.currentTimeMillis() + 50 * 60_000L))
                PEAK -> host.string(R.string.glance_system_power_peak, watts(27_000))
                CHARGER -> host.string(R.string.glance_system_power_charger, watts(30_000))
                else -> watts(EXAMPLE_MILLIWATTS)
            },
        )
    }

    /** Demo: shown while the moment is charging; with no reading for real, "Charging" stands in for the number. */
    override fun preview(moment: GlanceMoment): GlanceItem? {
        if (!moment.has(GlanceWhen.CHARGING)) return null
        return content() ?: GlanceItem(title = host.string(R.string.glance_system_charging), icon = host.icon(R.drawable.ic_glance_extra_battery_charging), tapIntent = batteryTap)
    }

    private companion object {
        const val EXAMPLE_MILLIWATTS = 18_200
        const val SHOW = "show"
        const val DECIMALS = "decimals"
        const val PEAK = "peak"
        const val CHARGER = "charger"
        const val MILLIAMPS = "ma"
        const val FULL_BY = "full_by"
    }
}
