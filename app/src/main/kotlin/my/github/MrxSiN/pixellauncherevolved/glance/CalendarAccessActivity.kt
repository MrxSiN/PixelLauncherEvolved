package my.github.MrxSiN.pixellauncherevolved.glance

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle

/**
 * Shows the system permission dialog for this app and closes; it draws nothing itself. Asks for
 * Calendar, or for the permissions named in [EXTRA_PERMISSIONS] among those At a Glance uses
 * ([ALLOWED]); any other name is ignored, so a caller cannot make it ask for anything else.
 */
class CalendarAccessActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val wanted = intent.getStringArrayExtra(EXTRA_PERMISSIONS)?.filter { it in ALLOWED } ?: listOf(Manifest.permission.READ_CALENDAR)
        val missing = wanted.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) finish() else requestPermissions(missing.toTypedArray(), 0)
    }

    companion object {
        const val EXTRA_PERMISSIONS = "permissions"
        val ALLOWED = setOf(Manifest.permission.READ_CALENDAR, Manifest.permission.READ_CONTACTS, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.RECORD_AUDIO)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) = finish()
}
