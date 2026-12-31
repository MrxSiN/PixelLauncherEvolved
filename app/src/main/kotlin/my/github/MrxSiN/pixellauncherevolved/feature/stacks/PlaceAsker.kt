package my.github.MrxSiN.pixellauncherevolved.feature.stacks

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.SystemClock

import my.github.MrxSiN.pixellauncherevolved.core.Logger
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.GlanceWorker
import my.github.MrxSiN.pixellauncherevolved.glance.LifeWire

/**
 * Asks the module's app, on a worker, which of the watched saved places the phone is in: at once when
 * the places change, else at most every [EVERY_MS]. [inside] reads the last answer and [answered]
 * hears the next one. Widget stacks and At a Glance each have their own. Main thread.
 */
internal class PlaceAsker(
    private val context: Context,
    private val modulePackage: String,
    private val main: Handler,
    private val logger: Logger,
    private val inside: () -> Set<String>,
    private val answered: (Set<String>) -> Unit,
) {
    private var places: List<StackPlace> = emptyList()
    private var askedAt = 0L
    private var worker: Handler? = null

    /** Watches [wanted] from now on; with none, the phone is in none. */
    fun watch(wanted: List<StackPlace>) {
        if (wanted == places) return
        places = wanted
        if (wanted.isEmpty()) {
            if (worker != null) GlanceWorker.release(this)
            worker = null
            answered(emptySet())
        } else {
            if (worker == null) worker = GlanceWorker.acquire()
            ask(force = true)
        }
    }

    fun ask(force: Boolean) {
        val handler = worker ?: return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - askedAt < EVERY_MS) return
        askedAt = now
        val asked = places
        val before = inside()
        val extras = Bundle().apply {
            putDoubleArray(LifeWire.LATITUDES, DoubleArray(asked.size) { asked[it].latitude })
            putDoubleArray(LifeWire.LONGITUDES, DoubleArray(asked.size) { asked[it].longitude })
            putIntArray(LifeWire.RADII, IntArray(asked.size) { StackPlaces.askRadius(asked[it], asked[it].id in before) })
        }
        handler.post {
            val answer = runCatching {
                context.contentResolver.call(LifeWire.authority(modulePackage), LifeWire.METHOD_INSIDE, null, extras)
            }.onFailure { logger.warn("The places could not be checked", it) }.getOrNull() ?: return@post
            val found = LifeWire.ok(answer)?.getBooleanArray(LifeWire.INSIDE)
            // Failed (no position just now) keeps the last answer; a refusal means no place holds.
            if (found == null && answer.getBoolean(LifeWire.GRANTED)) return@post
            main.post {
                // Other places are watched by now: their own question is on its way.
                if (asked == places) answered(asked.filterIndexed { index, _ -> found?.getOrNull(index) == true }.mapTo(HashSet()) { it.id })
            }
        }
    }

    private companion object {
        const val EVERY_MS = 5 * 60 * 1000L
    }
}
