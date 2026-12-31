package my.github.MrxSiN.pixellauncherevolved.glance

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.health.connect.HealthPermissions
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings

/**
 * Shows the system permission dialog for this app and closes; it draws nothing itself. Asks for
 * Calendar, or for the permissions named in [EXTRA_PERMISSIONS] among those At a Glance and widget
 * stacks use ([ALLOWED]); any other name is ignored, so a caller cannot make it ask for anything else.
 *
 * Android takes Location in two asks: while in use first, then all the time. Once Android no longer
 * shows a dialog for something at all (it was refused twice), this app's own Settings page opens
 * instead, after the rest was asked for.
 */
class CalendarAccessActivity : Activity() {

    private var wanted: List<String> = emptyList()
    private var askedAt = 0L

    /** Something was refused with no dialog: only Settings can still allow it. */
    private var unseen = false

    /** Asked already, so an answer of no is not asked over. */
    private val asked = HashSet<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        wanted = intent.getStringArrayExtra(EXTRA_PERMISSIONS)?.filter { it in ALLOWED } ?: listOf(Manifest.permission.READ_CALENDAR)
        if (savedInstanceState == null) ask()
    }

    private fun ask() {
        val missing = wanted.filter { it !in asked && checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        // Android asks for these apart from the rest, and each once what it builds on is granted: Location
        // all the time, then Health Connect (its own screen), then Health Connect in the background.
        val now = missing.filter { it != Manifest.permission.ACCESS_BACKGROUND_LOCATION && it !in HEALTH }
            .ifEmpty { missing.filter { it == Manifest.permission.ACCESS_BACKGROUND_LOCATION } }
            .ifEmpty { missing.filter { it in HEALTH && it != HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND } }
            .let { if (HealthPermissions.READ_STEPS in it) HEALTH_READ else it }
            .ifEmpty { missing }
        if (now.isEmpty()) {
            finish()
            return
        }
        asked += now
        askedAt = SystemClock.elapsedRealtime()
        requestPermissions(now.toTypedArray(), 0)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        val denied = permissions.filterIndexed { index, _ -> grantResults[index] != PackageManager.PERMISSION_GRANTED }
        // Refused without a dialog to refuse: answered too fast to have been seen.
        if (denied.isNotEmpty() && denied.none(::shouldShowRequestPermissionRationale) && SystemClock.elapsedRealtime() - askedAt < UNSEEN_MS) unseen = true
        when {
            denied.isEmpty() && permissions.isNotEmpty() && Manifest.permission.ACCESS_BACKGROUND_LOCATION in wanted &&
                Manifest.permission.ACCESS_BACKGROUND_LOCATION !in permissions -> ask()
            // The rest of what was wanted: other permissions do not wait on a no to one of them.
            wanted.any { it in HEALTH && it !in asked } -> ask()
            else -> {
                if (unseen) startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                finish()
            }
        }
    }

    companion object {
        const val EXTRA_PERMISSIONS = "permissions"
        val LOCATION = setOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
        )
        /** Steps, and what the card shows beside them; only steps are needed. */
        private val HEALTH_READ = listOf(HealthPermissions.READ_STEPS, HealthPermissions.READ_DISTANCE, HealthPermissions.READ_EXERCISE)
        private val HEALTH = HEALTH_READ + HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND
        val ALLOWED = setOf(Manifest.permission.READ_CALENDAR, Manifest.permission.READ_CONTACTS, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.ACCESS_LOCAL_NETWORK) +
            LOCATION + HEALTH
        private const val UNSEEN_MS = 400L
    }
}
