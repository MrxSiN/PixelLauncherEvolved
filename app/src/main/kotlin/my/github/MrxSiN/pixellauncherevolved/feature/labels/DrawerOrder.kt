package my.github.MrxSiN.pixellauncherevolved.feature.labels

/** The drawer's alphabetical order by the names shown ([AppLabelsFeature]). */
internal object DrawerOrder {

    /** The order of a drawer list (`AlphabeticalAppsList`), renamed apps by their new names; null with app labels not installed. */
    @Volatile
    var shown: ((Any) -> Comparator<Any>)? = null

    /** Moves the [moved] items of [list], the rest of which [order] already sorts, to their places. */
    fun <T> move(list: MutableList<T>, order: Comparator<in T>, moved: (T) -> Boolean) {
        val taken = list.filter(moved)
        if (taken.isEmpty()) return
        list.removeAll(moved)
        for (item in taken) {
            val at = list.binarySearch(item, order)
            list.add(if (at < 0) -at - 1 else at + 1, item)
        }
    }
}
