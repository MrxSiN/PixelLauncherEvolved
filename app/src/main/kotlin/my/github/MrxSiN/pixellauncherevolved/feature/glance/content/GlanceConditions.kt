package my.github.MrxSiN.pixellauncherevolved.feature.glance.content

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Environment
import android.os.Handler
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings

import java.time.ZoneId
import java.util.Calendar

import my.github.MrxSiN.pixellauncherevolved.core.Logger
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.CalendarBridge
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.extras.GlanceExtraLogic
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.GlanceWorker
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.more.NotificationFeed
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system.StorageExtra
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system.SystemLogic
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system.ThermalCard
import my.github.MrxSiN.pixellauncherevolved.feature.stacks.PlaceAsker
import my.github.MrxSiN.pixellauncherevolved.feature.stacks.StackPlaces
import my.github.MrxSiN.pixellauncherevolved.focus.ModeOverrides
import my.github.MrxSiN.pixellauncherevolved.settings.LauncherSettings

/**
 * The state "When to show" reads ([GlanceWhen]), watched only for the conditions in use.
 *
 * Every condition comes from a callback or a system broadcast. What has to be read (free storage, the
 * calendar, the notifications) is read on the shared [GlanceWorker]; the clock, the next alarm and the
 * next event have one callback scheduled at their next change. Nothing polls. A watcher that fails
 * leaves its conditions clear and the others working. [update] is called on the main thread whenever
 * the stored conditions change; [onChange] runs on the main thread when a condition in use may have
 * flipped.
 */
