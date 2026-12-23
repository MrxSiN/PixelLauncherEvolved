package my.github.MrxSiN.pixellauncherevolved.glance

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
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
 * shows a Location dialog at all, this app's own Settings page opens instead.
 */
class CalendarAccessActivity : Activity() {

    private var wanted: List<String> = emptyList()
    private var askedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        wanted = intent.getStringArrayExtra(EXTRA_PERMISSIONS)?.filter { it in ALLOWED } ?: listOf(Manifest.permission.READ_CALENDAR)
        if (savedInstanceState == null) ask()
    }

    private fun ask() {
        val missing = wanted.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        // All the time is asked on its own, once the rest is granted.
        val now = missing.filter { it != Manifest.permission.ACCESS_BACKGROUND_LOCATION }.ifEmpty { missing }
        if (now.isEmpty()) {
            finish()
            return
        }
        askedAt = SystemClock.elapsedRealtime()
        requestPermissions(now.toTypedArray(), 0)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        val denied = permissions.filterIndexed { index, _ -> grantResults[index] != PackageManager.PERMISSION_GRANTED }
        val location = denied.any { it in LOCATION }
        when {
            denied.isEmpty() && permissions.isNotEmpty() && Manifest.permission.ACCESS_BACKGROUND_LOCATION in wanted &&
                Manifest.permission.ACCESS_BACKGROUND_LOCATION !in permissions -> ask()
            // Refused without a dialog to refuse: answered too fast to have been seen.
            location && denied.none(::shouldShowRequestPermissionRationale) && SystemClock.elapsedRealtime() - askedAt < UNSEEN_MS -> {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                finish()
            }
            else -> finish()
        }
    }

    companion object {
        const val EXTRA_PERMISSIONS = "permissions"
        val LOCATION = setOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
        )
        val ALLOWED = setOf(Manifest.permission.READ_CALENDAR, Manifest.permission.READ_CONTACTS, Manifest.permission.BLUETOOTH_CONNECT) + LOCATION
        private const val UNSEEN_MS = 400L
    }
}
