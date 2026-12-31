package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system

import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.provider.Settings
import android.text.format.Formatter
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

/**
 * "Phone is warm" or "Phone is hot": at Android's MODERATE thermal status or above
 * (`PowerManager.OnThermalStatusChangedListener`), or when the battery reaches the chosen temperature.
 */
class ThermalCard : MeterSource(ID, Kind.CARD, R.string.glance_system_heat_title, R.string.glance_system_heat_description) {

    override val options = listOf(
        GlanceOption(
            ABOVE, R.string.glance_option_heat_title, GlanceOption.Type.CHOICE, R.string.glance_option_heat_40,
            listOf(
                GlanceOption.Choice("43", R.string.glance_option_heat_43),
                GlanceOption.Choice("45", R.string.glance_option_heat_45),
            ),
            R.plurals.glance_unit_celsius, number = 40,
        ),
        GlanceOption(
            UNIT, R.string.glance_option_weather_unit, GlanceOption.Type.CHOICE, R.string.glance_option_weather_celsius,
            listOf(GlanceOption.Choice(FAHRENHEIT, R.string.glance_option_weather_fahrenheit)),
        ),
        GlanceOptions.toggle(READING, R.string.glance_option_heat_reading),
    )
    @Volatile private var fahrenheit = false
    @Volatile private var reading = true

    @Volatile private var threshold = DEFAULT_ABOVE
    @Volatile private var thermal = PowerManager.THERMAL_STATUS_NONE
    private var power: PowerManager? = null

    private val listener = PowerManager.OnThermalStatusChangedListener { status ->
        if (status != thermal) {
            thermal = status
            refresh()
        }
    }

    override fun readOptions() {
        threshold = GlanceOptions.number(option(ABOVE), DEFAULT_ABOVE)
        fahrenheit = option(UNIT) == FAHRENHEIT
        reading = on(READING)
    }

    override fun onStart() {
        // Called once straight away with the current status.
        power = host.context.getSystemService(PowerManager::class.java)?.also { it.addThermalStatusListener(host.context.mainExecutor, listener) }
    }

    override fun onStop() {
        runCatching { power?.removeThermalStatusListener(listener) }
        power = null
        thermal = PowerManager.THERMAL_STATUS_NONE
    }

    override fun compose(): GlanceItem? {
        val tenths = SystemMeter.tenths
        val heat = SystemLogic.heat(thermal, tenths, threshold)
        return if (heat == SystemLogic.HEAT_NONE) null else item(heat, tenths)
    }

    override fun example(): GlanceItem? {
        readOptions()
        return item(SystemLogic.HEAT_WARM, threshold * 10 + 6)
    }

    private fun item(heat: Int, tenths: Int): GlanceItem {
        return GlanceItem(
            title = host.string(if (heat == SystemLogic.HEAT_HOT) R.string.glance_system_hot else R.string.glance_system_warm),
            subtitle = tenths.takeIf { it != SystemLogic.UNKNOWN && reading }?.let {
                host.string(R.string.glance_system_battery_temperature, if (fahrenheit) String.format(Locale.getDefault(), "%.1f °F", it * 0.18f + 32f) else celsius(it))
            },
            icon = host.icon(R.drawable.ic_glance_thermostat),
            tapIntent = batteryTap,
            live = true,
            // The thermometer runs from a cool battery to one Android stops charging, to the nearest degree.
            scene = GlanceScene(
                Art.THERMO,
                progress = if (tenths == SystemLogic.UNKNOWN) 1f else ((tenths / 10 - COOL) / (HOT - COOL).toFloat()).coerceIn(0f, 1f),
            ),
        )
    }

    /** The id and threshold the "Phone hot" condition reads too. */
    internal companion object {
        const val ID = "heat"
        const val ABOVE = "above"
        const val DEFAULT_ABOVE = 40
        const val UNIT = "unit"
        const val FAHRENHEIT = "f"
        const val READING = "reading"
        const val COOL = 20
        const val HOT = 50
    }
}

/**
 * Free internal storage beside the date ("12 GB free"), when it is at or below the chosen share.
 * Read with `StatFs` on the meter's thread when the source starts and each time the screen turns on.
 */
class StorageExtra : MeterSource(ID, Kind.EXTRA, R.string.glance_system_storage_title, R.string.glance_system_storage_description) {

    override val battery: Boolean get() = false

    override val options = listOf(
        GlanceOption(
            BELOW, R.string.glance_option_storage_title, GlanceOption.Type.CHOICE, R.string.glance_option_storage_10,
            listOf(
                GlanceOption.Choice("5", R.string.glance_option_storage_5),
                GlanceOption.Choice("20", R.string.glance_option_storage_20),
                GlanceOption.Choice("100", R.string.glance_option_storage_always),
            ),
            R.plurals.glance_unit_percent_below, number = 10,
        ),
        GlanceOption(
            SHOW, R.string.glance_option_storage_show, GlanceOption.Type.CHOICE, R.string.glance_option_storage_free,
            listOf(GlanceOption.Choice(PERCENT, R.string.glance_option_storage_percent), GlanceOption.Choice(USED, R.string.glance_option_storage_used)),
        ),
    )
    @Volatile private var show: String? = null

    @Volatile private var below = DEFAULT_BELOW
    @Volatile private var free = -1L
    @Volatile private var total = 0L
    private var screenWasOn = false

    override fun readOptions() {
        below = GlanceOptions.number(option(BELOW), DEFAULT_BELOW)
        show = option(SHOW)
    }

