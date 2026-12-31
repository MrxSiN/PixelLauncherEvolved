package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraManager
import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceFormats
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceItem
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOption
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOptions
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceSource
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Art

/**
 * "Torch on — Tap to turn off" while the torch is on. Rewritten from Smartspacer's
 * `FlashlightTarget` (without its low-light recommendation, which needs the light sensor).
 *
 * The torch state comes from `CameraManager.TorchCallback`; tapping turns the torch off through
 * `setTorchMode`, from a broadcast only this process can send itself.
 */
class TorchCard : GlanceSource("torch", Kind.CARD, R.string.glance_source_torch_title, R.string.glance_source_torch_description) {

    @Volatile private var camera: String? = null
    @Volatile private var lit = false
    @Volatile private var since = 0L
    @Volatile private var manager: CameraManager? = null
    @Volatile private var tap: PendingIntent? = null

    private val callback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            camera = cameraId
            if (lit != enabled) {
                lit = enabled
                since = System.currentTimeMillis()
                timeOff()
                host.changed()
            }
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            if (cameraId == camera && lit) {
                lit = false
                host.changed()
            }
        }
    }

    private val turnOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = off.run()
    }

    private val off = Runnable {
        val id = camera
        if (id != null && lit) runCatching { manager?.setTorchMode(id, false) }.onFailure { host.logger.warn("The torch could not be turned off", it) }
    }

    /** Turns the torch off once it has been on as long as the person allows ([AFTER]). */
    private fun timeOff() {
        host.main.removeCallbacks(off)
        val minutes = GlanceOptions.number(option(AFTER), 0)
        if (lit && minutes > 0) host.main.postDelayed(off, (since + minutes * 60_000L - System.currentTimeMillis()).coerceAtLeast(0L))
    }

    override val options = listOf(
        GlanceOption(
            AFTER, R.string.glance_option_torch_after, GlanceOption.Type.CHOICE, R.string.glance_option_torch_never,
            listOf(GlanceOption.Choice("1", R.string.glance_option_torch_1), GlanceOption.Choice("5", R.string.glance_option_torch_5), GlanceOption.Choice("15", R.string.glance_option_torch_15)),
            R.plurals.glance_unit_minutes,
        ),
        GlanceOptions.toggle(SINCE, R.string.glance_option_torch_since),
    )

    override fun onOptionsChanged() {
        timeOff()
        host.changed()
    }

    override fun start() {
        val context = host.context
        manager = context.getSystemService(CameraManager::class.java)
        manager?.registerTorchCallback(callback, host.main)
        val action = context.packageName + ACTION_SUFFIX
        context.registerReceiver(turnOff, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
        tap = PendingIntent.getBroadcast(
            context, 0, Intent(action).setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE,
        )
    }

    override fun stop() {
        manager?.unregisterTorchCallback(callback)
        runCatching { host.context.unregisterReceiver(turnOff) }
        lit = false
        host.main.removeCallbacks(off)
    }

    override fun content(): GlanceItem? = if (lit) item(since) else null

    override fun example(): GlanceItem? = item(System.currentTimeMillis())

    private fun item(since: Long): GlanceItem {
        return GlanceItem(
            title = host.string(R.string.glance_source_torch_on),
            subtitle = host.string(R.string.glance_source_torch_tap_off),
            scene = GlanceScene(
                Art.COOKIE, lobes = 12, caption = if (on(SINCE)) host.string(R.string.glance_source_torch_since, GlanceFormats.clock(host.context, null, since)) else null,
            ),
            icon = host.icon(R.drawable.ic_glance_torch),
            tap = tap,
            feature = "FEATURE_FLASHLIGHT",
        )
    }

    private companion object {
        const val ACTION_SUFFIX = ".PLE_GLANCE_TORCH_OFF"
        const val AFTER = "after"
        const val SINCE = "since"
    }
}
