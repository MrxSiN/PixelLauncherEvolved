package my.github.MrxSiN.pixellauncherevolved.visualizer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter

import my.github.MrxSiN.pixellauncherevolved.bridge.Bridge
import my.github.MrxSiN.pixellauncherevolved.core.Logger

/**
 * SystemUI's side of the Now playing card's visualizer: waits for the launcher to ask
 * ([Bridge.VISUALIZER]) and hands the asking to [PlaybackCapture]. Until then nothing of the audio
 * framework is looked up or touched.
 */
class VisualizerListener(private val context: Context, private val logger: Logger) {

    private val capture = PlaybackCapture(context, logger)

    fun install() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                runCatching { intent.extras?.getBinder(Bridge.EXTRA_LINK)?.let(capture::listen) }
                    .onFailure { logger.warn("The music visualizer's request could not be read", it) }
            }
        }

        runCatching {
            context.registerReceiver(
                receiver,
                IntentFilter(Bridge.VISUALIZER),
                Bridge.PERMISSION,
                null,
                Context.RECEIVER_EXPORTED,
            )
        }.onFailure { logger.warn("SystemUI cannot be asked for the music visualizer", it) }
    }
}