    override fun onMeter() {
        val on = SystemMeter.screenOn
        if (free < 0 || (on && !screenWasOn)) {
            runCatching {
                val stat = StatFs(Environment.getDataDirectory().path)
                free = stat.availableBytes
                total = stat.totalBytes
            }.onFailure { host.logger.warn("Free storage could not be read", it) }
        }
        screenWasOn = on
        refresh()
    }

    override fun onStop() {
        free = -1L
        screenWasOn = false
    }

    override fun compose(): GlanceItem? {
        val bytes = free
        return if (SystemLogic.storageShows(bytes, total, below)) item(bytes, total) else null
    }

    override fun example(): GlanceItem? {
        readOptions()
        return item(18_000_000_000L, 256_000_000_000L)
    }

    private fun item(bytes: Long, total: Long): GlanceItem {
        return GlanceItem(
            title = when (show) {
                PERCENT -> host.string(R.string.glance_system_storage_free, java.text.NumberFormat.getPercentInstance().format(bytes * 100 / total / 100.0))
                USED -> host.string(R.string.glance_system_storage_used, java.text.NumberFormat.getPercentInstance().format((total - bytes) * 100 / total / 100.0))
                else -> host.string(R.string.glance_system_storage_free, Formatter.formatShortFileSize(host.context, bytes))
            },
            icon = host.icon(R.drawable.ic_glance_storage),
            tapIntent = Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /** The id and threshold the "Low storage" condition reads too. */
    internal companion object {
        const val ID = "storage"
        const val BELOW = "below"
        const val DEFAULT_BELOW = 10
        const val SHOW = "show"
        const val PERCENT = "percent"
        const val USED = "used"
    }
}

/**
 * "No internet" while the default network is connected but not validated, "Sign in to network" behind
 * a captive portal. A problem shows only after it has lasted a while ([AFTER]), so switching networks
 * does not flash the card; it clears at once.
 */
class ConnectivityCard : GlanceSource("connectivity", Kind.CARD, R.string.glance_system_connectivity_title, R.string.glance_system_connectivity_description) {

    @Volatile private var shown = SystemLogic.PROBLEM_NONE
    @Volatile private var wifi = false
    private var pending = SystemLogic.PROBLEM_NONE
    private var manager: ConnectivityManager? = null

    private val apply = Runnable { show(pending) }

    /** Registered with the main handler, so every call is on the main thread. */
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            wifi = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            seen(
                SystemLogic.problem(
                    true,
                    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL),
                ),
            )
        }

        override fun onLost(network: Network) = seen(SystemLogic.PROBLEM_NONE)
    }

    private fun seen(problem: Int) {
        pending = problem
        host.main.removeCallbacks(apply)
        if (problem == SystemLogic.PROBLEM_NONE) show(problem) else if (problem != shown) host.main.postDelayed(apply, GlanceOptions.number(option(AFTER), DEFAULT_AFTER) * 1_000L)
    }

    private fun show(problem: Int) {
        if (problem == shown) return
        shown = problem
        host.changed()
    }

    override fun start() {
        manager = host.context.getSystemService(ConnectivityManager::class.java)?.also { it.registerDefaultNetworkCallback(callback, host.main) }
    }

    override fun stop() {
        runCatching { manager?.unregisterNetworkCallback(callback) }
        manager = null
        host.main.removeCallbacks(apply)
        shown = SystemLogic.PROBLEM_NONE
    }

    override val options = listOf(
        GlanceOption(
            AFTER, R.string.glance_option_connectivity_after, GlanceOption.Type.CHOICE, R.string.glance_option_connectivity_5,
            listOf(GlanceOption.Choice("30", R.string.glance_option_connectivity_30), GlanceOption.Choice("60", R.string.glance_option_connectivity_60)),
            R.plurals.glance_unit_seconds, number = 5,
        ),
        GlanceOptions.toggle(NETWORK, R.string.glance_option_connectivity_network),
    )

    override fun onOptionsChanged() = host.changed()

    private val open by lazy { Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

    override fun content(): GlanceItem? {
        val problem = shown
        if (problem == SystemLogic.PROBLEM_NONE) return null
        return item(problem, wifi)
    }

    /** Demo: shown while the moment is offline (the real problem when there is one, else "No internet"), over the moment's Wi-Fi or mobile. */
    override fun preview(moment: GlanceMoment): GlanceItem? {
        if (!moment.has(GlanceWhen.OFFLINE)) return null
        val problem = shown.takeIf { it != SystemLogic.PROBLEM_NONE } ?: SystemLogic.PROBLEM_NO_INTERNET
        return item(problem, moment.has(GlanceWhen.WIFI) || (!moment.has(GlanceWhen.MOBILE) && wifi))
    }

    override fun example(): GlanceItem? = item(SystemLogic.PROBLEM_NO_INTERNET, true)

    private fun item(problem: Int, onWifi: Boolean) = GlanceItem(
        title = host.string(if (problem == SystemLogic.PROBLEM_SIGN_IN) R.string.glance_system_sign_in else R.string.glance_system_no_internet),
        subtitle = if (on(NETWORK)) host.string(if (onWifi) R.string.glance_short_wifi else R.string.glance_short_mobile) else null,
        icon = host.icon(R.drawable.ic_glance_cloud_off),
        tapIntent = open,
        scene = GlanceScene(Art.COOKIE, lobes = 4),
    )

    private companion object {
        const val AFTER = "after"
        const val DEFAULT_AFTER = 5
        const val NETWORK = "network"
    }
}
