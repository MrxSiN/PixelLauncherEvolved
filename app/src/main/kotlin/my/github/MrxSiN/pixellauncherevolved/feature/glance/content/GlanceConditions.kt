package my.github.MrxSiN.pixellauncherevolved.feature.glance.content

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Handler
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings

import java.util.Calendar

/**
 * The state "When to show" reads ([GlanceWhen]), watched only for the conditions in use.
 *
 * Music playing comes from `AudioManager.AudioPlaybackCallback`, charging and low battery from the
 * sticky battery broadcast, the network ones from the default network callback, Battery Saver,
 * airplane mode and Do Not Disturb from their system broadcasts, and a period of the day from one
 * callback scheduled at its next start or end. Nothing polls. [update] is called on the main thread
 * whenever the stored conditions change; [onChange] runs on the main thread when a condition in use
 * may have flipped.
 */
internal class GlanceConditions(
    private val context: Context,
    private val main: Handler,
    private val onChange: () -> Unit,
) {
    /** The [GlanceWhen.stateValues] that hold now, as [GlanceWhen.bit]s. Written on the main thread only. */
    @Volatile
    var state = 0
        private set

    private var used: Set<String> = emptySet()
    private var connectivity: ConnectivityManager? = null
    private var deviceAudio: AudioManager? = null
    private var audio: AudioManager? = null
    private var watchingBattery = false
    private var watchingSystem = false
    private var watchingClock = false

    /** Main thread: sets the [GlanceWhen.bit]s in [mask] to [on]'s, and tells [onChange] when that changed anything. */
    private fun set(mask: Int, on: Int) {
        val next = (state and mask.inv()) or (on and mask)
        if (next == state) return
        state = next
        onChange()
    }

    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) =
            set(NETWORK, networkBits(capabilities))

        override fun onLost(network: Network) = set(NETWORK, OFFLINE)
    }

    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = readHeadphones()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = readHeadphones()
    }

    private fun readHeadphones() = set(HEADPHONES, if (headphonesIn(deviceAudio)) HEADPHONES else 0)

    private val playback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) =
            set(MUSIC, if (configs.any { it.audioAttributes.usage == AudioAttributes.USAGE_MEDIA }) MUSIC else 0)
    }

    private val battery = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = set(BATTERY, batteryBits(intent))
    }

    private val system = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = set(SYSTEM, systemBits(context))
    }

    private val boundary = Runnable {
        schedule()
        onChange()
    }

    private val clock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            schedule()
            onChange()
        }
    }

    /** Watches what [values] need and stops watching the rest. */
    fun update(values: Collection<String>) {
        used = values.toSet()
        val wanted = used.fold(0) { bits, value -> bits or GlanceWhen.bit(value) }

        val wantMusic = wanted and MUSIC != 0
        if (wantMusic && audio == null) {
            audio = context.getSystemService(AudioManager::class.java)?.also {
                it.registerAudioPlaybackCallback(playback, main)
                set(MUSIC, if (it.isMusicActive) MUSIC else 0)
            }
        } else if (!wantMusic && audio != null) {
            audio?.unregisterAudioPlaybackCallback(playback)
            audio = null
            set(MUSIC, 0)
        }

        val wantBattery = wanted and BATTERY != 0
        if (wantBattery && !watchingBattery) {
            watchingBattery = true
            context.registerReceiver(battery, IntentFilter(Intent.ACTION_BATTERY_CHANGED), Context.RECEIVER_NOT_EXPORTED)
                ?.let { set(BATTERY, batteryBits(it)) }
        } else if (!wantBattery && watchingBattery) {
            watchingBattery = false
            runCatching { context.unregisterReceiver(battery) }
            set(BATTERY, 0)
        }

        val wantNetwork = wanted and NETWORK != 0
        if (wantNetwork && connectivity == null) {
            // Offline until the callback says otherwise: with no network at all it never calls.
            set(NETWORK, OFFLINE)
            connectivity = context.getSystemService(ConnectivityManager::class.java)?.also { it.registerDefaultNetworkCallback(network, main) }
        } else if (!wantNetwork && connectivity != null) {
            runCatching { connectivity?.unregisterNetworkCallback(network) }
            connectivity = null
            set(NETWORK, 0)
        }

        val wantHeadphones = wanted and HEADPHONES != 0
        if (wantHeadphones && deviceAudio == null) {
            deviceAudio = context.getSystemService(AudioManager::class.java)?.also { it.registerAudioDeviceCallback(devices, main) }
            readHeadphones()
        } else if (!wantHeadphones && deviceAudio != null) {
            deviceAudio?.unregisterAudioDeviceCallback(devices)
            deviceAudio = null
            set(HEADPHONES, 0)
        }

        val wantSystem = wanted and SYSTEM != 0
        if (wantSystem && !watchingSystem) {
            watchingSystem = true
            val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED).apply {
                addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
                addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
            }
            context.registerReceiver(system, filter, Context.RECEIVER_NOT_EXPORTED)
            set(SYSTEM, systemBits(context))
        } else if (!wantSystem && watchingSystem) {
            watchingSystem = false
            runCatching { context.unregisterReceiver(system) }
            set(SYSTEM, 0)
        }

        val wantClock = used.any { !GlanceWhen.isState(it) }
        if (wantClock && !watchingClock) {
            watchingClock = true
            // Screen on as well: the scheduled callback runs on uptime, which stops while asleep.
            val filter = IntentFilter(Intent.ACTION_TIME_CHANGED).apply {
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_SCREEN_ON)
            }
            context.registerReceiver(clock, filter, Context.RECEIVER_NOT_EXPORTED)
        } else if (!wantClock && watchingClock) {
            watchingClock = false
            runCatching { context.unregisterReceiver(clock) }
        }
        schedule()
    }

    /**
     * The phone's state now, read afresh for the settings preview: conditions no source uses are not
     * watched, so their bits would read clear. A few Binder calls on the main thread, only when the
     * person opens Demo on the preview; never on a launcher path.
     */
    fun moment(): GlanceMoment {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
        val capabilities = connectivityManager?.let { manager -> manager.activeNetwork?.let { manager.getNetworkCapabilities(it) } }
        var bits = (if (capabilities != null) networkBits(capabilities) else OFFLINE) or systemBits(context)
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { bits = bits or batteryBits(it) }
        if (audioManager?.isMusicActive == true) bits = bits or MUSIC
        if (headphonesIn(audioManager)) bits = bits or HEADPHONES
        return GlanceMoment(
            minuteOfDay = minuteOfDay(),
            dayOfWeek = Calendar.getInstance().get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY,
            state = bits,
        )
    }

    /** [rule] as a whole; null is always. */
    fun holds(rule: GlanceRule?): Boolean {
        if (rule == null) return true
        if (!rule.needsClock) return rule.holds(0, state)
        val now = Calendar.getInstance()
        return rule.holds(now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE), state, now.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY)
    }

    /** One [GlanceWhen] value, for a widget stack's rule. */
    fun holds(value: String): Boolean {
        // Most sources show always, and the rest mostly on a state: neither needs the clock, which
        // costs a Calendar (several objects) per source per At a Glance update.
        if (GlanceWhen.isState(value)) return GlanceWhen.holds(value, 0, state)
        val now = Calendar.getInstance()
        return GlanceWhen.holds(
            value, now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE), state, now.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY,
        )
    }

    private fun schedule() {
        main.removeCallbacks(boundary)
        val minutes = GlanceWhen.minutesToNextBoundary(used, minuteOfDay()) ?: return
        val now = Calendar.getInstance()
        val intoMinute = now.get(Calendar.SECOND) * 1000L + now.get(Calendar.MILLISECOND)
        main.postAtTime(boundary, SystemClock.uptimeMillis() + minutes * 60_000L - intoMinute)
    }

    private fun minuteOfDay(): Int = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

    private companion object {
        val MUSIC = GlanceWhen.bit(GlanceWhen.MUSIC)
        val HEADPHONES = GlanceWhen.bit(GlanceWhen.HEADPHONES)
        val CHARGING = GlanceWhen.bit(GlanceWhen.CHARGING)
        val LOW_BATTERY = GlanceWhen.bit(GlanceWhen.LOW_BATTERY)
        val WIFI = GlanceWhen.bit(GlanceWhen.WIFI)
        val MOBILE = GlanceWhen.bit(GlanceWhen.MOBILE)
        val OFFLINE = GlanceWhen.bit(GlanceWhen.OFFLINE)
        val VPN = GlanceWhen.bit(GlanceWhen.VPN)
        val SAVER = GlanceWhen.bit(GlanceWhen.SAVER)
        val AIRPLANE = GlanceWhen.bit(GlanceWhen.AIRPLANE)
        val DND = GlanceWhen.bit(GlanceWhen.DND)

        /** What each watcher answers for. */
        val BATTERY = CHARGING or LOW_BATTERY
        val NETWORK = WIFI or MOBILE or OFFLINE or VPN
        val SYSTEM = SAVER or AIRPLANE or DND

        /** Output devices that count as headphones: wired, USB and Bluetooth listening devices. */
        val HEADPHONE_TYPES = intArrayOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
        )

        fun headphonesIn(audio: AudioManager?): Boolean =
            audio?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.any { it.type in HEADPHONE_TYPES } == true

        fun batteryBits(intent: Intent): Int =
            (if (intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0) CHARGING else 0) or
                (if (intent.getBooleanExtra(BatteryManager.EXTRA_BATTERY_LOW, false)) LOW_BATTERY else 0)

        /** A VPN's capabilities carry its underlying transports too, so Wi-Fi still reads as Wi-Fi under one. */
        fun networkBits(capabilities: NetworkCapabilities): Int =
            (if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) WIFI else 0) or
                (if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) MOBILE else 0) or
                (if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) VPN else 0) or
                (if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) 0 else OFFLINE)

        /** A few Binder calls (Battery Saver, the interruption filter); only on one of their broadcasts or [update], never per list. */
        fun systemBits(context: Context): Int {
            val saver = context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
            val airplane = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
            val filter = context.getSystemService(NotificationManager::class.java)?.currentInterruptionFilter
            val dnd = filter != null && filter != NotificationManager.INTERRUPTION_FILTER_ALL && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
            return (if (saver) SAVER else 0) or (if (airplane) AIRPLANE else 0) or (if (dnd) DND else 0)
        }
    }
}
