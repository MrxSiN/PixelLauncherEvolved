package my.github.MrxSiN.pixellauncherevolved.feature.drawer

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
