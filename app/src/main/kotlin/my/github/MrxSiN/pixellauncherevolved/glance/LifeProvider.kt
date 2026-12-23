package my.github.MrxSiN.pixellauncherevolved.glance

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.SystemClock
import android.provider.ContactsContract
import android.util.Log

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

import org.json.JSONObject

import my.github.MrxSiN.pixellauncherevolved.core.AndroidLogger
import my.github.MrxSiN.pixellauncherevolved.focus.FocusProvider

/**
 * Answers the launcher's life sources that need something only this app holds: the network
 * (weather and places, from Open-Meteo, which needs no key), the Contacts permission (birthdays), the
 * Nearby devices permission (Bluetooth battery) and Location allowed all the time (which of a person's
 * saved places the phone is in, for widget stacks). Exported, so only the launcher is answered.
 * Runs on the Binder thread the launcher's call arrives on, which the launcher makes off its main
 * thread; every network call has a timeout and is never retried here.
 */
class LifeProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (callingPackage != FocusProvider.LAUNCHER_PACKAGE) return null
        val context = context ?: return null
        return runCatching {
            when (method) {
                LifeWire.METHOD_PLACE -> place(arg)
                LifeWire.METHOD_WEATHER -> weather(arg, extras?.getBoolean(LifeWire.FAHRENHEIT) == true)
                LifeWire.METHOD_BIRTHDAYS -> if (granted(context, Manifest.permission.READ_CONTACTS)) birthdays(context) else LifeWire.denied()
                LifeWire.METHOD_BLUETOOTH -> if (granted(context, Manifest.permission.BLUETOOTH_CONNECT)) bluetooth(context) else LifeWire.denied()
                LifeWire.METHOD_HERE -> if (locationAllowed(context)) here(context) else LifeWire.denied()
                LifeWire.METHOD_INSIDE -> if (locationAllowed(context)) inside(context, extras) else LifeWire.denied()
                else -> null
            }
        }.getOrElse {
            Log.w(AndroidLogger.TAG, "At a Glance $method failed", it)
            LifeWire.failed(it.toString())
        }
    }

    private fun granted(context: Context, permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /** Precise and in the background: the launcher's ask finds this app behind it. */
    private fun locationAllowed(context: Context) =
        granted(context, Manifest.permission.ACCESS_FINE_LOCATION) && granted(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    private fun here(context: Context): Bundle {
        val here = locate(context) ?: return LifeWire.failed("no location")
        return Bundle().apply {
            putBoolean(LifeWire.GRANTED, true)
            putDouble(LifeWire.LATITUDE, here.latitude)
            putDouble(LifeWire.LONGITUDE, here.longitude)
        }
    }

    /** Which of the circles asked about hold the phone. The phone's position does not leave this process. */
    private fun inside(context: Context, extras: Bundle?): Bundle {
        val latitudes = extras?.getDoubleArray(LifeWire.LATITUDES) ?: DoubleArray(0)
        val longitudes = extras?.getDoubleArray(LifeWire.LONGITUDES) ?: DoubleArray(0)
        val radii = extras?.getIntArray(LifeWire.RADII) ?: IntArray(0)
        val count = minOf(latitudes.size, longitudes.size, radii.size)
        val answer = Bundle().apply { putBoolean(LifeWire.GRANTED, true) }
        if (count == 0) return answer.apply { putBooleanArray(LifeWire.INSIDE, BooleanArray(0)) }
        val here = locate(context) ?: return LifeWire.failed("no location")
        val distance = FloatArray(1)
        answer.putBooleanArray(
            LifeWire.INSIDE,
            BooleanArray(count) {
                Location.distanceBetween(here.latitude, here.longitude, latitudes[it], longitudes[it], distance)
                distance[0] <= radii[it]
            },
        )
        return answer
    }

    /** The last known position when it is recent, else one fresh reading, waited for at most [LOCATE_MS]. */
    @SuppressLint("MissingPermission")
    private fun locate(context: Context): Location? {
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .firstOrNull { manager.hasProvider(it) && manager.isProviderEnabled(it) } ?: return null
        manager.getLastKnownLocation(provider)
            ?.takeIf { SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos < FRESH_NANOS }
            ?.let { return it }
        val latch = CountDownLatch(1)
        var found: Location? = null
        val cancel = CancellationSignal()
        manager.getCurrentLocation(provider, cancel, Executor { it.run() }) {
            found = it
            latch.countDown()
        }
        if (!latch.await(LOCATE_MS, TimeUnit.MILLISECONDS)) cancel.cancel()
        return found
    }

    /** The first place Open-Meteo's geocoder finds for [name]. */
    private fun place(name: String?): Bundle {
        val query = name?.trim()?.takeIf { it.isNotEmpty() } ?: return LifeWire.failed("no place")
        val json = get("https://geocoding-api.open-meteo.com/v1/search?count=1&format=json&name=" + URLEncoder.encode(query, "UTF-8"))
        val first = json.optJSONArray("results")?.optJSONObject(0) ?: return LifeWire.failed("not found")
        return Bundle().apply {
            putBoolean(LifeWire.GRANTED, true)
            putString(LifeWire.NAME, first.optString("name", query))
            putDouble(LifeWire.LATITUDE, first.getDouble("latitude"))
            putDouble(LifeWire.LONGITUDE, first.getDouble("longitude"))
        }
    }

    /** Now, today's high and low, and the next two days' hourly chance of rain, for [name]. */
    private fun weather(name: String?, fahrenheit: Boolean): Bundle {
        val found = place(name)
        LifeWire.ok(found) ?: return found
        val lat = found.getDouble(LifeWire.LATITUDE)
        val lon = found.getDouble(LifeWire.LONGITUDE)
        val json = get(
            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&timezone=auto&forecast_days=2&timeformat=unixtime" +
                "&current=temperature_2m,weather_code&hourly=precipitation_probability&daily=temperature_2m_max,temperature_2m_min" +
                if (fahrenheit) "&temperature_unit=fahrenheit" else "",
        )
        val current = json.getJSONObject("current")
        val hourly = json.getJSONObject("hourly")
        val times = hourly.getJSONArray("time")
        val chances = hourly.getJSONArray("precipitation_probability")
        val daily = json.getJSONObject("daily")
        return found.apply {
            putDouble(LifeWire.NOW, current.getDouble("temperature_2m"))
            putInt(LifeWire.CODE, current.optInt("weather_code", -1))
            putDouble(LifeWire.HIGH, daily.getJSONArray("temperature_2m_max").getDouble(0))
            putDouble(LifeWire.LOW, daily.getJSONArray("temperature_2m_min").getDouble(0))
            putLongArray(LifeWire.HOURS, LongArray(times.length()) { times.getLong(it) * 1000L })
            putIntArray(LifeWire.CHANCES, IntArray(chances.length()) { chances.optInt(it, 0) })
        }
    }

    private fun get(url: String): JSONObject {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            // A generic name: nothing about the phone or its owner goes with the request.
            connection.setRequestProperty("User-Agent", USER_AGENT)
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) error("HTTP $code")
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    /** Every contact's birthday: display name, the date as stored, and its lookup key for opening it. */
    private fun birthdays(context: Context): Bundle {
        val names = ArrayList<String>()
        val dates = ArrayList<String>()
        val keys = ArrayList<String>()
        context.contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data.DISPLAY_NAME, ContactsContract.CommonDataKinds.Event.START_DATE, ContactsContract.Data.LOOKUP_KEY),
            "${ContactsContract.Data.MIMETYPE}=? AND ${ContactsContract.CommonDataKinds.Event.TYPE}=?",
            arrayOf(ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE, ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY.toString()),
            null,
        )?.use {
            while (it.moveToNext() && names.size < LIMIT) {
                names += it.getString(0).orEmpty()
                dates += it.getString(1).orEmpty()
                keys += it.getString(2).orEmpty()
            }
        }
        return Bundle().apply {
            putBoolean(LifeWire.GRANTED, true)
            putStringArray(LifeWire.NAMES, names.toTypedArray())
            putStringArray(LifeWire.DATES, dates.toTypedArray())
            putStringArray(LifeWire.KEYS, keys.toTypedArray())
        }
    }

    /**
     * Connected headphones and other audio devices with their battery level. The level is
     * `BluetoothDevice.getBatteryLevel`, not public API: read by reflection, and a phone that refuses
     * it answers no devices rather than wrong ones.
     */
    private fun bluetooth(context: Context): Bundle {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return LifeWire.failed("no Bluetooth")
        val devices = LinkedHashSet<BluetoothDevice>()
        for (profile in intArrayOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET, BluetoothProfile.LE_AUDIO)) {
            val latch = CountDownLatch(1)
            var proxy: BluetoothProfile? = null
            val asked = adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(p: Int, service: BluetoothProfile) {
                    proxy = service
                    latch.countDown()
                }
                override fun onServiceDisconnected(p: Int) = Unit
            }, profile)
            if (!asked || !latch.await(PROXY_WAIT_MS, TimeUnit.MILLISECONDS)) continue
            proxy?.let {
                devices += it.connectedDevices
                adapter.closeProfileProxy(profile, it)
            }
        }
        val level = BluetoothDevice::class.java.getMethod("getBatteryLevel")
        val names = ArrayList<String>()
        val levels = ArrayList<Int>()
        for (device in devices) {
            val percent = level.invoke(device) as Int
            if (percent in 0..100) {
                names += device.alias ?: device.name ?: continue
                levels += percent
            }
        }
        return Bundle().apply {
            putBoolean(LifeWire.GRANTED, true)
            putStringArray(LifeWire.NAMES, names.toTypedArray())
            putIntArray(LifeWire.LEVELS, levels.toIntArray())
        }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    private companion object {
        const val TIMEOUT_MS = 10_000
        const val LOCATE_MS = 10_000L
        const val FRESH_NANOS = 5 * 60 * 1_000_000_000L
        const val PROXY_WAIT_MS = 2_000L
        const val LIMIT = 2_000
        const val USER_AGENT = "PixelLauncherEvolved-glance"
    }
}
