package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.BatteryManager
import android.os.Handler
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings

import java.util.concurrent.CopyOnWriteArrayList

import my.github.MrxSiN.pixellauncherevolved.core.Logger
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.GlanceWorker

/**
 * What the system sources share, so turning several on costs one of each: the background thread
 * ([GlanceWorker], shared with the life sources),
 * one screen on/off receiver, and, for the battery users, one `ACTION_BATTERY_CHANGED` receiver and one
 * observer of Extreme charging's setting, which changes with no battery broadcast.
 *
 * While the phone is plugged in and the screen is on, every [SAMPLE_MILLIS] the thread reads
 * `BATTERY_PROPERTY_CURRENT_AVERAGE` (`CURRENT_NOW` where the device has no average) and `computeChargeTimeRemaining` (Binder calls, so never on the
 * main thread). With the screen off or unplugged nothing runs between broadcasts.
 *
 * Every field is written on the thread and read anywhere; users hear of each change on the thread
 * ([User.onMeter]) and decide themselves whether what they show changed. Counted users: the thread's
 * use and the receivers live from the first [acquire] to the last [release].
 */
internal object SystemMeter {

    interface User {
        /** Whether this user reads the battery; storage, for one, only wants the screen. */
        val battery: Boolean

        /** On the meter's thread, after any reading changed, and once after [acquire]. */
        fun onMeter()
    }

    @Volatile var level = -1; private set
    @Volatile var plugged = 0; private set
    @Volatile var status = BatteryManager.BATTERY_STATUS_UNKNOWN; private set
    @Volatile var millivolts = SystemLogic.UNKNOWN; private set
    /** Tenths of °C. */
    @Volatile var tenths = SystemLogic.UNKNOWN; private set
    /** Signed as the device reports it; see [SystemLogic.milliwatts]. */
    @Volatile var microamps = SystemLogic.UNKNOWN; private set
    /**
     * The most power into the battery seen since plugging in (or since this began to watch), in
     * milliwatts. Seen, so only while the screen was on.
     */
    @Volatile var peakMilliwatts = SystemLogic.UNKNOWN; private set
    /** The charger's agreed maximum current (µA) and voltage (µV), from the broadcast; 0 when it gives none. */
    @Volatile var maxMicroamps = 0; private set
    @Volatile var maxMicrovolts = 0; private set
    /** The health HAL's charging state ([SystemLogic.STATE_LONG_LIFE] and [SystemLogic.STATE_ADAPTIVE] matter here). */
    @Volatile var chargingState = SystemLogic.UNKNOWN; private set
    /** Whether Settings' Charging optimization is set to Limit to 80%. */
    @Volatile var limitOn = false; private set
    /** Whether Pixel's Extreme charging (Pixel 11 Pro) is on. */
    @Volatile var extreme = false; private set
    /** Android's estimate of when charging ends, wall-clock ms; 0 when it has none. */
    @Volatile var fullAt = 0L; private set
    /** The plug-in this process saw: its level and elapsed-realtime start; -1 when it was plugged before it watched. */
    @Volatile var sessionLevel = -1; private set
    @Volatile var sessionStart = 0L; private set
    @Volatile var screenOn = false; private set

    val charging: Boolean get() = plugged != 0 && status == BatteryManager.BATTERY_STATUS_CHARGING

    /** Written on the main thread, walked on the meter's. */
    private val users = CopyOnWriteArrayList<User>()
    private var context: Context? = null
    private var logger: Logger? = null
    private var worker: Handler? = null
    private var watchingBattery = false
    private var watchingScreen = false

