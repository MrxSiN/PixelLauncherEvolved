package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system

import android.os.PowerManager

/** The Android-free rules behind the system sources; tested without a launcher. */
internal object SystemLogic {

    /** Not known: no reading yet, or the device does not report it. */
    const val UNKNOWN = Int.MIN_VALUE

    /**
     * Power into the battery in milliwatts, from `BATTERY_PROPERTY_CURRENT_AVERAGE` (µA) and the
     * broadcast's voltage (mV); [UNKNOWN] when either is missing. Devices disagree on the current's
     * sign, so only its size is used: callers ask only while the battery says it is charging.
     */
    fun milliwatts(microamps: Int, millivolts: Int): Int {
        if (microamps == UNKNOWN || microamps == 0 || millivolts <= 0) return UNKNOWN
        return (Math.abs(microamps.toLong()) * millivolts / 1_000_000L).toInt()
    }

    /**
     * What the charger can supply, in milliwatts: the broadcast's maximum charging current (µA) times
     * its maximum charging voltage (µV); [UNKNOWN] when either is missing. A ceiling the charger and
     * phone agreed on, not what flows now.
     */
    fun chargerMilliwatts(maxMicroamps: Int, maxMicrovolts: Int): Int {
        if (maxMicroamps <= 0 || maxMicrovolts <= 0) return UNKNOWN
        return (maxMicroamps.toLong() * maxMicrovolts / 1_000_000_000L).toInt()
    }

    /** Milliamps from microamps, without the sign ([milliwatts]); [UNKNOWN] passes through. */
    fun milliamps(microamps: Int): Int = if (microamps == UNKNOWN || microamps == 0) UNKNOWN else Math.abs(microamps / 1000)

    /** What a plugged-in phone is doing, as the Charging card says it. */
    enum class Charge {
        CHARGING,

        /** Pixel's Extreme charging is on. */
        EXTREME,

        /** Charging past the limit, which Pixel lets a limited battery do now and then to keep its reading of the capacity right. */
        RECALIBRATING,
        FULL,

        /** At the 80% limit, where it stops on purpose. */
        AT_LIMIT,

        /** Held by Adaptive Charging, which finishes later, in time for the alarm. */
        ADAPTIVE,

        /** Held to protect the battery with no limit set (Battery Defender), or below the limit. */
        HELD,
        NOT_CHARGING,
    }

    /**
     * The level Pixel's battery protection holds at: the limit, Battery Defender and Adaptive Charging's
     * wait. SystemUI compares with this same 80 (`BatteryControllerImplGoogle.isBatteryDefenderMode`).
     */
    const val LIMIT = 80

    /** The health HAL's `BatteryChargingState`, in the battery broadcast's `android.os.extra.CHARGING_STATUS`. */
    const val STATE_LONG_LIFE = 4
    const val STATE_ADAPTIVE = 5

    /**
     * The state of a plugged-in phone, by the rules PixelLockScreenEvolved's `ChargeState` follows. Long life
     * is told all the way up with the limit on (MEASURED there, a Pixel 11 Pro charging at 48%), so it means
     * held only once charging has stopped or the limit is reached.
     */
    fun charge(charging: Boolean, full: Boolean, level: Int, chargingState: Int, limitOn: Boolean, extreme: Boolean): Charge {
        val longLife = chargingState == STATE_LONG_LIFE
        val adaptive = chargingState == STATE_ADAPTIVE
        return when {
            full -> Charge.FULL
            charging && level > LIMIT && !adaptive && (limitOn || longLife) -> Charge.RECALIBRATING
            adaptive && (!charging || level == LIMIT) -> Charge.ADAPTIVE
            longLife && (!charging || level == LIMIT) -> if (limitOn && level >= LIMIT) Charge.AT_LIMIT else Charge.HELD
            !charging -> Charge.NOT_CHARGING
            extreme -> Charge.EXTREME
            else -> Charge.CHARGING
        }
    }

    /** Whether charging ends at [LIMIT] rather than full, so its estimate is not one of a full battery. */
    fun endsAtLimit(level: Int, limitOn: Boolean): Boolean = limitOn && level < LIMIT

    const val PROBLEM_NONE = 0
    const val PROBLEM_NO_INTERNET = 1
    const val PROBLEM_SIGN_IN = 2

    /** What the connectivity card says about the default network; no network at all is not a problem it reports. */
    fun problem(hasNetwork: Boolean, validated: Boolean, captivePortal: Boolean): Int = when {
        !hasNetwork -> PROBLEM_NONE
        captivePortal -> PROBLEM_SIGN_IN
        !validated -> PROBLEM_NO_INTERNET
        else -> PROBLEM_NONE
    }

    const val HEAT_NONE = 0
    const val HEAT_WARM = 1
    const val HEAT_HOT = 2

    /**
     * How warm the phone reads: hot at a `PowerManager` thermal status of SEVERE or above, warm at
     * MODERATE or at a battery temperature ([tenths] of °C) at or above [threshold] °C.
     */
    fun heat(thermalStatus: Int, tenths: Int, threshold: Int): Int = when {
        thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE -> HEAT_HOT
        thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE -> HEAT_WARM
        tenths != UNKNOWN && tenths >= threshold * 10 -> HEAT_WARM
        else -> HEAT_NONE
    }

    /** Whether free storage shows: at or below [belowPercent] of [total]; 100 is always. */
    fun storageShows(free: Long, total: Long, belowPercent: Int): Boolean =
        total > 0 && free >= 0 && (belowPercent >= 100 || free * 100 <= total * belowPercent)
}
