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
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceSource
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceWhen
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system.SystemLogic.Charge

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
        if (next?.title?.toString() == now?.title?.toString() && next?.subtitle?.toString() == now?.subtitle?.toString()) return
        item = next
        host.changed()
    }

    override fun onOptionsChanged() {
        readOptions()
        refresh()
    }

    protected fun watts(milliwatts: Int): String = String.format(Locale.getDefault(), "%.1f W", milliwatts / 1000f)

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
 * Pixel's battery protection is doing ([SystemLogic.Charge]), with the percent, and a
 * second line the person picks: power into the battery and Android's full-by estimate (the default),
 * that power alone, its peak since plugging in, what the charger can supply, those three together,
 * current and voltage, battery temperature, or what this plug-in added so far.
 *
 * Watts, milliamps, volts and °C are the battery's own readings, so the battery side only. The
 * charger's number is the most it agreed to supply, not what flows. "Not charging" while plugged in says only that: with no
 * battery protection holding it Android does not say why (heat, a weak charger), so the card does not guess.
 */
class ChargingCard : MeterSource("charging", Kind.CARD, R.string.glance_system_charging_title, R.string.glance_system_charging_description) {

    override val options = listOf(
        GlanceOption(
            DETAIL, R.string.glance_option_charging_detail_title, GlanceOption.Type.CHOICE, R.string.glance_option_charging_detail_power,
            listOf(
                GlanceOption.Choice(NOW, R.string.glance_option_power_now),
                GlanceOption.Choice(PEAK, R.string.glance_option_power_peak),
                GlanceOption.Choice(CHARGER, R.string.glance_option_charging_detail_charger),
                GlanceOption.Choice(ALL, R.string.glance_option_charging_detail_all),
                GlanceOption.Choice(CURRENT, R.string.glance_option_charging_detail_current),
                GlanceOption.Choice(TEMPERATURE, R.string.glance_option_charging_detail_temperature),
                GlanceOption.Choice(SESSION, R.string.glance_option_charging_detail_session),
            ),
        ),
    )

    @Volatile private var detail: String? = null

    override fun readOptions() {
        detail = option(DETAIL)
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
        val subtitle = when (charge) {
            Charge.FULL -> null
            Charge.RECALIBRATING -> listOfNotNull(host.string(R.string.glance_system_recalibrating), detail()).joinToString(" · ")
            else -> detail()
        }
        return GlanceItem(
            title = host.string(R.string.glance_system_state_percent, host.string(state), m.level),
            subtitle = subtitle,
            icon = host.icon(R.drawable.ic_glance_extra_battery_charging),
            tapIntent = batteryTap,
            live = true,
        )
    }

    /** Demo: shown while the moment is plugged in; unplugged for real, the state and percent without readings. */
    override fun preview(moment: GlanceMoment): GlanceItem? {
        if (!moment.has(GlanceWhen.CHARGING)) return null
        return content() ?: GlanceItem(
            title = host.string(R.string.glance_system_state_percent, host.string(R.string.glance_system_charging), SystemMeter.level.coerceAtLeast(0)),
            icon = host.icon(R.drawable.ic_glance_extra_battery_charging),
            tapIntent = batteryTap,
            live = true,
        )
    }

    private fun detail(): String? {
        val m = SystemMeter
        return when (detail) {
            CURRENT -> {
                if (!m.charging) return null
                val ma = SystemLogic.milliamps(m.microamps)
                val parts = ArrayList<String>(2)
                if (ma != SystemLogic.UNKNOWN) parts += host.string(R.string.glance_system_ma, ma)
                if (m.millivolts != SystemLogic.UNKNOWN) parts += String.format(Locale.getDefault(), "%.2f V", m.millivolts / 1000f)
                parts.joinToString(" · ").ifEmpty { null }
            }
            TEMPERATURE -> m.tenths.takeIf { it != SystemLogic.UNKNOWN }?.let { host.string(R.string.glance_system_battery_temperature, celsius(it)) }
            NOW -> if (m.charging) power()?.let { host.string(R.string.glance_system_into_battery, it) } else null
            PEAK -> if (m.charging) peak() else null
            ALL -> {
                if (!m.charging) return null
                val now = power()?.let { host.string(R.string.glance_system_power_now, it) }
                listOfNotNull(now, peak(), charger()).joinToString(" · ").ifEmpty { null }
            }
            CHARGER -> {
                val mw = SystemLogic.chargerMilliwatts(m.maxMicroamps, m.maxMicrovolts)
                if (mw == SystemLogic.UNKNOWN) return null
                host.string(
                    R.string.glance_system_charger, watts(mw),
                    String.format(Locale.getDefault(), "%.0f V", m.maxMicrovolts / 1_000_000f),
                    String.format(Locale.getDefault(), "%.1f A", m.maxMicroamps / 1_000_000f),
                )
            }
            SESSION -> {
                if (m.sessionLevel < 0) return null
                val minutes = ((SystemClock.elapsedRealtime() - m.sessionStart) / 60_000L).toInt()
                host.string(R.string.glance_system_session, m.level - m.sessionLevel, minutes)
            }
            else -> {
                if (!m.charging) return null
                val power = power()?.let { host.string(R.string.glance_system_into_battery, it) }
                val by = if (m.fullAt > 0) host.string(if (SystemLogic.endsAtLimit(m.level, m.limitOn)) R.string.glance_system_done_by else R.string.glance_system_full_by, clock(m.fullAt)) else null
                listOfNotNull(power, by).joinToString(" · ").ifEmpty { null }
            }
        }
    }

    private companion object {
        const val DETAIL = "detail"
        const val NOW = "now"
        const val PEAK = "peak"
        const val ALL = "all"
        const val CURRENT = "current"
        const val TEMPERATURE = "temperature"
        const val SESSION = "session"
        const val CHARGER = "charger"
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
    )

    @Volatile private var show: String? = null

    override fun readOptions() {
        show = option(SHOW)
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
        return GlanceItem(title = title, icon = host.icon(R.drawable.ic_glance_extra_battery_charging), tapIntent = batteryTap)
    }

    /** Demo: shown while the moment is charging; with no reading for real, "Charging" stands in for the number. */
    override fun preview(moment: GlanceMoment): GlanceItem? {
        if (!moment.has(GlanceWhen.CHARGING)) return null
        return content() ?: GlanceItem(title = host.string(R.string.glance_system_charging), icon = host.icon(R.drawable.ic_glance_extra_battery_charging), tapIntent = batteryTap)
    }

    private companion object {
        const val SHOW = "show"
        const val PEAK = "peak"
        const val CHARGER = "charger"
        const val MILLIAMPS = "ma"
        const val FULL_BY = "full_by"
    }
}