    private val sample = object : Runnable {
        override fun run() {
            val handler = worker ?: return
            handler.removeCallbacks(this)
            if (plugged == 0 || !screenOn) {
                if (microamps != SystemLogic.UNKNOWN || fullAt != 0L) {
                    microamps = SystemLogic.UNKNOWN
                    fullAt = 0L
                    notifyUsers()
                }
                return
            }
            val manager = context?.getSystemService(BatteryManager::class.java)
            // The average is steadier than the instant reading, which swings by half an amp between samples.
            val current = runCatching {
                manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE)?.takeIf { it != Int.MIN_VALUE && it != 0 }
                    ?: manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            }.onFailure { logger?.warn("Battery current could not be read", it) }.getOrNull()
            val remaining = runCatching { manager?.computeChargeTimeRemaining() }.getOrNull() ?: -1L
            val now = current?.takeIf { it != Int.MIN_VALUE } ?: SystemLogic.UNKNOWN
            // Rounded to the minute so the shown "full by" time does not wobble every sample.
            val full = if (remaining > 0) (System.currentTimeMillis() + remaining) / 60_000L * 60_000L else 0L
            // Just after plugging in, the average still holds what the phone was using, with its sign unknown.
            val settled = SystemClock.elapsedRealtime() - sessionStart >= SETTLE_MILLIS
            // UNKNOWN is the smallest Int, so it never beats a reading.
            val peak = if (charging && settled) maxOf(peakMilliwatts, SystemLogic.milliwatts(now, millivolts)) else peakMilliwatts
            if (now != microamps || full != fullAt || peak != peakMilliwatts) {
                microamps = now
                peakMilliwatts = peak
                fullAt = full
                notifyUsers()
            }
            handler.postAtTime(this, SystemClock.uptimeMillis() + SAMPLE_MILLIS)
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = readBattery(intent)
    }

