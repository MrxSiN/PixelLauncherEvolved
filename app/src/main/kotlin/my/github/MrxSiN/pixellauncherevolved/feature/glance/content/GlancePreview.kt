package my.github.MrxSiN.pixellauncherevolved.feature.glance.content

import android.os.Handler
import android.os.Looper

import java.util.concurrent.CopyOnWriteArrayList

import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScenes

/**
 * What At a Glance was last handed, after this module's content was merged in, for the settings
 * preview. Settings runs in the launcher's process, so the preview reads the very list the home
 * screen draws.
 *
 * [publish] runs on every list the launcher hands a view, on any thread: one identity check and a
 * volatile write, and a post only while a preview is open ([listen]).
 */
object GlancePreview {

    @Volatile
    var targets: List<*> = emptyList<Any>()
        private set

    /** The system's own list [targets] was made from, before this module's content. */
    @Volatile
    private var given: List<*> = emptyList<Any>()

    /** Set by the content feature: the system's list with this module's content as it would be at a moment. */
    @Volatile
    internal var simulator: ((List<*>, GlanceMoment) -> List<*>)? = null

    /** Set by the content feature: the state its conditions read now. */
    @Volatile
    internal var reader: (() -> GlanceMoment)? = null

    /** What At a Glance would show at [moment]; what it shows now when nothing can simulate. */
    fun at(moment: GlanceMoment): List<*> = simulator?.let { simulate -> runCatching { simulate(given, moment) }.getOrNull() } ?: targets

    /** The phone's state now, as far as the content feature watches it; null before it is installed. */
    fun now(): GlanceMoment? = reader?.let { read -> runCatching { read() }.getOrNull() }

    /** One source on its own, for its customization page: [target] is its card, null for an extra; [real] is false for an example. */
    internal class Look(val item: GlanceItem, val target: android.app.smartspace.SmartspaceTarget?, val real: Boolean)

    /** Set by the content feature. */
    @Volatile
    internal var looker: ((GlanceSource, String?) -> Look)? = null

    /** What [source] shows now, or an example of it, whatever its "When to show" says; [editing] is the option last changed; null when nothing can draw it. Main thread. */
    internal fun of(source: GlanceSource, editing: String?): Look? = looker?.let { look -> runCatching { look(source, editing) }.getOrNull() }

    /** [source]'s picture makes its entrance again in the preview. */
    internal fun replay(source: GlanceSource) = GlanceScenes.replay(source.id + GlanceContentFeature.SAMPLE)

    private val listeners = CopyOnWriteArrayList<Runnable>()
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val notify = Runnable { for (listener in listeners) listener.run() }

    internal fun publish(system: List<*>, list: List<*>) {
        if (list === targets) return
        given = system
        targets = list
        if (listeners.isEmpty()) return
        main.removeCallbacks(notify)
        main.post(notify)
    }

    /** Main thread: [listener] runs on the main thread after each change, until [unlisten]. */
    fun listen(listener: Runnable) {
        listeners += listener
    }

    fun unlisten(listener: Runnable) {
        listeners -= listener
    }
}
