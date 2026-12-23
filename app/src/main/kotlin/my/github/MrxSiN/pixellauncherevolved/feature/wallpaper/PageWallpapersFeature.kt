package my.github.MrxSiN.pixellauncherevolved.feature.wallpaper

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup

import java.lang.reflect.Field
import java.lang.reflect.Method

import my.github.MrxSiN.pixellauncherevolved.catalog.Settings
import my.github.MrxSiN.pixellauncherevolved.core.Reflect
import my.github.MrxSiN.pixellauncherevolved.diagnostics.CompatibilityFeature
import my.github.MrxSiN.pixellauncherevolved.focus.ModeOverrides
import my.github.MrxSiN.pixellauncherevolved.focus.SharedPreferencesFocusStore
import my.github.MrxSiN.pixellauncherevolved.hook.FeatureContext
import my.github.MrxSiN.pixellauncherevolved.hook.ToggleFeature
import my.github.MrxSiN.pixellauncherevolved.settings.LauncherSettings
import my.github.MrxSiN.pixellauncherevolved.wallpaper.PageWallpaperStore
import my.github.MrxSiN.pixellauncherevolved.wallpaper.WallpaperSpec

/**
 * A picture of its own behind each home screen, or for each Mode, drawn by the
 * launcher between the system wallpaper and its icons ([PageWallpaperLayers]).
 * The system wallpaper, the lock screen and the system's colours are never
 * written.
 *
 * ```
 * com.android.launcher3.Workspace
 *   protected void onScrollChanged(int, int, int, int)   // the pages moving
 *   int getScreenIdForPageIndex(int)                     // which page is which
 * com.android.launcher3.Launcher.mWorkspace
 * ```
 *
 * Everything else is the framework's: the activity's lifecycle says when the
 * window surface may be new, and the preference file says when an assignment
 * changed.
 */
class PageWallpapersFeature : ToggleFeature(Settings.HOME_PAGE_WALLPAPERS), SharedPreferences.OnSharedPreferenceChangeListener {

    override val compatibility = CompatibilityFeature.PAGE_WALLPAPERS

    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** Reads the assignments again, once however many of them changed together. */
    private var reload: Runnable? = null

    /** Is anything assigned? The one thing the scroll hook asks first. */
    @Volatile
    private var active = false

    private var assigned = AssignedWallpapers()
    private var home: PageWallpaperHome? = null

    override fun install(context: FeatureContext) {
        val launcher = context.findClass(LAUNCHER)
        val workspace = context.findClass(WORKSPACE)
        val workspaceField = launcher?.let { Reflect.field(it, WORKSPACE_FIELD) }
        val screenIdAt = workspace?.let { Reflect.method(it, SCREEN_ID_AT, Int::class.javaPrimitiveType!!) }
        val scrolled = workspace?.let { type -> Reflect.declared(type, SCROLLED) { it.parameterTypes.size == 4 } }
        val application = context.appContext.applicationContext as? Application
        if (launcher == null || workspaceField == null || screenIdAt == null || scrolled == null || application == null) {
            context.logger.warn("The launcher's home screen pages are unavailable; wallpapers per screen are not installed")
            return
        }

        context.xposed.hook(scrolled).intercept { chain ->
            if (!active) return@intercept chain.proceed()
            val result = chain.proceed()
            val shown = home
            if (shown != null && chain.thisObject === shown.workspace) shown.onScroll()
            result
        }

        val preferences = LauncherSettings.preferences(context.appContext)
        reload = Runnable {
            runCatching { reload(context, preferences) }
                .onFailure { context.logger.warn("The home screen wallpapers could not be read", it) }
        }
        // This feature itself, which its hook keeps: the preference file holds its listeners weakly,
        // and a listener only kept in a field nothing reads is dropped by R8.
        preferences.registerOnSharedPreferenceChangeListener(this)
        ModeOverrides.onWallpaperChanged = ::reloadSoon

        watch(application, launcher, workspaceField, screenIdAt, context)
        reloadSoon()
        context.logger.info("Home screen wallpapers ready")
    }

    override fun onSharedPreferenceChanged(preferences: SharedPreferences?, key: String?) {
        if (key == null || key == toggle.key || WATCHED.any(key::startsWith)) reloadSoon()
    }

    private fun reloadSoon() {
        val reload = reload ?: return
        main.removeCallbacks(reload)
        main.post(reload)
    }

    private fun reload(context: FeatureContext, preferences: SharedPreferences) {
        assigned = if (context.settings[toggle]) {
            AssignedWallpapers(
                pages = PageWallpaperStore(preferences).pages(),
                modePages = SharedPreferencesFocusStore(preferences).assignments().values.flatten().toSet(),
                mode = WallpaperSpec.decode(ModeOverrides.wallpaper),
            )
        } else {
            AssignedWallpapers()
        }
        active = !assigned.isEmpty
        home?.update(assigned)
        // Ready before a settings page asks for them, so its previews are right the first time.
        if (context.settings[toggle]) {
            val store = PageWallpaperStore(preferences)
            (store.pages().values + store.modes().values).forEach { PageWallpaperPictures.thumb(context.appContext, it) }
        }
    }

    private fun watch(
        application: Application,
        launcher: Class<*>,
        workspaceField: Field,
        screenIdAt: Method,
        context: FeatureContext,
    ) {
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private fun shown(activity: Activity) {
                if (!launcher.isInstance(activity)) return
                runCatching {
                    var current = home
                    if (current?.activity !== activity) {
                        val workspace = workspaceField.get(activity) as? ViewGroup ?: return
                        current?.destroy()
                        current = PageWallpaperHome(activity, workspace, screenIdAt, context.logger)
                        home = current
                        current.update(assigned)
                    }
                    current?.reattach()
                }.onFailure { context.logger.warn("The home screen wallpapers could not reach the launcher", it) }
            }

            override fun onActivityStarted(activity: Activity) = shown(activity)
            override fun onActivityResumed(activity: Activity) = shown(activity)
            override fun onActivityDestroyed(activity: Activity) {
                if (home?.activity !== activity) return
                home?.destroy()
                home = null
            }

            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        })
        application.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                // The launcher hidden behind an app (UI hidden) comes straight back, so keeps its pictures.
                if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) home?.trim()
            }

            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() {
                home?.trim()
            }
        })
    }

    private companion object {
        const val LAUNCHER = "com.android.launcher3.Launcher"
        const val WORKSPACE = "com.android.launcher3.Workspace"
        const val WORKSPACE_FIELD = "mWorkspace"
        const val SCROLLED = "onScrollChanged"
        const val SCREEN_ID_AT = "getScreenIdForPageIndex"

        /** Assignments, and which pages are a Mode's, which decides whose picture a page shows. */
        val WATCHED = listOf(PageWallpaperStore.PAGE, PageWallpaperStore.MODE, "focus_pages_")
    }
}
