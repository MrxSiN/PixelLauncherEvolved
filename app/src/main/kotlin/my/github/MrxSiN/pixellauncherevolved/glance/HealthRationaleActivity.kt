package my.github.MrxSiN.pixellauncherevolved.glance

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle

import my.github.MrxSiN.pixellauncherevolved.R

/** Says what this app does with Health Connect data, where Android's Health Connect screens link to it. Android gives no app access without one. */
class HealthRationaleActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(R.string.app_name)
            .setMessage(R.string.scene_health_rationale)
            .setPositiveButton(android.R.string.ok, null)
            .setOnDismissListener { finish() }
            .show()
    }
}
