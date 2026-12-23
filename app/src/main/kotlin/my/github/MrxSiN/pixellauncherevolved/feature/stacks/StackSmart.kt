package my.github.MrxSiN.pixellauncherevolved.feature.stacks

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.SystemClock

import java.util.Calendar

import my.github.MrxSiN.pixellauncherevolved.core.Logger
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceConditions
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.GlanceWorker
import my.github.MrxSiN.pixellauncherevolved.focus.ModeOverrides
import my.github.MrxSiN.pixellauncherevolved.glance.LifeWire

/**
 * Decides when stacks turn by themselves: as home comes back, and at once when a condition a
 * stack's rule names changes while home is showing. Never while a stack is moving or a menu,
 * resize frame or drag is over the page.
 *
 * Only what stored rules name is watched, and only while Smart rotate is on; the watched set is
 * worked out again when the stacks, places or switches change. Places are asked of the module's app
 * on a worker as home comes back, at most every [PLACES_EVERY_MS]. Main thread.
 */
internal class StackSmart(
    private val context: Context,
    private val preferences: SharedPreferences,
    private val modulePackage: String,
    private val main: Handler,
    private val host: StackHost,
    private val swipe: StackSwipe,
    private val actions: StackActions,
    private val logger: Logger,
    private val launcher: () -> Any?,
) {

    /** Whether the launcher is resumed, as its own callbacks said last. */
    var resumed = false

    private val conditions = GlanceConditions(context, main) { schedule() }
    private val clock = ConditionClock()

    /** The values the stored rules name, while Smart rotate is on. */
    private var used: Set<String> = emptySet()

    private var places: List<StackPlace> = emptyList()
    private var placesAskedAt = 0L
    private var worker: Handler? = null

    /** What decides which waiting widgets stay parked, as last applied. */
    private var parked: Any? = null

    private val pass = Runnable { runSafely { if (resumed) evaluate(false) else observe() } }
    private var retry: Runnable? = null

    fun start() {
        ModeOverrides.onActiveChanged = { main.post { schedule() } }
    }

    /** The stacks, places or switches changed. */
    fun refresh() = runSafely {
        val graph = WidgetStacks.graph
        val smart = WidgetStacks.on && WidgetStacks.smartRotate
        val values = LinkedHashSet<String>()
        if (smart) {
            for (stack in graph.stacks) for (rule in stack.rules) for (value in rule) if (StackRules.rank(value) >= 0) values += value
        }
        if (values != used) {
            used = values
            conditions.update(values.filter(StackRules::isWatched))
        }
        val wanted = StackPlaces.parse(preferences.getString(StackPlaces.KEY, null)).filter { StackRules.PLACE + it.id in values }
        if (wanted != places) {
            places = wanted
            if (wanted.isEmpty()) {
                if (worker != null) GlanceWorker.release(this)
                worker = null
                WidgetStacks.inside = emptySet()
            } else {
                if (worker == null) worker = GlanceWorker.acquire()
                askPlaces(force = true)
            }
        }
        keepParked(graph)
        schedule()
    }

    /** Home is back: ask where the phone is, then turn what should turn. */
    fun homeBack() = runSafely {
        askPlaces(force = false)
        evaluate(true)
    }

    /** A waiting widget's content changed. */
    fun newContent(id: Int) = runSafely {
        val stack = WidgetStacks.graph.stackOf(id) ?: return@runSafely
        if (!WidgetStacks.rotation.promote(stack, id, SystemClock.elapsedRealtime())) return@runSafely
        schedule()
        // To go back once it is no longer new.
        main.postDelayed({ schedule() }, StackRotation.PROMOTED_FOR_MS + SETTLE_MS)
    }

    /** With new content brought forward, every waiting widget that may be is kept attached. */
    private fun keepParked(graph: StackGraph) {
        val wanted: Any? = if (!WidgetStacks.promote) null else graph.stacks.map { stack ->
            stack.members.filterIndexed { index, _ -> StackRules.QUIET !in stack.rules[index] }.toSet()
        }
        if (wanted == parked) return
        parked = wanted
        val launcher = launcher() ?: return
        for (stack in graph.stacks) actions.viewOf(launcher, stack.shownId)?.let(swipe::onAnchorAdded)
    }

    /** One pass soon, however many conditions changed together. */
    private fun schedule() {
        main.removeCallbacks(pass)
        main.postDelayed(pass, SETTLE_MS)
    }

    private fun observe() = clock.observe(used, SystemClock.elapsedRealtime(), ::holds)

    private fun holds(value: String): Boolean = when {
        value.startsWith(StackRules.MODE) -> value.substring(StackRules.MODE.length) in ModeOverrides.activeModes
        value.startsWith(StackRules.PLACE) -> value.substring(StackRules.PLACE.length) in WidgetStacks.inside
        else -> StackRules.isWatched(value) && conditions.holds(value)
    }

    /**
     * Turns each stack from [from] on to the widget it should show. [fromHome] also takes a stack
     * back to its first widget with Remember last widget off. One stack turns at a time, so the
     * pass goes on after its fade.
     */
    private fun evaluate(fromHome: Boolean, from: Int = 0) {
        observe()
        if (!WidgetStacks.on || WidgetStacks.anchors.isEmpty()) return
        val launcher = launcher() ?: return
        val smart = WidgetStacks.smartRotate
        val promoting = WidgetStacks.promote
        val now = SystemClock.elapsedRealtime()
        // A stack with no conditions only shares out the day as home comes back, never while looked at.
        val slot = if (fromHome) StackGraph.Slot.at(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) else StackGraph.Slot.NONE
        val stacks = WidgetStacks.graph.stacks
        for (index in from until stacks.size) {
            val stack = stacks[index]
            val anchor = actions.viewOf(launcher, stack.shownId) ?: continue
            if (swipe.moving) {
                later(fromHome, index)
                return
            }
            if (host.covered(anchor)) continue
            var target = if (smart || promoting) {
                WidgetStacks.rotation.evaluate(stack, smart, promoting, now, slot, ::holds, clock::since)
            } else {
                -1
            }
            if (target < 0 && fromHome && !WidgetStacks.remember && WidgetStacks.sinceChosen(stack) > RECENT_MS) target = 0
            if (target >= 0 && target != stack.shown && swipe.fadeTo(anchor, target)) {
                later(fromHome, index + 1)
                return
            }
        }
    }

    private fun later(fromHome: Boolean, from: Int) {
        retry?.let(main::removeCallbacks)
        val next = Runnable { runSafely { if (resumed) evaluate(fromHome, from) } }
        retry = next
        main.postDelayed(next, StackMotion.ROTATE_FADE_MS + SETTLE_MS)
    }

    private fun askPlaces(force: Boolean) {
        val handler = worker ?: return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - placesAskedAt < PLACES_EVERY_MS) return
        placesAskedAt = now
        val asked = places
        val before = WidgetStacks.inside
        val extras = Bundle().apply {
            putDoubleArray(LifeWire.LATITUDES, DoubleArray(asked.size) { asked[it].latitude })
            putDoubleArray(LifeWire.LONGITUDES, DoubleArray(asked.size) { asked[it].longitude })
            putIntArray(LifeWire.RADII, IntArray(asked.size) { StackPlaces.askRadius(asked[it], asked[it].id in before) })
        }
        handler.post {
            val answer = runCatching {
                context.contentResolver.call(LifeWire.authority(modulePackage), LifeWire.METHOD_INSIDE, null, extras)
            }.onFailure { logger.warn("Widget stacks: the places could not be checked", it) }.getOrNull() ?: return@post
            val inside = LifeWire.ok(answer)?.getBooleanArray(LifeWire.INSIDE)
            // Failed (no position just now) keeps the last answer; a refusal means no place holds.
            if (inside == null && answer.getBoolean(LifeWire.GRANTED)) return@post
            main.post {
                WidgetStacks.inside = asked.filterIndexed { index, _ -> inside?.getOrNull(index) == true }.mapTo(HashSet()) { it.id }
                schedule()
            }
        }
    }

    private inline fun runSafely(work: () -> Unit) {
        runCatching(work).onFailure { logger.warn("Widget stacks: Smart rotate could not run", it) }
    }

    private companion object {
        const val SETTLE_MS = 300L
        const val PLACES_EVERY_MS = 5 * 60 * 1000L

        /** A widget chosen this recently is not taken back to the first one. */
        const val RECENT_MS = 60 * 1000L
    }
}
