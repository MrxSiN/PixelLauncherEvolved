package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

import java.lang.ref.WeakReference
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.function.Consumer

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.core.Invoke
import my.github.MrxSiN.pixellauncherevolved.core.Reflect
import my.github.MrxSiN.pixellauncherevolved.diagnostics.CompatibilityFeature
import my.github.MrxSiN.pixellauncherevolved.feature.apps.AppDrawerList
import my.github.MrxSiN.pixellauncherevolved.feature.apps.AppIconCheckmark
import my.github.MrxSiN.pixellauncherevolved.feature.apps.HideAppsSelection
import my.github.MrxSiN.pixellauncherevolved.feature.apps.SharedPreferencesHiddenAppsStore
import my.github.MrxSiN.pixellauncherevolved.focus.ModeOverrides
import my.github.MrxSiN.pixellauncherevolved.hook.FeatureContext
import my.github.MrxSiN.pixellauncherevolved.hook.LauncherFeature
import my.github.MrxSiN.pixellauncherevolved.settings.LauncherSettings
import my.github.MrxSiN.pixellauncherevolved.settings.SettingsSource

/**
 * Selects several apps in the drawer and acts on them together.
 *
 * ```
 * PopupContainerWithArrow.showComposePopup(int, List)   a drawer app's menu gets a Select row
 * BubbleTextView.onDraw(Canvas)                         selecting: the tick ([AppIconCheckmark])
 * View.performClick / performLongClick                  selecting: a tap picks instead of opening
 * View.onInitializeAccessibilityNodeInfo                selecting: the icon says whether it is picked
 * QuickstepLauncher.onStateSetEnd                       leaving the drawer ends it
 * Launcher.onResume / onNewIntent                       the next uninstall dialog; Home stops the rest
 * Launcher.addToWorkspace(ItemInfo, boolean, Consumer)  the launcher's own "Add to home screen"
 * ```
 *
 * Adding goes through the launcher's accessibility add, one app at a time, the next once the
 * launcher says the last is placed. Uninstalling opens the system's own confirmation per app and
 * never removes anything itself. Nothing writes the launcher's database. Outside selection mode
 * each hook is one field read.
 */
class DrawerSelectFeature : LauncherFeature {

    override val compatibility = CompatibilityFeature.DRAWER_ORGANIZATION

    override val id: String = "app_drawer_select"

    override fun isEnabled(settings: SettingsSource): Boolean = true

    override fun install(context: FeatureContext) {
        val strings = context.moduleResources ?: return
        Selecting(context, strings).install()
    }
}

private class Selecting(private val context: FeatureContext, private val strings: Resources) {

    /** Selection mode while it lasts. */
    private class Mode(val activity: Activity, val bar: DrawerSelectBar, val back: OnBackInvokedCallback) {
        val apps = AppSelection<UserHandle, ComponentName, Any>()
        var menu: DrawerChipMenu? = null
        var padded: WeakReference<View>? = null
        var padding = 0
    }

    private class Uninstall(val packageName: String, val user: UserHandle)

    private var mode: Mode? = null
    private val main = Handler(Looper.getMainLooper())

    private val appInfo = requireNotNull(context.findClass(APP_INFO))
    private val launcherClass = requireNotNull(context.findClass(LAUNCHER))
    private val component: Field = Reflect.declaredField(appInfo, "componentName")
    private val userOf: Field = Reflect.declaredField(requireNotNull(context.findClass(ITEM_INFO)), "user")
    private val launcherApps = context.appContext.getSystemService(LauncherApps::class.java)
    private val modulePackage = context.xposed.moduleApplicationInfo.packageName

