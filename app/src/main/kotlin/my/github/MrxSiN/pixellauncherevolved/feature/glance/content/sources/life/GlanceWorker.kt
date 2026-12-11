package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life

import android.os.Handler
import android.os.HandlerThread

/**
 * One background thread the life sources share for their Binder, disk and network calls, alive
 * from the first [acquire] to the last [release]. Main thread only.
 */
internal object GlanceWorker {

    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var users = 0

    fun acquire(): Handler {
        users++
        handler?.let { return it }
        val looper = HandlerThread("ple-glance-life").also { it.start() }
        thread = looper
        return Handler(looper.looper).also { handler = it }
    }

    fun release(owner: Any) {
        handler?.removeCallbacksAndMessages(owner)
        if (--users > 0) return
        users = 0
        thread?.quitSafely()
        thread = null
        handler = null
    }
}
