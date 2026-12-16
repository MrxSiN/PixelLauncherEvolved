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
