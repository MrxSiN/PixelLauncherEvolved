package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.extras

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceItem
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceMoment
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOption
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOptions
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceSource
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceWhen

/**
 * The battery percentage beside the date, with a bolt icon while charging. Rewritten from the
 * behaviour of Smartspacer's battery complication.
 *
 * One sticky `ACTION_BATTERY_CHANGED` receiver; At a Glance is only told when the shown percent or
 * the charging state changes, not on every voltage or temperature tick.
 */
class BatteryExtra : GlanceSource("battery", Kind.EXTRA, R.string.glance_extra_battery_title, R.string.glance_extra_battery_description) {

    @Volatile private var percent = -1
    @Volatile private var charging = false

    override val options = listOf(
        GlanceOption(
            BELOW, R.string.glance_option_battery_title, GlanceOption.Type.CHOICE, R.string.glance_option_battery_always,
            listOf(
                GlanceOption.Choice("50", R.string.glance_option_battery_50),
                GlanceOption.Choice("30", R.string.glance_option_battery_30),
                GlanceOption.Choice("20", R.string.glance_option_battery_20),
            ),
            R.plurals.glance_unit_percent_below, number = 100,
        ),
        GlanceOption(
            SHOW, R.string.glance_option_battery_show, GlanceOption.Type.CHOICE, R.string.glance_option_battery_percent,
            listOf(GlanceOption.Choice(TIME, R.string.glance_option_battery_time), GlanceOption.Choice(BOTH, R.string.glance_option_battery_both)),
        ),
        GlanceOptions.toggle(PLUGGED, R.string.glance_option_battery_plugged),
    )

    /** Android's estimate until the battery is empty, or full while charging; 0 when it has none. */
    @Volatile private var left = 0L

    private fun readLeft() {
        left = if (option(SHOW) == null) 0L else runCatching {
            if (charging) host.context.getSystemService(BatteryManager::class.java)?.computeChargeTimeRemaining()
            else host.context.getSystemService(PowerManager::class.java)?.batteryDischargePrediction?.toMillis()
        }.getOrNull()?.coerceAtLeast(0L) ?: 0L
    }

    /** Shows only at or below this percent ([BELOW]); 100 is always. */
    @Volatile private var below = 100

    override fun onOptionsChanged() {
        below = GlanceOptions.number(option(BELOW), 100)
        readLeft()
        host.changed()
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = read(intent)
    }

    override fun start() {
        below = GlanceOptions.number(option(BELOW), 100)
        val sticky = host.context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), Context.RECEIVER_NOT_EXPORTED)
        if (sticky != null) read(sticky)
    }

    override fun stop() {
        runCatching { host.context.unregisterReceiver(receiver) }
    }

    private fun read(intent: Intent) {
        val now = GlanceExtraLogic.percent(
            intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
        )
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        if (now == percent && plugged == charging) return
        percent = now
        charging = plugged
        readLeft()
        host.changed()
    }

    override fun content(): GlanceItem? {
        val level = percent
        if (level < 0 || level > below || (charging && !on(PLUGGED))) return null
        return item(level, charging)
    }

    /** Demo: the moment's charging and low battery states, with the real percent where it agrees with them. */
    override fun preview(moment: GlanceMoment): GlanceItem? {
        val level = GlanceExtraLogic.previewPercent(percent, moment.has(GlanceWhen.LOW_BATTERY), lowLevel())
        return if (level > below) null else item(level, moment.has(GlanceWhen.CHARGING))
    }

    /** The system's low battery warning level, read from the framework's own resource; settings only. */
    private fun lowLevel(): Int {
        val res = android.content.res.Resources.getSystem()
        val id = res.getIdentifier(LOW_LEVEL, "integer", "android")
        return if (id != 0) res.getInteger(id) else 0
    }

    /** Without an estimate, the percent stands in for it. */
    override fun example(): GlanceItem? = item(minOf(percent.takeIf { it > 0 } ?: 64, GlanceOptions.number(option(BELOW), 100)), false, left.takeIf { it > 0 } ?: EXAMPLE_LEFT)

    private fun said(level: Int, left: Long): String {
        if (option(SHOW) == null) return "$level%"
        val minutes = (left / 60_000L).toInt().takeIf { it > 0 } ?: return "$level%"
        val time = if (minutes >= 60) host.string(R.string.glance_more_wellbeing_hm, minutes / 60, minutes % 60) else host.string(R.string.glance_more_wellbeing_m, minutes)
        return if (option(SHOW) == BOTH) "$level% · $time" else time
    }

    private fun item(level: Int, plugged: Boolean, left: Long = this.left) = GlanceItem(
        title = said(level, left),
        icon = host.icon(if (plugged) R.drawable.ic_glance_extra_battery_charging else R.drawable.ic_glance_extra_battery),
        tapIntent = Intent(Intent.ACTION_POWER_USAGE_SUMMARY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    private companion object {
        const val BELOW = "below"
        const val EXAMPLE_LEFT = 9 * 3_600_000L + 20 * 60_000L
        const val SHOW = "show"
        const val TIME = "time"
        const val BOTH = "both"
        const val PLUGGED = "plugged"
        const val LOW_LEVEL = "config_lowBatteryWarningLevel"
    }
}