    private var uninstaller = WeakReference<Activity>(null)
    private val uninstalls: StepQueue<Uninstall> = StepQueue { app ->
        runCatching {
            requireNotNull(uninstaller.get()).startActivity(
                Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.packageName, null)).putExtra(Intent.EXTRA_USER, app.user),
            )
        }.onFailure {
            context.logger.warn("App drawer: the uninstall confirmation could not be opened", it)
            stopUninstalls()
        }
    }

    // A function, so the queue's own step can name it.
    private fun stopUninstalls() = uninstalls.cancel()

    fun install() {
        val icon = requireNotNull(context.findClass(ICON_VIEW))
        val onDraw = requireNotNull(Reflect.method(icon, "onDraw", Canvas::class.java))
        val iconBounds = requireNotNull(Reflect.method(icon, "getIconBounds", Rect::class.java))
        val performClick = requireNotNull(Reflect.method(View::class.java, "performClick"))
        val performLongClick = requireNotNull(Reflect.method(View::class.java, "performLongClick"))
        val describe = Reflect.declaredMethod(View::class.java, "onInitializeAccessibilityNodeInfo", AccessibilityNodeInfo::class.java)
        val state = requireNotNull(context.findClass(LAUNCHER_STATE))
        val allApps = requireNotNull(Reflect.field(state, ALL_APPS)?.get(null))
        val settled = requireNotNull(
            Reflect.method(context.findClass(QUICKSTEP_LAUNCHER) ?: launcherClass, "onStateSetEnd", requireNotNull(context.findClass(BASE_STATE))),
        )
        val checkmark = AppIconCheckmark(context.appContext)
        val bounds = Rect()
        val boundsArgument = arrayOf<Any>(bounds)

        context.xposed.hook(onDraw).intercept { chain ->
            chain.proceed().also {
                val live = mode?.takeIf { it.bar.isAttachedToWindow } ?: return@also
                val view = chain.thisObject as View
                val item = appOf(view) ?: return@also
                runCatching {
                    Invoke.with(iconBounds, view, boundsArgument)
                    checkmark.draw(chain.getArg(0) as Canvas, bounds, live.apps.contains(userOf.get(item) as UserHandle, component.get(item) as ComponentName))
                }
            }
        }
        context.xposed.hook(performClick).intercept { chain ->
            if (mode == null || !toggle(chain.thisObject as View, icon)) chain.proceed() else true
        }
        context.xposed.hook(performLongClick).intercept { chain ->
            if (mode == null || !toggle(chain.thisObject as View, icon)) chain.proceed() else true
        }
        context.xposed.hook(describe).intercept { chain ->
            chain.proceed().also {
                val live = mode ?: return@also
                val view = chain.thisObject as View
                if (!icon.isInstance(view)) return@also
                val item = appOf(view) ?: return@also
                runCatching {
                    val node = chain.getArg(0) as AccessibilityNodeInfo
                    val picked = live.apps.contains(userOf.get(item) as UserHandle, component.get(item) as ComponentName)
                    node.isSelected = picked
                    node.stateDescription = strings.getString(if (picked) R.string.drawer_select_selected else R.string.drawer_select_not_selected)
                }
            }
        }
        context.xposed.hook(settled).intercept { chain ->
            chain.proceed().also { if (mode != null && chain.getArg(0) !== allApps) end() }
        }
        context.hookAfter(launcherClass, "onResume") { launcher, _ ->
            if (uninstalls.running && launcher === uninstaller.get()) main.post { uninstalls.next() }
        }
        context.hookAfter(launcherClass, "onNewIntent", Intent::class.java) { _, _ -> stopUninstalls() }

        installRow(icon)
        context.logger.info("App drawer: several apps can be selected at once")
    }

    /** The drawer's entry [view] shows, or null for anything else (a folder's row is one of this module's). */
    private fun appOf(view: View): Any? {
        val item = view.tag
        if (!appInfo.isInstance(item)) return null
        return item.takeIf { (component.get(item) as ComponentName?)?.packageName.let { it != null && it != modulePackage } }
    }

    private fun isPrivate(user: UserHandle): Boolean =
        user != Process.myUserHandle() && runCatching {
            launcherApps.getLauncherUserInfo(user)?.userType == UserManager.USER_TYPE_PROFILE_PRIVATE
        }.getOrDefault(true)

    /** A tap or long-press while selecting; false when [view] is no drawer app and acts as it always does. */
    private fun toggle(view: View, icon: Class<*>): Boolean {
        val live = mode ?: return false
        // The bar goes with its activity; without it there is no way out, so there is no mode.
        if (!live.bar.isAttachedToWindow) {
            end()
            return false
        }
        if (!icon.isInstance(view)) return false
        val item = appOf(view) ?: return false
        return runCatching {
            val user = userOf.get(item) as UserHandle
            // A private space app is left alone: not picked, and not opened by accident either.
            if (!isPrivate(user)) {
                live.apps.toggle(user, component.get(item) as ComponentName, item)
                view.invalidate()
                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                view.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
                live.bar.show(live.apps.size)
            }
            true
        }.onFailure { context.logger.warn("App drawer: an app could not be selected", it) }.getOrDefault(false)
    }

    // ---- The menu row ------------------------------------------------------------------------

    private fun installRow(icon: Class<*>) {
        val container = requireNotNull(context.findClass("com.android.launcher3.popup.PopupContainerWithArrow"))
        val base = requireNotNull(context.findClass("com.android.launcher3.popup.PopupContainer"))
        val popupItem = requireNotNull(context.findClass("com.android.launcher3.popup.ui.PopupItem"))
        val resourceString = requireNotNull(context.findClass("com.android.launcher3.popup.ui.StringContainer\$ResourceString"))
        val composer = requireNotNull(context.findClass("androidx.compose.runtime.Composer"))
        val show = Reflect.declaredMethod(container, "showComposePopup", Int::class.javaPrimitiveType!!, List::class.java)
        val ownItem = Reflect.declaredField(base, "itemInfo")
        val originalView = Reflect.declaredField(base, "originalView")
        @Suppress("UNCHECKED_CAST")
        val newItem = popupItem.declaredConstructors.single {
            it.parameterTypes.size == 4 && it.parameterTypes[0] == Int::class.javaPrimitiveType
        } as Constructor<Any>
        val actionType = newItem.parameterTypes[2]
        val categoryOf = Reflect.declaredField(popupItem, "category")
        val tick = context.appContext.resources.getIdentifier("ic_done", "drawable", context.appContext.packageName)
        require(tick != 0) { "the launcher has no tick icon" }
        // getText answers for this label by identity, so any string id will do.
        val label = resourceString.getDeclaredConstructor(Int::class.javaPrimitiveType).apply { isAccessible = true }
            .newInstance(android.R.string.selectAll)
        val text = strings.getString(R.string.drawer_select_row)
        context.xposed.hook(Reflect.declaredMethod(resourceString, "getText", composer)).intercept { chain ->
            if (chain.thisObject === label) text else chain.proceed()
        }

        context.xposed.hook(show).intercept { chain ->
            val items = chain.getArg(1) as? List<*>
            val popup = chain.thisObject as View
            val item = ownItem.get(popup)
            val activity = launcherOf(popup.context)
            val source = originalView.get(popup) as? View
            if (items.isNullOrEmpty() || mode != null || activity == null || source == null || HideAppsSelection.isSelecting ||
                !icon.isInstance(source) || !appInfo.isInstance(item) || appOf(source) == null || isPrivate(userOf.get(item) as UserHandle)
            ) {
                return@intercept chain.proceed()
            }
            val row = newItem.newInstance(
                tick,
                label,
                Proxy.newProxyInstance(actionType.classLoader, arrayOf(actionType), action {
                    Reflect.method(popup.javaClass, "close", Boolean::class.javaPrimitiveType!!)?.invoke(popup, true)
                    runCatching { begin(activity, source, icon) }.onFailure {
                        context.logger.warn("App drawer: apps could not be selected", it)
                        end()
                    }
                }),
                categoryOf.get(items.last()),
            )
            chain.proceed(arrayOf(chain.getArg(0), ArrayList<Any?>(items).apply { add(row) }))
        }
    }

    private fun action(run: () -> Unit) = InvocationHandler { proxy, method, args ->
        when (method.name) {
            "equals" -> proxy === args?.get(0)
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "ple_select"
            else -> {
                run()
                null
            }
        }
    }

    private fun launcherOf(from: Context): Activity? {
        var at: Context? = from
        while (at != null && !launcherClass.isInstance(at)) at = (at as? ContextWrapper)?.baseContext
        return at as? Activity
    }

    // ---- The mode ----------------------------------------------------------------------------

    private fun begin(activity: Activity, first: View, icon: Class<*>) {
        stopUninstalls()
        val dragLayer = requireNotNull(Reflect.method(activity.javaClass, "getDragLayer")?.invoke(activity) as? FrameLayout)
        val bar = DrawerSelectBar(dragLayer.context, strings)
        val back = OnBackInvokedCallback { end() }
        bar.close(::end)
        bar.action(R.string.drawer_select_add_home) { addHome(activity) }
        bar.action(R.string.drawer_select_uninstall) { uninstall(activity) }
        bar.action(R.string.drawer_select_hide) { hide(activity) }
        val org = DrawerOrganizationStore(LauncherSettings.preferences(context.appContext)).read(ownMode())
        if (org.folders.isNotEmpty() || org.tabs.isNotEmpty()) bar.action(R.string.drawer_select_group) { pickGroup(it, activity) }

        dragLayer.addView(bar, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        // Set on the parameters the drag layer ends up with: it makes its own from the ones given.
        val density = dragLayer.resources.displayMetrics.density
        val margin = (MARGIN_DP * density).toInt()
        val under = dragLayer.rootWindowInsets?.getInsets(WindowInsets.Type.navigationBars())?.bottom ?: 0
        (bar.layoutParams as FrameLayout.LayoutParams).let {
            it.gravity = Gravity.BOTTOM
            it.setMargins(margin, 0, margin, margin + under)
            bar.layoutParams = it
        }
        activity.onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, back)

        val live = Mode(activity, bar, back)
        mode = live
        bar.show(0)
        toggle(first, icon)
        redraw(dragLayer)
        bar.post { runCatching { makeRoom(live) } }
    }

    /** The list is given room under its last row, so the bar hides none of it. */
    private fun makeRoom(live: Mode) {
        if (mode !== live) return
        val apps = Reflect.method(live.activity.javaClass, "getAppsView")?.invoke(live.activity) ?: return
        val list = Reflect.method(apps.javaClass, "getActiveRecyclerView")?.invoke(apps) as? View ?: return
        live.padded = WeakReference(list)
        live.padding = live.bar.height
        list.setPadding(list.paddingLeft, list.paddingTop, list.paddingRight, list.paddingBottom + live.padding)
    }

    private fun end() {
        val live = mode ?: return
        mode = null
        runCatching {
            live.menu?.dismiss()
            live.activity.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(live.back)
            live.padded?.get()?.let { it.setPadding(it.paddingLeft, it.paddingTop, it.paddingRight, maxOf(0, it.paddingBottom - live.padding)) }
            val parent = live.bar.parent as? ViewGroup ?: return
            parent.removeView(live.bar)
            redraw(parent)
        }.onFailure { context.logger.warn("App drawer: selecting could not be ended cleanly", it) }
    }

    private fun redraw(view: View) {
        view.invalidate()
        if (view is ViewGroup) for (i in 0 until view.childCount) redraw(view.getChildAt(i))
    }

    private fun say(to: Context, text: String) = Toast.makeText(to, text, Toast.LENGTH_LONG).show()

    private fun plural(id: Int, count: Int): String = strings.getQuantityString(id, count, count)

    /** Ends the mode and runs [act] on what was picked. */
    private fun finish(activity: Activity, act: (List<Any>) -> Unit) {
        val picked = mode?.apps?.items().orEmpty()
        end()
        if (picked.isEmpty()) return
        runCatching { act(picked) }.onFailure {
            context.logger.warn("App drawer: the selected apps could not be acted on", it)
            say(activity, strings.getString(R.string.drawer_select_failed))
        }
    }

    // ---- Actions -----------------------------------------------------------------------------

    private fun addHome(activity: Activity) = finish(activity) { picked -> HomeAdd(activity, picked.size).queue.run(picked) }

    /** One run of "Add to home screen": the launcher's members, and how far it has come. */
    private inner class HomeAdd(private val activity: Activity, private val total: Int) {
        private val itemInfo = requireNotNull(context.findClass(ITEM_INFO))
        private val delegate = requireNotNull(Reflect.method(activity.javaClass, "getAccessibilityDelegate")?.invoke(activity))
        private val findSpace = requireNotNull(
            Reflect.method(requireNotNull(context.findClass(A11Y_DELEGATE)), "findSpaceOnWorkspace", itemInfo, IntArray::class.java),
        )
        private val extraPages: Any =
            requireNotNull(Reflect.declaredField(requireNotNull(context.findClass(LAYOUT_MANAGER)), "EXTRA_EMPTY_SCREEN_IDS").get(null))
        private val contains: Method = requireNotNull(Reflect.method(extraPages.javaClass, "contains", Int::class.javaPrimitiveType!!))
        private val add = requireNotNull(
            Reflect.method(activity.javaClass, "addToWorkspace", itemInfo, Boolean::class.javaPrimitiveType!!, Consumer::class.java),
        )
        private var added = 0
        private var step = 0

        val queue: StepQueue<Any> = StepQueue { app ->
            runCatching { place(app) }.onFailure {
                context.logger.warn("App drawer: an app could not be added to the home screen", it)
                done()
            }
        }

        private fun place(app: Any) {
            val mine = ++step
            // Never the drag's extra page: the launcher dies storing an item on it.
            val screen = findSpace.invoke(delegate, app, IntArray(2)) as Int
            if (screen < 0 || contains.invoke(extraPages, screen) == true) return done()
            val timeout = Runnable { if (mine == step) done() }
            main.postDelayed(timeout, ADD_TIMEOUT_MS)
            add.invoke(activity, app, false, Consumer<Any?> { placed ->
                main.post {
                    if (mine != step || !queue.running) return@post
                    main.removeCallbacks(timeout)
                    if (placed != true) return@post done()
                    added++
                    queue.next()
                    if (!queue.running) done()
                }
            })
        }

        private fun done() {
            step++
            queue.cancel()
            say(activity, if (added == total) plural(R.plurals.drawer_select_added, added) else strings.getString(R.string.drawer_select_added_some, added, total))
        }
    }

    private fun uninstall(activity: Activity) = finish(activity) { picked ->
        val apps = picked.map { Uninstall((component.get(it) as ComponentName).packageName, userOf.get(it) as UserHandle) }
            .distinctBy { it.packageName to it.user }
        val (system, removable) = apps.partition {
            runCatching { launcherApps.getApplicationInfo(it.packageName, 0, it.user).flags and ApplicationInfo.FLAG_SYSTEM != 0 }
                .getOrDefault(true)
        }
        if (system.isNotEmpty()) say(activity, plural(R.plurals.drawer_select_system_skipped, system.size))
        uninstaller = WeakReference(activity)
        uninstalls.run(removable)
    }

    private fun hide(activity: Activity) = finish(activity) { picked ->
        val preferences = LauncherSettings.preferences(context.appContext)
        val store = SharedPreferencesHiddenAppsStore(preferences)
        val names = picked.mapTo(HashSet()) { (component.get(it) as ComponentName).packageName }
        store.hide(store.hidden() + names)
        AppDrawerList.rebuild()
        say(activity, plural(R.plurals.drawer_select_hidden, names.size))
    }

    private fun ownMode(): String? {
        val id = ModeOverrides.drawerOrganizationMode ?: return null
        return id.takeIf { !DrawerOrganizationStore(LauncherSettings.preferences(context.appContext)).read(it).isEmpty }
    }

    /** A menu over the button with every folder and tab; only the person's own apps go in one. */
    private fun pickGroup(anchor: View, activity: Activity) {
        val live = mode ?: return
        val editor = DrawerEditor(LauncherSettings.preferences(context.appContext), ownMode())
        val org = editor.current()
        fun entry(name: String, change: (DrawerOrganization, List<String>) -> DrawerOrganization) =
            DrawerChipMenu.Action(R.drawable.ic_drawer_menu_add, name, run = {
                finish(activity) { picked ->
                    val me = Process.myUserHandle()
                    val names = picked.filter { userOf.get(it) == me }.map { (component.get(it) as ComponentName).packageName }.distinct()
                    if (names.size < picked.size) say(activity, strings.getString(R.string.drawer_select_own_only))
                    if (names.isNotEmpty()) {
                        editor.update { change(it, names) }
                        AppDrawerList.rebuild()
                    }
                }
            })
        val entries = org.folders.map { folder ->
            entry(strings.getString(R.string.drawer_select_folder, folder.name)) { now, names ->
                val held = now.folders.firstOrNull { it.id == folder.id }?.apps.orEmpty()
                DrawerOrganizationEdits.setFolderApps(now, folder.id, held + names, installed = null)
            }
        } + org.tabs.map { tab ->
            entry(strings.getString(R.string.drawer_select_tab, tab.name)) { now, names ->
                val held = now.tabs.firstOrNull { it.id == tab.id }?.apps.orEmpty()
                DrawerOrganizationEdits.setTabApps(now, tab.id, held + names, installed = null)
            }
        }
        if (entries.isEmpty()) return
        live.menu?.dismiss()
        live.menu = DrawerChipMenu(anchor, strings).also {
            it.show(DrawerChipMenu.Spec(strings.getString(R.string.drawer_select_group), plural(R.plurals.drawer_select_count, live.apps.size), emptyList(), entries))
        }
    }

    private companion object {
        const val ICON_VIEW = "com.android.launcher3.BubbleTextView"
        const val ITEM_INFO = "com.android.launcher3.model.data.ItemInfo"
        const val APP_INFO = "com.android.launcher3.model.data.AppInfo"
        const val LAUNCHER = "com.android.launcher3.Launcher"
        const val QUICKSTEP_LAUNCHER = "com.android.launcher3.uioverrides.QuickstepLauncher"
        const val LAUNCHER_STATE = "com.android.launcher3.LauncherState"
        const val BASE_STATE = "com.android.launcher3.statemanager.BaseState"
        const val A11Y_DELEGATE = "com.android.launcher3.accessibility.LauncherAccessibilityDelegate"
        const val LAYOUT_MANAGER = "com.android.launcher3.WorkspaceLayoutManager"
        const val ALL_APPS = "ALL_APPS"
        const val MARGIN_DP = 12

        /** Longest wait for the launcher to say an app is placed (it animates home first). */
        const val ADD_TIMEOUT_MS = 5_000L
    }
}
