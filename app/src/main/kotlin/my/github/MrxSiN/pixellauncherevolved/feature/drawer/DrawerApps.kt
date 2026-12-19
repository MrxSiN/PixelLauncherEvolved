package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.content.Context
import android.graphics.drawable.Drawable

import java.util.concurrent.Executor
import java.util.concurrent.Executors

import my.github.MrxSiN.pixellauncherevolved.core.Logger
import my.github.MrxSiN.pixellauncherevolved.feature.settings.activityOrNull
import my.github.MrxSiN.pixellauncherevolved.icons.LaunchableApps

/** One app the pickers and the manual order list, by package as an organization names it. */
internal class DrawerApp(val packageName: String, val label: String, private val icon: Drawable?) {

    /**
     * A drawable of its own for one view: a [Drawable] is told its bounds by the view that shows
     * it, so one instance cannot sit in two views at different sizes.
     */
    fun newIcon(): Drawable? = icon?.constantState?.newDrawable()?.mutate() ?: icon
}

/**
 * The apps the launcher can start, once, for the screens of Organize apps.
 *
 * The list is the launcher's own (`LauncherApps`, which the drawer is built from), one entry per
 * package, by label. It is a Binder call per profile and an icon read per app, so it is made on a
 * worker and handed back on the main thread; nothing is read while a frame is drawn.
 */
internal object DrawerApps {

    private val worker: Executor by lazy {
        Executors.newSingleThreadExecutor { Thread(it, "ple-drawer-apps").apply { isDaemon = true } }
    }

    /** Calls [then] on the main thread with the apps, unless [context]'s screen has gone by then. */
    fun load(context: Context, logger: Logger, then: (List<DrawerApp>) -> Unit) {
        worker.execute {
            val apps = runCatching {
                val seen = HashSet<String>()
                LaunchableApps.of(context)
                    .filter { seen.add(it.packageName) }
                    .map { app -> DrawerApp(app.packageName, app.label, runCatching { app.info.getBadgedIcon(0) }.getOrNull()) }
            }.onFailure { logger.warn("Organize apps: the apps could not be listed", it) }.getOrDefault(emptyList())
            context.mainExecutor.execute {
                val activity = context.activityOrNull()
                if (activity == null || !(activity.isFinishing || activity.isDestroyed)) then(apps)
            }
        }
    }
}
