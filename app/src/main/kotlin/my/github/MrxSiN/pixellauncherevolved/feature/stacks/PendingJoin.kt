package my.github.MrxSiN.pixellauncherevolved.feature.stacks

/**
 * Which stack the next widget the launcher adds joins.
 *
 * A widget with a setup screen is added twice: as a placeholder before the screen
 * opens, and again when it closes with a result. The launcher keeps the
 * placeholder's page for that result, and crashes if the page has gone, so the
 * widget joins only at the second add. From the first, the wait is for that one
 * widget however long the setup takes; a setup that is cancelled never completes
 * it, and the next [expect] replaces it.
 */
internal class PendingJoin(private val windowMs: Long) {

    private var target = 0
    private var until = 0L
    private var configuring = 0

    fun expect(targetId: Int, now: Long) {
        target = targetId
        until = now + windowMs
        configuring = 0
    }

    fun clear() {
        target = 0
        configuring = 0
    }

    /** Widget [appWidgetId] has been added; the item it now joins, or 0 for none (yet). */
    fun added(appWidgetId: Int, needsSetup: Boolean, now: Long): Int {
        if (target == 0) return 0
        if (configuring == 0) {
            if (now > until) return 0
        } else if (configuring != appWidgetId) {
            return 0
        }
        if (needsSetup) {
            configuring = appWidgetId
            return 0
        }
        return target.also { clear() }
    }
}
