package my.github.MrxSiN.pixellauncherevolved.glance

import android.net.Uri
import android.os.Bundle

/**
 * What the module's app and the launcher agree on for the life sources that need this app (its
 * network, contacts or Bluetooth access): both sides are built from this file. Answers travel as
 * plain arrays in one [Bundle] from `ContentResolver.call`; a missing permission answers [denied].
 */
object LifeWire {
    const val AUTHORITY_SUFFIX: String = ".life"

    /** arg: a place name. Answers [NAME], [LATITUDE], [LONGITUDE]. */
    const val METHOD_PLACE: String = "place"

    /** arg: a place name; extras [FAHRENHEIT]. Answers the place and the forecast arrays below. */
    const val METHOD_WEATHER: String = "weather"

    /** Answers [NAMES], [DATES] (as Contacts stores them) and [KEYS] (lookup keys). */
    const val METHOD_BIRTHDAYS: String = "birthdays"

    /** Answers [NAMES] and [LEVELS] of connected Bluetooth devices that report a battery level. */
    const val METHOD_BLUETOOTH: String = "bluetooth"

    /** Where the phone is now, for a place being saved. Answers [LATITUDE] and [LONGITUDE]. */
    const val METHOD_HERE: String = "here"

    /**
     * Extras: the circles [LATITUDES], [LONGITUDES] and [RADII] (metres). Answers [INSIDE], one
     * per circle. With no circle it only says whether location is allowed ([GRANTED]).
     */
    const val METHOD_INSIDE: String = "inside"

    /** arg: a Home Assistant address; extras [TOKEN] and [KEYS] (entity ids). Answers [NAMES], [STATES] (with their unit) and [KINDS] (device classes). */
    const val METHOD_HOME: String = "home"

    /** Answers today's [STEPS], [METRES] and [EXERCISE] (ms) from Health Connect. */
    const val METHOD_STEPS: String = "steps"

    /** arg: "USD/MYR". Answers [VALUES], a month of daily rates, oldest first. */
    const val METHOD_RATE: String = "rate"

    /** arg: a place name. Answers [INDEX] (US air quality index), [DUST] (PM2.5) and [UV]. */
    const val METHOD_AIR: String = "air"

    const val TOKEN = "token"
    const val STATES = "states"
    const val KINDS = "kinds"
    const val STEPS = "steps"
    const val METRES = "metres"
    const val EXERCISE = "exercise"
    const val VALUES = "values"
    const val INDEX = "index"
    const val DUST = "dust"
    const val UV = "uv"
    const val LATITUDES = "latitudes"
    const val LONGITUDES = "longitudes"
    const val RADII = "radii"
    const val INSIDE = "inside"

    const val GRANTED = "granted"
    const val ERROR = "error"
    const val NAME = "name"
    const val LATITUDE = "latitude"
    const val LONGITUDE = "longitude"
    const val FAHRENHEIT = "fahrenheit"
    const val NOW = "now"
    const val CODE = "code"
    const val FEELS = "feels"
    const val WIND = "wind"
    const val HIGH = "high"
    const val LOW = "low"
    const val HOURS = "hours"
    const val CHANCES = "chances"
    const val NAMES = "names"
    const val DATES = "dates"
    const val KEYS = "keys"
    const val LEVELS = "levels"
    /** Each device's `BluetoothClass.getDeviceClass`, 0 when it has none. */
    const val CLASSES = "classes"

    fun authority(modulePackage: String): Uri = Uri.parse("content://$modulePackage$AUTHORITY_SUFFIX")

    fun denied(): Bundle = Bundle(1).apply { putBoolean(GRANTED, false) }

    fun failed(why: String): Bundle = Bundle(2).apply {
        putBoolean(GRANTED, true)
        putString(ERROR, why)
    }

    /** Null when denied, failed or not answered at all; the bundle otherwise. */
    fun ok(bundle: Bundle?): Bundle? = bundle?.takeIf { it.getBoolean(GRANTED) && it.getString(ERROR) == null }
}