    private var extremeObserver: ContentObserver? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenOn = intent.action == Intent.ACTION_SCREEN_ON
            notifyUsers()
            if (watchingBattery) sample.run()
        }
    }

    /** Main thread. */
    fun acquire(context: Context, logger: Logger, user: User) {
        if (user in users) return
        users += user
        if (worker == null) {
            this.context = context
            this.logger = logger
            // The At a Glance worker, shared with the life sources, rather than a thread of its own.
            worker = GlanceWorker.acquire()
        }
        val handler = worker!!
        if (!watchingScreen) {
            watchingScreen = true
            val filter = IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) }
            context.registerReceiver(screenReceiver, filter, null, handler, Context.RECEIVER_NOT_EXPORTED)
            handler.post { screenOn = context.getSystemService(PowerManager::class.java)?.isInteractive == true }
        }
        if (user.battery && !watchingBattery) {
            watchingBattery = true
            // The sticky broadcast is delivered to the receiver on the thread straight away.
            context.registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), null, handler, Context.RECEIVER_NOT_EXPORTED)
            val observer = object : ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) {
                    val now = readExtreme(context)
                    if (now == extreme) return
                    extreme = now
                    notifyUsers()
                }
            }
            extremeObserver = observer
            context.contentResolver.registerContentObserver(Settings.Global.getUriFor(EXTREME_CHARGING), false, observer)
        }
        handler.post { if (user in users) user.onMeter() }
    }

    /** Main thread. */
    fun release(user: User) {
        if (!users.remove(user)) return
        val context = context ?: return
        if (watchingBattery && users.none { it.battery }) {
            watchingBattery = false
            runCatching { context.unregisterReceiver(batteryReceiver) }
            extremeObserver?.let(context.contentResolver::unregisterContentObserver)
            extremeObserver = null
            worker?.post { forgetBattery() }
        }
        if (users.isNotEmpty()) return
        runCatching { context.unregisterReceiver(screenReceiver) }
        watchingScreen = false
        worker?.removeCallbacks(sample)
        worker = null
        GlanceWorker.release(this)
        forgetBattery()
        this.context = null
        this.logger = null
    }

    private fun forgetBattery() {
        level = -1
        plugged = 0
        status = BatteryManager.BATTERY_STATUS_UNKNOWN
        millivolts = SystemLogic.UNKNOWN
        tenths = SystemLogic.UNKNOWN
        maxMicroamps = 0
        maxMicrovolts = 0
        chargingState = SystemLogic.UNKNOWN
        limitOn = false
        extreme = false
        microamps = SystemLogic.UNKNOWN
        peakMilliwatts = SystemLogic.UNKNOWN
        fullAt = 0L
        sessionLevel = -1
        sessionStart = 0L
    }

    /** On the thread. */
    private fun readBattery(intent: Intent) {
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val raw = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val nowLevel = if (raw < 0 || scale <= 0) -1 else (raw * 100L / scale).toInt().coerceIn(0, 100)
        val nowPlugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val nowStatus = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val nowVolts = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1).takeIf { it > 0 } ?: SystemLogic.UNKNOWN
        val nowTenths = if (intent.hasExtra(BatteryManager.EXTRA_TEMPERATURE)) intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) else SystemLogic.UNKNOWN
        val nowMaxAmps = intent.getIntExtra(EXTRA_MAX_CHARGING_CURRENT, 0)
        val nowMaxVolts = intent.getIntExtra(EXTRA_MAX_CHARGING_VOLTAGE, 0)
        val nowState = intent.getIntExtra(EXTRA_CHARGING_STATUS, SystemLogic.UNKNOWN)
        val context = context
        // Changing the limit changes the charging state too, so the broadcast follows it.
        val nowLimit = context != null && readLimit(context)
        val nowExtreme = context != null && readExtreme(context)
        val first = level < 0
        if (nowPlugged == 0) peakMilliwatts = SystemLogic.UNKNOWN
        if (nowPlugged != 0 && plugged == 0 && !first) {
            sessionLevel = nowLevel
            sessionStart = SystemClock.elapsedRealtime()
        } else if (nowPlugged == 0) {
            sessionLevel = -1
        }
        val changed = nowLevel != level || nowPlugged != plugged || nowStatus != status || nowVolts != millivolts || nowTenths != tenths ||
            nowMaxAmps != maxMicroamps || nowMaxVolts != maxMicrovolts ||
            nowState != chargingState || nowLimit != limitOn || nowExtreme != extreme
        level = nowLevel
        plugged = nowPlugged
        status = nowStatus
        millivolts = nowVolts
        tenths = nowTenths
        maxMicroamps = nowMaxAmps
        maxMicrovolts = nowMaxVolts
        chargingState = nowState
        limitOn = nowLimit
        extreme = nowExtreme
        if (changed) notifyUsers()
        sample.run()
    }

    /** On the thread. */
    private fun notifyUsers() {
        for (user in users) runCatching { user.onMeter() }.onFailure { logger?.warn("A system At a Glance source failed", it) }
    }

    private fun readLimit(context: Context): Boolean =
        runCatching { Settings.Secure.getInt(context.contentResolver, CHARGE_OPTIMIZATION, 0) == LIMIT_TO_80 }.getOrDefault(false)

    private fun readExtreme(context: Context): Boolean =
        runCatching { Settings.Global.getInt(context.contentResolver, EXTREME_CHARGING, 0) == 1 }.getOrDefault(false)

    /** Pixel's Charging optimization and its Limit to 80% value, as SystemUI's `PowerUtils.isChargeLimitEnabledForUser` reads them. */
    private const val CHARGE_OPTIMIZATION = "charge_optimization_mode"
    private const val LIMIT_TO_80 = 1

    /** Where SystemUI's `BatteryChargingRepository` keeps Extreme charging; cleared as the phone is unplugged. Only ever read here. */
    private const val EXTREME_CHARGING = "bodega_enabled"

    /** `BatteryManager.EXTRA_CHARGING_STATUS`, hidden from the SDK. */
    private const val EXTRA_CHARGING_STATUS = "android.os.extra.CHARGING_STATUS"

    private const val SAMPLE_MILLIS = 5_000L

    /** How long after plugging in the average current is left out of the peak. */
    private const val SETTLE_MILLIS = 20_000L

    /**
     * `BatteryManager.EXTRA_MAX_CHARGING_CURRENT` / `_VOLTAGE` (µA, µV): framework keys of the
     * battery broadcast since Android 6, hidden from the SDK, so named here.
     */
    private const val EXTRA_MAX_CHARGING_CURRENT = "max_charging_current"
    private const val EXTRA_MAX_CHARGING_VOLTAGE = "max_charging_voltage"
}
