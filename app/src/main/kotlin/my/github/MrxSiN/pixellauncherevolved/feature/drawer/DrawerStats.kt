package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

import java.util.concurrent.Executors

import my.github.MrxSiN.pixellauncherevolved.core.Logger

/**
 * Install times, app categories and recent use, each read off the main thread and kept.
 *
 * Only a list build asks (never a bind), and only for what the organization uses: install times
 * for [DrawerSort.INSTALLED], use for [DrawerSort.USAGE], categories for smart tabs. A build that
 * finds a snapshot missing or stale starts a read on [worker] and goes on with what it has (an
 * app with nothing known ties, and keeps the launcher's order); when the read lands, [onLoaded]
 * is told on the main thread so the list is built again. The install snapshot is read again
 * when an app it lacks turns up; use when it is older than [USAGE_TTL_MS] and the launcher was
 * resumed since ([onResume]).
 *
 * The maps are swapped whole on the main thread, so the main thread never sees one half-filled.
 */
internal class DrawerStats(
    private val context: Context,
    private val logger: Logger,
    private val onLoaded: () -> Unit,
) : DrawerSignals {

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "ple-drawer-stats").apply { isDaemon = true } }
    private val main = Handler(Looper.getMainLooper())

    private var installed: HashMap<String, Long>? = null
    private var categories: HashMap<String, Int> = HashMap()
    private var installedLoading = false
    /** Packages a finished read did not find either; not asked for again until the next read. */
    private var installedMissed: Set<String> = emptySet()
    private var used: Map<String, Long> = emptyMap()
    private var usedAt = 0L
    private var usedStale = true
    private var usedLoading = false
    private var usageLogged = false

    /** Whether recent use could be read at the last finished read; true until one says otherwise. */
    var usageAvailable = true
        private set

    override fun installedAt(packageName: String): Long = installed?.get(packageName) ?: 0L

    override fun usedFor(packageName: String): Long = used[packageName] ?: 0L

    fun categoryOf(packageName: String): Int = categories[packageName] ?: ApplicationInfo.CATEGORY_UNDEFINED

    /** Starts a read of install times and categories when one of [packages] is not in the snapshot yet. */
    fun ensureInstalled(packages: Collection<String>) {
        if (installedLoading) return
        val known = installed
        if (known != null && packages.all { it in known || it in installedMissed }) return
        installedLoading = true
        worker.execute {
            val read = runCatching {
                val times = HashMap<String, Long>()
                val kinds = HashMap<String, Int>()
                for (info in context.packageManager.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))) {
                    times[info.packageName] = info.firstInstallTime
                    info.applicationInfo?.let { kinds[info.packageName] = it.category }
                }
                times to kinds
            }.onFailure { logger.warn("App drawer: install times could not be read; apps keep the launcher's order", it) }.getOrNull()
            main.post {
                installedLoading = false
                installed = read?.first ?: installed ?: HashMap()
                if (read != null) categories = read.second
                installedMissed = packages.filterTo(HashSet()) { it !in installed!! }
                onLoaded()
            }
        }
    }

    /** Starts a read of use of the last [DAYS] days when it is stale; sets [usageAvailable] false (and logs once) when the launcher may not. */
    fun ensureUsage() {
        val now = SystemClock.elapsedRealtime()
        if (usedLoading || (!usedStale && now - usedAt < USAGE_TTL_MS)) return
        usedStale = false
        usedAt = now
        usedLoading = true
        worker.execute {
            val read = runCatching {
                val manager = context.getSystemService(UsageStatsManager::class.java)
                val end = System.currentTimeMillis()
                manager.queryAndAggregateUsageStats(end - DAYS * DAY_MS, end).mapValues { it.value.totalTimeInForeground }
            }.onFailure {
                if (!usageLogged) logger.warn("App drawer: recent use cannot be read; sorting by use falls back to A to Z", it)
                usageLogged = true
            }.getOrNull()
            main.post {
                usedLoading = false
                val available = !read.isNullOrEmpty()
                if (!available && !usageLogged) {
                    usageLogged = true
                    logger.warn("App drawer: the launcher has no usage access; sorting by use falls back to A to Z")
                }
                val changed = available != usageAvailable || (read != null && read != used)
                usageAvailable = available
                if (read != null) used = read
                if (changed) onLoaded()
            }
        }
    }

    /** The launcher came back to the front: use may have changed, so it is read again when old; a change builds the list again. */
    fun onResume(sortedByUse: Boolean) {
        if (!sortedByUse || SystemClock.elapsedRealtime() - usedAt < RESUME_MIN_MS) return
        usedStale = true
        ensureUsage()
    }

    private companion object {
        const val DAYS = 14L
        const val DAY_MS = 24L * 60 * 60 * 1000
        const val USAGE_TTL_MS = 10L * 60 * 1000
        const val RESUME_MIN_MS = 5L * 60 * 1000
    }
}