internal class GlanceConditions(
    private val context: Context,
    private val main: Handler,
    private val modulePackage: String,
    private val logger: Logger,
    private val onChange: () -> Unit,
) {
    /** The [GlanceWhen.stateValues] that hold now, as [GlanceWhen.bit]s. Written on the main thread only. */
    @Volatile
    var state = 0
        private set

    /** The saved places the phone was in at the last answer, by id; only those a rule names. */
    var inside: Set<String> = emptySet()
        private set

    private var used: Set<String> = emptySet()

    /** The bits of [used]'s states: a change to any other is not told. */
    private var wanted = 0

    private var watchingClock = false
    private var watchingModes = false
    private var watchingPlaces = false

    private val preferences by lazy { LauncherSettings.preferences(context) }
    private val places = PlaceAsker(context, modulePackage, main, logger, { inside }) {
        if (it != inside) {
            inside = it
            onChange()
        }
    }

    /** Main thread: sets the [GlanceWhen.bit]s in [mask] to [on]'s, and tells [onChange] when one in use changed. */
    private fun set(mask: Int, on: Int) {
        val next = (state and mask.inv()) or (on and mask)
        val changed = next xor state
        state = next
        if (changed and wanted != 0) onChange()
    }

    private fun attempt(work: () -> Unit): Boolean =
        runCatching(work).onFailure { logger.warn("At a Glance: a condition could not be watched", it) }.isSuccess

    /** One watcher and the bits it answers for: started when a rule first names one, stopped with the last. */
    private inner class Watch(val mask: Int, private val start: () -> Unit, private val stop: () -> Unit) {
        @Volatile
        var on = false
            private set

        fun want(bits: Int) {
            val next = bits and mask != 0
            if (next == on) return
            on = next
            if (next) {
                if (!attempt(start)) set(mask, 0)
            } else {
                attempt(stop)
                set(mask, 0)
            }
        }
    }

    private fun receiver(work: (Intent) -> Unit) = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            attempt { work(intent) }
        }
    }

    private fun listen(receiver: BroadcastReceiver, vararg actions: String): Intent? =
        context.registerReceiver(receiver, IntentFilter().apply { actions.forEach(::addAction) }, Context.RECEIVER_NOT_EXPORTED)

    private inline fun <reified T : Any> service(): T = checkNotNull(context.getSystemService(T::class.java))

    // ---- Audio -------------------------------------------------------------------------------

    private val playback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) =
            set(MUSIC, if (configs.any { it.audioAttributes.usage == AudioAttributes.USAGE_MEDIA }) MUSIC else 0)
    }

    private val music = Watch(MUSIC, {
        val audio = service<AudioManager>()
        audio.registerAudioPlaybackCallback(playback, main)
        set(MUSIC, if (audio.isMusicActive) MUSIC else 0)
    }, { service<AudioManager>().unregisterAudioPlaybackCallback(playback) })

    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = readDevices()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = readDevices()
    }

    private fun readDevices() {
        attempt { set(HEADPHONES or BLUETOOTH, deviceBits(service<AudioManager>())) }
    }

    private val outputs = Watch(HEADPHONES or BLUETOOTH, {
        service<AudioManager>().registerAudioDeviceCallback(devices, main)
        readDevices()
    }, { service<AudioManager>().unregisterAudioDeviceCallback(devices) })

    private val mode = AudioManager.OnModeChangedListener { mode -> set(CALL, callBits(mode)) }

    private val call = Watch(CALL, {
        val audio = service<AudioManager>()
        audio.addOnModeChangedListener(context.mainExecutor, mode)
        set(CALL, callBits(audio.mode))
    }, { service<AudioManager>().removeOnModeChangedListener(mode) })

    // ---- Power and heat ----------------------------------------------------------------------

    /** The battery's temperature in tenths of °C, and the thermal status, for [heatBits]. */
    private var tenths = SystemLogic.UNKNOWN
    private var thermal = PowerManager.THERMAL_STATUS_NONE

    /** The Phone temperature card's own rule and threshold. */
    private fun heatBits(): Int {
        val above = GlanceOptions.number(preferences.getString(GlanceOptions.key(ThermalCard.ID, ThermalCard.ABOVE), null), ThermalCard.DEFAULT_ABOVE)
        return GlanceWhen.bitIf(SystemLogic.heat(thermal, tenths, above) != SystemLogic.HEAT_NONE, GlanceWhen.HOT)
    }

    private fun readBattery(intent: Intent) {
        tenths = tenthsOf(intent)
        set(BATTERY or HOT, batteryBits(intent) or heatBits())
    }

    private val battery = receiver(::readBattery)

    private val power = Watch(BATTERY or HOT, {
        listen(battery, Intent.ACTION_BATTERY_CHANGED)?.let(::readBattery)
    }, {
        tenths = SystemLogic.UNKNOWN
        context.unregisterReceiver(battery)
    })

    private val heatListener = PowerManager.OnThermalStatusChangedListener { status ->
        thermal = status
        attempt { set(HOT, heatBits()) }
    }

    private val heat = Watch(HOT, {
        service<PowerManager>().addThermalStatusListener(context.mainExecutor, heatListener)
    }, {
        thermal = PowerManager.THERMAL_STATUS_NONE
        service<PowerManager>().removeThermalStatusListener(heatListener)
    })

    // ---- Network -----------------------------------------------------------------------------

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) =
            set(NETWORK, networkBits(capabilities))

        override fun onLost(network: Network) = set(NETWORK, OFFLINE)
    }

    private val network = Watch(NETWORK, {
        // Offline until the callback says otherwise: with no network at all it never calls.
        set(NETWORK, OFFLINE)
        service<ConnectivityManager>().registerDefaultNetworkCallback(networkCallback, main)
    }, { service<ConnectivityManager>().unregisterNetworkCallback(networkCallback) })

    // ---- The phone's own switches ------------------------------------------------------------

    private val system = receiver { set(SYSTEM, systemBits(wanted)) }

    /** Hears the dark theme with the configuration it came in: the broadcast may arrive before [context]'s own has changed. */
    private val theme = object : ComponentCallbacks {
        override fun onConfigurationChanged(configuration: Configuration) = set(DARK, darkBit(configuration))

        @Deprecated("Deprecated in Java")
        override fun onLowMemory() = Unit
    }

    private val switches = Watch(SYSTEM, {
        listen(
            system,
            PowerManager.ACTION_POWER_SAVE_MODE_CHANGED,
            Intent.ACTION_AIRPLANE_MODE_CHANGED,
            NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED,
            AudioManager.RINGER_MODE_CHANGED_ACTION,
        )
        context.registerComponentCallbacks(theme)
        set(SYSTEM, systemBits(wanted))
    }, {
        context.unregisterComponentCallbacks(theme)
        context.unregisterReceiver(system)
    })

    /** A Binder call for each switch in [asked]; only on one of their broadcasts or [update], never per list. Each fails alone. */
    private fun systemBits(asked: Int): Int {
        fun flag(value: String, holds: () -> Boolean) =
            if (asked and GlanceWhen.bit(value) == 0) 0 else GlanceWhen.bitIf(runCatching(holds).getOrDefault(false), value)
        return flag(GlanceWhen.SAVER) { service<PowerManager>().isPowerSaveMode } or
            flag(GlanceWhen.AIRPLANE) { Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0 } or
            flag(GlanceWhen.DND) {
                val filter = service<NotificationManager>().currentInterruptionFilter
                filter != NotificationManager.INTERRUPTION_FILTER_ALL && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
            } or
            flag(GlanceWhen.SILENT) { service<AudioManager>().ringerMode == AudioManager.RINGER_MODE_SILENT } or
            flag(GlanceWhen.VIBRATE) { service<AudioManager>().ringerMode == AudioManager.RINGER_MODE_VIBRATE } or
            darkBit(context.resources.configuration)
    }

    // ---- Torch -------------------------------------------------------------------------------

    private val lit = HashSet<String>()

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) = torchIs(cameraId, enabled)
        override fun onTorchModeUnavailable(cameraId: String) = torchIs(cameraId, false)
    }

    private fun torchIs(camera: String, on: Boolean) {
        if (on) lit += camera else lit -= camera
        set(TORCH, if (lit.isEmpty()) 0 else TORCH)
    }

    private val torch = Watch(TORCH, { service<CameraManager>().registerTorchCallback(torchCallback, main) }, {
        lit.clear()
        service<CameraManager>().unregisterTorchCallback(torchCallback)
    })

    // ---- Alarm -------------------------------------------------------------------------------

    private val alarmCheck = Runnable { attempt(::readAlarm) }

    private fun readAlarm() {
        main.removeCallbacks(alarmCheck)
        val now = System.currentTimeMillis()
        val rings = service<AlarmManager>().nextAlarmClock?.triggerTime
        set(ALARM, if (rings != null && rings - now in 0..ALARM_WITHIN_MS) ALARM else 0)
        if (rings == null) return
        val next = if (now < rings - ALARM_WITHIN_MS) rings - ALARM_WITHIN_MS else rings
        if (next > now) main.postAtTime(alarmCheck, SystemClock.uptimeMillis() + (next - now))
    }

    private val alarmChanged = receiver { readAlarm() }

    private val alarm = Watch(ALARM, {
        // Screen on as well: the scheduled callback runs on uptime, which stops while asleep.
        listen(alarmChanged, AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_SCREEN_ON)
        readAlarm()
    }, {
        main.removeCallbacks(alarmCheck)
        context.unregisterReceiver(alarmChanged)
    })

    // ---- What is read on the worker ----------------------------------------------------------

    /** A watcher that reads on the worker: [read] runs there once at the start, and again each time [again] asks. */
    private inner class Reader(mask: Int, private val read: (Reader) -> Unit, start: (Reader) -> Unit, stop: () -> Unit) {
        @Volatile
        private var worker: Handler? = null
        private val run = Runnable { attempt { read(this) } }

        val watch = Watch(mask, {
            worker = GlanceWorker.acquire()
            start(this)
            again()
        }, {
            worker?.removeCallbacks(run)
            worker = null
            GlanceWorker.release(this)
            stop()
        })

        /** Reads after [delay]; asked again before that, it still reads once, at the earlier time. */
        fun again(delay: Long = 0L) {
            val handler = worker ?: return
            if (delay == 0L) handler.removeCallbacks(run)
            if (!handler.hasCallbacks(run)) handler.postDelayed(run, delay)
        }

        /** Back on the main thread with what was read; dropped when the watcher has stopped meanwhile. */
        fun found(bits: Int, then: () -> Unit = {}) {
            main.post {
                if (!watch.on) return@post
                set(watch.mask, bits)
                then()
            }
        }
    }

    private var storageReceiver: BroadcastReceiver? = null

    /** The Free storage extra's threshold and cadence: read at the start and as the screen comes on. */
    private val storage = Reader(LOW_STORAGE, { reader ->
        val stored = preferences.getString(GlanceOptions.key(StorageExtra.ID, StorageExtra.BELOW), null)
        // "Always" is a choice for the extra, not a threshold.
        val below = GlanceOptions.number(stored, StorageExtra.DEFAULT_BELOW).takeIf { it < 100 } ?: StorageExtra.DEFAULT_BELOW
        val stat = StatFs(Environment.getDataDirectory().path)
        reader.found(if (SystemLogic.storageShows(stat.availableBytes, stat.totalBytes, below)) LOW_STORAGE else 0)
    }, { reader ->
        storageReceiver = receiver { reader.again() }.also { listen(it, Intent.ACTION_SCREEN_ON) }
    }, { storageReceiver?.let(context::unregisterReceiver) })

    private var eventReceiver: BroadcastReceiver? = null
    private var eventCheck: Runnable? = null

    /**
     * Today's and tomorrow's events through this module's app ([CalendarBridge]), read as the calendar
     * cards read them (screen on, unlock, a time change) and when the answer next changes.
     */
    private val event = Reader(EVENT, { reader ->
        val events = CalendarBridge.read(context.contentResolver, modulePackage, logger)
        val now = System.currentTimeMillis()
        val begins = events?.begins ?: LongArray(0)
        val ends = events?.ends ?: LongArray(0)
        val next = GlanceWhen.nextEventChange(begins, ends, now, GlanceExtraLogic.nextMidnight(now, ZoneId.systemDefault()))
        reader.found(if (GlanceWhen.eventHolds(begins, ends, now)) EVENT else 0) {
            eventCheck?.let(main::removeCallbacks)
            val check = Runnable { reader.again() }
            eventCheck = check
            main.postAtTime(check, SystemClock.uptimeMillis() + (next - now))
        }
    }, { reader ->
        eventReceiver = receiver { reader.again(EVENT_DEBOUNCE_MS) }.also {
            listen(it, Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)
        }
    }, {
        eventCheck?.let(main::removeCallbacks)
        eventReceiver?.let(context::unregisterReceiver)
    })

    private var notificationListener: (() -> Unit)? = null

    /** From the launcher's own listener ([NotificationFeed]), bound only while notification dots are on. */
    private val notifications = Reader(NOTIFICATIONS, { reader ->
        var bits = 0
        for (posted in NotificationFeed.active().orEmpty()) {
            val notification = posted.notification
            val extras = notification.extras
            val progress = extras != null &&
                (extras.getInt(Notification.EXTRA_PROGRESS_MAX) > 0 || extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
            bits = bits or GlanceWhen.notificationBits(
                posted.packageName == context.packageName, posted.isClearable, posted.isOngoing, notification.category, progress,
            )
        }
        reader.found(bits)
    }, { reader ->
        // A download posts many times a second: one read takes a burst of them.
        val changed: () -> Unit = { reader.again(NOTIFICATION_GATHER_MS) }
        notificationListener = changed
        NotificationFeed.register(changed)
    }, { notificationListener?.let(NotificationFeed::unregister) })

    private val watches = listOf(
        music, outputs, call, power, heat, network, switches, torch, alarm, storage.watch, event.watch, notifications.watch,
    )

    // ---- Clock, Modes and places -------------------------------------------------------------

    private val boundary = Runnable {
        schedule()
        onChange()
    }

    private val clock = receiver {
        schedule()
        onChange()
    }

    private val modesChanged: () -> Unit = { main.post { onChange() } }

    private val screen = receiver { places.ask(force = false) }

    /** Watches what [values] need and stops watching the rest. */
    fun update(values: Collection<String>) {
        used = values.toSet()
        val before = wanted
        wanted = used.fold(0) { bits, value -> bits or GlanceWhen.bit(value) }
        for (watch in watches) watch.want(wanted)
        // Its watcher was on already, reading only what was wanted then.
        if (before and SYSTEM != 0 && wanted and SYSTEM and before.inv() != 0) set(SYSTEM, systemBits(wanted))

        val wantClock = used.any(GlanceWhen::needsClock)
        if (wantClock && !watchingClock) {
            watchingClock = true
            // Screen on as well: the scheduled callback runs on uptime, which stops while asleep.
            attempt { listen(clock, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_SCREEN_ON) }
        } else if (!wantClock && watchingClock) {
            watchingClock = false
            attempt { context.unregisterReceiver(clock) }
        }
        schedule()

        val wantModes = used.any { it.startsWith(GlanceWhen.MODE_PREFIX) }
        if (wantModes != watchingModes) {
            watchingModes = wantModes
            if (wantModes) ModeOverrides.onActiveChanged.add(modesChanged) else ModeOverrides.onActiveChanged.remove(modesChanged)
        }

        attempt { updatePlaces() }
    }

    private fun updatePlaces() {
        val named = if (used.none { it.startsWith(GlanceWhen.PLACE_PREFIX) }) emptyList() else {
            StackPlaces.parse(preferences.getString(StackPlaces.KEY, null)).filter { GlanceWhen.PLACE_PREFIX + it.id in used }
        }
        if (named.isNotEmpty() != watchingPlaces) {
            watchingPlaces = named.isNotEmpty()
            if (watchingPlaces) listen(screen, Intent.ACTION_SCREEN_ON) else context.unregisterReceiver(screen)
        }
        places.watch(named)
    }

    /** Home is back, or the screen came on: asks where the phone is, at most every few minutes. */
    fun homeBack() {
        attempt { places.ask(force = false) }
    }

    /**
     * The phone's state now, for the settings preview: conditions no source uses are not watched, so
     * their bits would read clear. A few Binder calls on the main thread, only when the person opens
     * Demo on the preview or asks for "right now"; never on a launcher path. What needs a worker or a
     * callback (torch, storage, calendar, notifications) is as last known.
     */
    fun moment(): GlanceMoment {
        var bits = state and (TORCH or LOW_STORAGE or EVENT or NOTIFICATIONS)
        fun read(work: () -> Int) = attempt { bits = bits or work() }
        read {
            val manager = service<ConnectivityManager>()
            manager.activeNetwork?.let(manager::getNetworkCapabilities)?.let(::networkBits) ?: OFFLINE
        }
        read { systemBits(SYSTEM) }
        read {
            val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            tenths = battery?.let(::tenthsOf) ?: SystemLogic.UNKNOWN
            thermal = service<PowerManager>().currentThermalStatus
            (battery?.let(::batteryBits) ?: 0) or heatBits()
        }
        read {
            val audio = service<AudioManager>()
            (if (audio.isMusicActive) MUSIC else 0) or deviceBits(audio) or callBits(audio.mode)
        }
        read {
            val rings = service<AlarmManager>().nextAlarmClock?.triggerTime
            if (rings != null && rings - System.currentTimeMillis() in 0..ALARM_WITHIN_MS) ALARM else 0
        }
        return GlanceMoment(
            minuteOfDay = minuteOfDay(),
            dayOfWeek = Calendar.getInstance().get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY,
            state = bits,
        )
    }

    /** The minute of the day and the day of the week, packed for [holds]: a Calendar (several objects) read once for many rules. */
    fun clock(): Int = Calendar.getInstance().let {
        (it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE)) or (it.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY shl CLOCK_DAY)
    }

    /** [rule] as a whole at [clock], which only counts when the rule [GlanceRule.needsClock]. */
    fun holds(rule: GlanceRule, clock: Int): Boolean =
        rule.holds(clock and (1 shl CLOCK_DAY) - 1, state, clock shr CLOCK_DAY, ModeOverrides.activeModes, inside)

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
        val BLUETOOTH = GlanceWhen.bit(GlanceWhen.BLUETOOTH)
        val CALL = GlanceWhen.bit(GlanceWhen.CALL)
        val HOT = GlanceWhen.bit(GlanceWhen.HOT)
        val OFFLINE = GlanceWhen.bit(GlanceWhen.OFFLINE)
        val DARK = GlanceWhen.bit(GlanceWhen.DARK)
        val TORCH = GlanceWhen.bit(GlanceWhen.TORCH)
        val ALARM = GlanceWhen.bit(GlanceWhen.ALARM)
        val LOW_STORAGE = GlanceWhen.bit(GlanceWhen.LOW_STORAGE)
        val EVENT = GlanceWhen.bit(GlanceWhen.EVENT)

        /** What each watcher answers for. */
        fun bitsOf(vararg values: String) = values.fold(0) { bits, value -> bits or GlanceWhen.bit(value) }

        val BATTERY = bitsOf(
            GlanceWhen.CHARGING, GlanceWhen.UNPLUGGED, GlanceWhen.FULL, GlanceWhen.WIRELESS, GlanceWhen.HALF_BATTERY, GlanceWhen.LOW_BATTERY,
        )
        val NETWORK = bitsOf(
            GlanceWhen.WIFI, GlanceWhen.MOBILE, GlanceWhen.OFFLINE, GlanceWhen.VPN, GlanceWhen.SIGN_IN, GlanceWhen.ROAMING,
        )
        val SYSTEM = bitsOf(
            GlanceWhen.SAVER, GlanceWhen.AIRPLANE, GlanceWhen.DND, GlanceWhen.SILENT, GlanceWhen.VIBRATE, GlanceWhen.DARK,
        )
        val NOTIFICATIONS = bitsOf(GlanceWhen.NOTIFICATION, GlanceWhen.NAVIGATION, GlanceWhen.TIMER, GlanceWhen.PROGRESS)

        const val CLOCK_DAY = 11
        const val ALARM_WITHIN_MS = 12 * 60 * 60 * 1000L
        const val EVENT_DEBOUNCE_MS = 250L
        const val NOTIFICATION_GATHER_MS = 500L

        /** Output devices that count as headphones: wired, USB and Bluetooth listening devices. */
        val HEADPHONE_TYPES = intArrayOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
        )

        /** Bluetooth audio outputs, speakers and cars included. Not SCO, which a watch offers for calls. */
        val BLUETOOTH_TYPES = intArrayOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_HEARING_AID,
        )

        fun darkBit(configuration: Configuration): Int =
            if (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) DARK else 0

        fun deviceBits(audio: AudioManager): Int {
            val types = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            return GlanceWhen.bitIf(types.any { it.type in HEADPHONE_TYPES }, GlanceWhen.HEADPHONES) or
                GlanceWhen.bitIf(types.any { it.type in BLUETOOTH_TYPES }, GlanceWhen.BLUETOOTH)
        }

        fun callBits(mode: Int): Int =
            if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION) CALL else 0

        fun batteryBits(intent: Intent): Int {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            return GlanceWhen.batteryBits(
                plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0),
                full = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_FULL,
                percent = if (level < 0 || scale <= 0) -1 else (level * 100L / scale).toInt(),
                low = intent.getBooleanExtra(BatteryManager.EXTRA_BATTERY_LOW, false),
            )
        }

        fun tenthsOf(intent: Intent): Int =
            if (intent.hasExtra(BatteryManager.EXTRA_TEMPERATURE)) intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) else SystemLogic.UNKNOWN

        /** A VPN's capabilities carry its underlying transports too, so Wi-Fi still reads as Wi-Fi under one. */
        fun networkBits(capabilities: NetworkCapabilities): Int {
            val mobile = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
            return GlanceWhen.bitIf(capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI), GlanceWhen.WIFI) or
                GlanceWhen.bitIf(mobile, GlanceWhen.MOBILE) or
                GlanceWhen.bitIf(capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN), GlanceWhen.VPN) or
                GlanceWhen.bitIf(!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED), GlanceWhen.OFFLINE) or
                GlanceWhen.bitIf(capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL), GlanceWhen.SIGN_IN) or
                GlanceWhen.bitIf(mobile && !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING), GlanceWhen.ROAMING)
        }
    }
}
