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

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceItem
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceMoment
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOption
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOptions
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceSource
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceWhen

/**
 * "Phone is warm" or "Phone is hot": at Android's MODERATE thermal status or above
 * (`PowerManager.OnThermalStatusChangedListener`), or when the battery reaches the chosen temperature.
 */
class ThermalCard : MeterSource("heat", Kind.CARD, R.string.glance_system_heat_title, R.string.glance_system_heat_description) {

    override val options = listOf(
        GlanceOption(
            ABOVE, R.string.glance_option_heat_title, GlanceOption.Type.CHOICE, R.string.glance_option_heat_40,
            listOf(
                GlanceOption.Choice("43", R.string.glance_option_heat_43),
                GlanceOption.Choice("45", R.string.glance_option_heat_45),
            ),
            R.plurals.glance_unit_celsius,
        ),
    )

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
        if (heat == SystemLogic.HEAT_NONE) return null
        return GlanceItem(
            title = host.string(if (heat == SystemLogic.HEAT_HOT) R.string.glance_system_hot else R.string.glance_system_warm),
            subtitle = tenths.takeIf { it != SystemLogic.UNKNOWN }?.let { host.string(R.string.glance_system_battery_temperature, celsius(it)) },
            icon = host.icon(R.drawable.ic_glance_thermostat),
            tapIntent = batteryTap,
            live = true,
        )
    }

    private companion object {
        const val ABOVE = "above"
        const val DEFAULT_ABOVE = 40
    }
}

/**
 * Free internal storage beside the date ("12 GB free"), when it is at or below the chosen share.
 * Read with `StatFs` on the meter's thread when the source starts and each time the screen turns on.
 */
class StorageExtra : MeterSource("storage", Kind.EXTRA, R.string.glance_system_storage_title, R.string.glance_system_storage_description) {

    override val battery: Boolean get() = false

    override val options = listOf(
        GlanceOption(
            BELOW, R.string.glance_option_storage_title, GlanceOption.Type.CHOICE, R.string.glance_option_storage_10,
            listOf(
                GlanceOption.Choice("5", R.string.glance_option_storage_5),
                GlanceOption.Choice("20", R.string.glance_option_storage_20),
                GlanceOption.Choice("100", R.string.glance_option_storage_always),
            ),
            R.plurals.glance_unit_percent_below,
        ),
    )

    @Volatile private var below = DEFAULT_BELOW
    @Volatile private var free = -1L
    @Volatile private var total = 0L
    private var screenWasOn = false

    override fun readOptions() {
        below = GlanceOptions.number(option(BELOW), DEFAULT_BELOW)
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
        if (!SystemLogic.storageShows(bytes, total, below)) return null
        return GlanceItem(
            title = host.string(R.string.glance_system_storage_free, Formatter.formatShortFileSize(host.context, bytes)),
            icon = host.icon(R.drawable.ic_glance_storage),
            tapIntent = Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private companion object {
        const val BELOW = "below"
        const val DEFAULT_BELOW = 10
    }
}

/**
 * "No internet" while the default network is connected but not validated, "Sign in to network" behind
 * a captive portal. A problem shows only after it has lasted [DEBOUNCE_MILLIS], so switching networks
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
        if (problem == SystemLogic.PROBLEM_NONE) show(problem) else if (problem != shown) host.main.postDelayed(apply, DEBOUNCE_MILLIS)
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

    private fun item(problem: Int, onWifi: Boolean) = GlanceItem(
        title = host.string(if (problem == SystemLogic.PROBLEM_SIGN_IN) R.string.glance_system_sign_in else R.string.glance_system_no_internet),
        subtitle = host.string(if (onWifi) R.string.glance_short_wifi else R.string.glance_short_mobile),
        icon = host.icon(R.drawable.ic_glance_cloud_off),
        tapIntent = Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    private companion object {
        const val DEBOUNCE_MILLIS = 5_000L
    }
}
