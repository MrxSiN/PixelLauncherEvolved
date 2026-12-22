package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import kotlin.math.hypot

/**
 * The apps picked in the drawer's selection mode, by profile and component. [contains] is asked
 * from every icon draw, so it allocates nothing.
 */
internal class AppSelection<U : Any, C : Any, T : Any> {

    private val chosen = LinkedHashMap<U, LinkedHashMap<C, T>>()

    var size = 0
        private set

    fun contains(user: U, component: C): Boolean = chosen[user]?.containsKey(component) == true

    /** Picks or drops an app; true when it is now picked. */
    fun toggle(user: U, component: C, item: T): Boolean {
        val own = chosen.getOrPut(user) { LinkedHashMap() }
        return if (own.remove(component) != null) {
            size--
            false
        } else {
            own[component] = item
            size++
            true
        }
    }

    fun items(): List<T> = chosen.values.flatMap { it.values }
}

/**
 * Steps that each wait for something outside to finish: [next] starts one, and is called again
 * when it is done. Main thread only.
 */
internal class StepQueue<T : Any>(private val start: (T) -> Unit) {

    private val waiting = ArrayDeque<T>()

    /** Whether a step was started and [next] has not been called for it. */
    var running = false
        private set

    fun run(steps: List<T>) {
        waiting.clear()
        waiting.addAll(steps)
        next()
    }

    fun next() {
        val step = waiting.removeFirstOrNull()
        running = step != null
        if (step != null) start(step)
    }

    fun cancel() {
        waiting.clear()
        running = false
    }
}

/**
 * Up to [count] free cells of a page, in reading order from the cell after ([fromX], [fromY]) and
 * wrapping to the top; a negative [fromX] starts at the top.
 */
internal fun freeCells(columns: Int, rows: Int, fromX: Int, fromY: Int, count: Int, taken: (Int, Int) -> Boolean): List<Pair<Int, Int>> {
    val cells = columns * rows
    val start = if (fromX < 0) 0 else fromY * columns + fromX + 1
    return (0 until cells).asSequence()
        .map { (start + it) % cells }
        .map { it % columns to it / columns }
        .filterNot { (x, y) -> taken(x, y) }
        .take(count)
        .toList()
}

/** How long after the first mark one [dx], [dy] away from it starts: [total] at [span] or farther. */
internal fun waveDelay(dx: Float, dy: Float, span: Float, total: Long): Long =
    if (span <= 0f) 0L else (minOf(hypot(dx, dy), span) / span * total).toLong()

/**
 * Where a dragged app landed. A folder wins over the cell report that follows it, and the answer
 * is taken once: a drag that took nothing, or was already answered, adds nothing.
 */
internal class Landing<T : Any> {

    class Spot<T>(val item: T, val folder: Boolean)

    private var spot: Spot<T>? = null
    private var taken = false

    fun land(item: T, folder: Boolean) {
        if (!taken && (folder || spot?.folder != true)) spot = Spot(item, folder)
    }

    fun take(): Spot<T>? = spot.also {
        spot = null
        taken = true
    }
}
