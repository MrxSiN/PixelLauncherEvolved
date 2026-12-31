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
import android.health.connect.AggregateRecordsRequest
import android.health.connect.AggregateRecordsResponse
import android.health.connect.HealthConnectException
import android.health.connect.HealthConnectManager
import android.health.connect.HealthPermissions
import android.health.connect.TimeInstantRangeFilter
import android.health.connect.datatypes.AggregationType
import android.health.connect.datatypes.DistanceRecord
import android.health.connect.datatypes.ExerciseSessionRecord
import android.health.connect.datatypes.StepsRecord
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import android.os.SystemClock
import android.provider.ContactsContract
import android.util.Log

import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

import org.json.JSONArray
import org.json.JSONObject

import my.github.MrxSiN.pixellauncherevolved.core.AndroidLogger
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.SceneLogic
import my.github.MrxSiN.pixellauncherevolved.focus.FocusProvider

/**
 * Answers the launcher's life sources that need something only this app holds: the network
 * (weather, air and places from Open-Meteo, rates from Frankfurter and Coinbase, none of which need a
 * key, and the person's own Home Assistant), Health Connect (steps), the Contacts permission (birthdays), the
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
                LifeWire.METHOD_HOME -> home(arg, extras)
                LifeWire.METHOD_STEPS -> if (granted(context, HealthPermissions.READ_STEPS)) steps(context) else LifeWire.denied()
                LifeWire.METHOD_RATE -> rate(arg)
                LifeWire.METHOD_AIR -> air(arg)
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
                "&current=temperature_2m,apparent_temperature,wind_speed_10m,weather_code&hourly=precipitation_probability&daily=temperature_2m_max,temperature_2m_min" +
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
            if (!current.isNull("apparent_temperature")) putDouble(LifeWire.FEELS, current.getDouble("apparent_temperature"))
            if (!current.isNull("wind_speed_10m")) putDouble(LifeWire.WIND, current.getDouble("wind_speed_10m"))
            putDouble(LifeWire.HIGH, daily.getJSONArray("temperature_2m_max").getDouble(0))
            putDouble(LifeWire.LOW, daily.getJSONArray("temperature_2m_min").getDouble(0))
            putLongArray(LifeWire.HOURS, LongArray(times.length()) { times.getLong(it) * 1000L })
            putIntArray(LifeWire.CHANCES, IntArray(chances.length()) { chances.optInt(it, 0) })
        }
    }

    /** What each entity reads now, from the person's own Home Assistant, with the token they made there. */
    private fun home(url: String?, extras: Bundle?): Bundle {
        val base = SceneLogic.homeUrl(url) ?: return LifeWire.failed("no address")
        val token = extras?.getString(LifeWire.TOKEN)?.takeIf { it.isNotEmpty() && it.none { c -> c.isWhitespace() || c.isISOControl() } } ?: return LifeWire.failed("no token")
        val host = URL(base).host
        // Without TLS anyone on the way can read the token, so it goes unencrypted only inside a private network.
        if (base.startsWith("http://") && !InetAddress.getAllByName(host).all(::isPrivate)) return LifeWire.failed("not a private address; use https")
        val names = ArrayList<String>()
        val states = ArrayList<String>()
        val kinds = ArrayList<String>()
        for (entity in extras.getStringArray(LifeWire.KEYS).orEmpty().flatMap { SceneLogic.entities(it) }) {
            val json = JSONObject(fetch("$base/api/states/$entity", token, HOME_TIMEOUT_MS) ?: continue)
            val attributes = json.optJSONObject("attributes")
            val unit = attributes?.optString("unit_of_measurement").orEmpty()
            val state = json.optString("state")
            names += attributes?.optString("friendly_name")?.ifEmpty { null } ?: entity
            states += if (unit == "%") state + unit else "$state $unit".trim()
            kinds += attributes?.optString("device_class").orEmpty()
        }
        return Bundle().apply {
            putBoolean(LifeWire.GRANTED, true)
            putStringArray(LifeWire.NAMES, names.toTypedArray())
            putStringArray(LifeWire.STATES, states.toTypedArray())
            putStringArray(LifeWire.KINDS, kinds.toTypedArray())
        }
    }

    /** At home, on this device, or over a VPN's own range: 10/8, 172.16/12, 192.168/16, 169.254/16, 100.64/10, fc00::/7. */
    private fun isPrivate(address: InetAddress): Boolean {
        val bytes = address.address
        return address.isSiteLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
            (bytes.size == 4 && bytes[0].toInt() and 0xFF == 100 && bytes[1].toInt() and 0xC0 == 64) ||
            (bytes.size == 16 && bytes[0].toInt() and 0xFE == 0xFC)
    }

    /** Today so far, added up by Health Connect across the apps that write to it, each step once. */
    private fun steps(context: Context): Bundle {
        val manager = context.getSystemService(HealthConnectManager::class.java) ?: return LifeWire.failed("no Health Connect")
        val range = TimeInstantRangeFilter.Builder()
            .setStartTime(LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant())
            .setEndTime(Instant.now()).build()
        return Bundle().apply {
            putBoolean(LifeWire.GRANTED, true)
            putLong(LifeWire.STEPS, total(manager, range, StepsRecord.STEPS_COUNT_TOTAL) ?: 0L)
            if (granted(context, HealthPermissions.READ_DISTANCE)) putDouble(LifeWire.METRES, total(manager, range, DistanceRecord.DISTANCE_TOTAL)?.inMeters ?: 0.0)
            if (granted(context, HealthPermissions.READ_EXERCISE)) putLong(LifeWire.EXERCISE, total(manager, range, ExerciseSessionRecord.EXERCISE_DURATION_TOTAL) ?: 0L)
        }
    }

    private fun <T : Any> total(manager: HealthConnectManager, range: TimeInstantRangeFilter, type: AggregationType<T>): T? {
        val latch = CountDownLatch(1)
        var answer: T? = null
        var failure: HealthConnectException? = null
        manager.aggregate(
            AggregateRecordsRequest.Builder<T>(range).addAggregationType(type).build(), Executor { it.run() },
            object : OutcomeReceiver<AggregateRecordsResponse<T>, HealthConnectException> {
                override fun onResult(result: AggregateRecordsResponse<T>) {
                    answer = result.get(type)
                    latch.countDown()
                }
                override fun onError(error: HealthConnectException) {
                    failure = error
                    latch.countDown()
                }
            },
        )
        if (!latch.await(LOCATE_MS, TimeUnit.MILLISECONDS)) error("Health Connect did not answer")
        failure?.let { throw it }
        return answer
    }

    /** A month of [pair]: the European Central Bank's daily rates, or Coinbase's daily closes for what the bank does not list. */
    private fun rate(pair: String?): Bundle {
        val (from, to) = SceneLogic.pair(pair) ?: return LifeWire.failed("no pair")
        val since = LocalDate.now().minusDays(RATE_DAYS)
        val bank = fetch("https://api.frankfurter.dev/v1/$since..?base=$from&symbols=$to")?.let { JSONObject(it).optJSONObject("rates") }
        val values = if (bank != null && bank.length() > 0) {
            bank.keys().asSequence().sorted().map { bank.getJSONObject(it).getDouble(to) }.toList()
        } else {
            // Newest first, each day as time, low, high, open, close, volume.
            val days = JSONArray(fetch("https://api.exchange.coinbase.com/products/$from-$to/candles?granularity=86400") ?: return LifeWire.failed("unknown pair"))
            (0 until minOf(days.length(), RATE_DAYS.toInt())).map { days.getJSONArray(it).getDouble(4) }.reversed()
        }
        return Bundle().apply {
            putBoolean(LifeWire.GRANTED, true)
            putDoubleArray(LifeWire.VALUES, values.toDoubleArray())
        }
    }

    private fun air(name: String?): Bundle {
        val found = place(name)
        LifeWire.ok(found) ?: return found
        val current = get(
            "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=${found.getDouble(LifeWire.LATITUDE)}&longitude=${found.getDouble(LifeWire.LONGITUDE)}&current=us_aqi,pm2_5,uv_index",
        ).getJSONObject("current")
        return found.apply {
            putInt(LifeWire.INDEX, current.getInt("us_aqi"))
            putDouble(LifeWire.DUST, current.optDouble("pm2_5", 0.0))
            putDouble(LifeWire.UV, current.optDouble("uv_index", 0.0))
        }
    }

    private fun get(url: String): JSONObject = JSONObject(fetch(url) ?: error("Not found"))

    /** The answer at [url], or null when there is none there (404). [token] goes only to the address asked, never on to one it redirects to. */
    private fun fetch(url: String, token: String? = null, timeout: Int = TIMEOUT_MS): String? {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = timeout
            connection.readTimeout = timeout
            if (token != null) {
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Authorization", "Bearer $token")
            }
            // A generic name: nothing about the phone or its owner goes with the request.
            connection.setRequestProperty("User-Agent", USER_AGENT)
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) return null
            if (code != HttpURLConnection.HTTP_OK) error("HTTP $code")
            return connection.inputStream.bufferedReader().use { it.readText() }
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
        val classes = ArrayList<Int>()
        for (device in devices) {
            val percent = level.invoke(device) as Int
            if (percent in 0..100) {
                names += device.alias ?: device.name ?: continue
                levels += percent
                classes += device.bluetoothClass?.deviceClass ?: 0
            }
        }
        return Bundle().apply {
            putBoolean(LifeWire.GRANTED, true)
            putStringArray(LifeWire.NAMES, names.toTypedArray())
            putIntArray(LifeWire.LEVELS, levels.toIntArray())
            putIntArray(LifeWire.CLASSES, classes.toIntArray())
        }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    private companion object {
        const val TIMEOUT_MS = 10_000
        const val HOME_TIMEOUT_MS = 4_000
        const val RATE_DAYS = 30L
        const val LOCATE_MS = 10_000L
        const val FRESH_NANOS = 5 * 60 * 1_000_000_000L
        const val PROXY_WAIT_MS = 2_000L
        const val LIMIT = 2_000
        const val USER_AGENT = "PixelLauncherEvolved-glance"
    }
}
