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
import android.graphics.drawable.Drawable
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
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import android.window.BackEvent
import android.window.OnBackAnimationCallback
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
 * Selects several apps in the drawer, acts on them together, and drags them home
 * ([DrawerSelectDrag]). The marks are [DrawerSelectMarks], the bar [DrawerSelectBar].
 *
 * ```
 * PopupContainerWithArrow.showComposePopup(int, List)   a drawer app's menu gets a Select row
 * BubbleTextView.onDraw(Canvas)                         selecting: the tick ([AppIconCheckmark])
 * View.performClick / performLongClick                  selecting: a tap picks, a long press lifts to drag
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
    private class Mode(val activity: Activity, val layer: FrameLayout, val bar: DrawerSelectBar, val marks: DrawerSelectMarks, val back: OnBackAnimationCallback) {
        val apps get() = marks.apps
        var menu: DrawerChipMenu? = null
        var padded: WeakReference<View>? = null
        var padding = 0
    }

    private class Uninstall(val packageName: String, val user: UserHandle)

    private var mode: Mode? = null

    /** What the icons draw: the mode's, and after it until they have left. */
    private var marks: DrawerSelectMarks? = null
    private var drag: DrawerSelectDrag? = null
    private lateinit var checkmark: AppIconCheckmark
    private lateinit var iconClass: Class<*>
    private lateinit var iconBoundsOf: Method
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
        checkmark = AppIconCheckmark(context.appContext)
        iconClass = icon
        iconBoundsOf = iconBounds
        val bounds = Rect()
        val boundsArgument = arrayOf<Any>(bounds)

        context.xposed.hook(onDraw).intercept { chain ->
            val shown = marks ?: return@intercept chain.proceed()
            val view = chain.thisObject as View
            val canvas = chain.getArg(0) as Canvas
            var saved = NOT_MARKED
            if (shown.bar.isAttachedToWindow) {
                try {
                    val item = appOf(view)
                    if (item != null) {
                        Invoke.with(iconBounds, view, boundsArgument)
                        saved = shown.before(view, canvas, bounds, userOf.get(item) as UserHandle, component.get(item) as ComponentName)
                    }
                } catch (failed: Exception) {
                    marks = null
                    context.logger.warn("App drawer: the selection marks could not be drawn", failed)
                }
            }
            val result = chain.proceed()
            if (saved != NOT_MARKED) shown.after(canvas, bounds, saved)
            result
        }
        context.xposed.hook(performClick).intercept { chain ->
            if (mode == null || !toggle(chain.thisObject as View)) chain.proceed() else true
        }
        context.xposed.hook(performLongClick).intercept { chain ->
            if (mode == null || !hold(chain.thisObject as View)) chain.proceed() else true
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
            chain.proceed().also { if (mode != null && chain.getArg(0) !== allApps) end(animate = false) }
        }
        context.hookAfter(launcherClass, "onResume") { launcher, _ ->
            if (uninstalls.running && launcher === uninstaller.get()) main.post { uninstalls.next() }
        }
        context.hookAfter(launcherClass, "onNewIntent", Intent::class.java) { _, _ -> stopUninstalls() }

        installRow(icon)
        drag = runCatching { DrawerSelectDrag(context, strings).also { it.install() } }
            .onFailure { context.logger.warn("App drawer: picked apps cannot be dragged to the home screen in this launcher", it) }
            .getOrNull()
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

    /** A tap while selecting; false when [view] is no drawer app and acts as it always does. */
    private fun toggle(view: View): Boolean {
        val live = mode ?: return false
        // The bar goes with its activity; without it there is no way out, so there is no mode.
        if (!live.bar.isAttachedToWindow) {
            end(animate = false)
            return false
        }
        if (!iconClass.isInstance(view)) return false
        val item = appOf(view) ?: return false
        return runCatching {
            val user = userOf.get(item) as UserHandle
            // A private space app is left alone: not picked, and not opened by accident either.
            if (!isPrivate(user)) {
                val rect = iconRect(view)
                val art = (view as TextView).compoundDrawables[1]?.let { with(DrawerSelectMotion) { it.copy() } }
                val picked = live.marks.toggle(item, user, component.get(item) as ComponentName, art, rect.width())
                view.invalidate()
                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                view.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
                showCount(live)
                if (art != null && live.bar.pile.isLaidOut) {
                    val pile = pileSlot(live)
                    DrawerSelectMotion.fly(live.layer, art, if (picked) rect else pile, if (picked) pile else rect, fade = !picked)
                }
            }
            true
        }.onFailure { context.logger.warn("App drawer: an app could not be selected", it) }.getOrDefault(false)
    }

    /**
     * A long press while selecting: picks an app not yet picked, and lifts all picked, to be dragged
     * if the finger moves. Without a drag (no finger down, or a launcher it cannot be made in) it
     * picks or drops as a tap does.
     */
    private fun hold(view: View): Boolean {
        val live = mode ?: return false
        if (!iconClass.isInstance(view)) return false
        val item = appOf(view) ?: return false
        return runCatching {
            val user = userOf.get(item) as UserHandle
            val name = component.get(item) as ComponentName
            val was = live.apps.contains(user, name)
            if (!was && !toggle(view)) return false
            val pressed = live.marks.picked().firstOrNull { it.user == user && it.component == name }
            val lifted = pressed != null && lift(live, pressed)
            if (lifted) view.isPressed = false else if (was) toggle(view)
            true
        }.onFailure { context.logger.warn("App drawer: a long press while selecting failed", it) }.getOrDefault(false)
    }

    private fun lift(live: Mode, dragged: DrawerPick): Boolean {
        val dragging = drag ?: return false
        val icons = pickedIcons(live).map { (_, art, rect) -> art to rect }
        return dragging.lift(live.activity, live.layer, dragged, live.marks.picked(), icons) { end() }
    }

    private fun showCount(live: Mode) = live.bar.show(live.apps.size, live.marks.picked().takeLast(PILE).mapNotNull { it.icon })

    /** Where [view]'s icon is on screen. */
    private fun iconRect(view: View): Rect {
        val rect = Rect()
        iconBoundsOf.invoke(view, rect)
        val at = IntArray(2).also(view::getLocationOnScreen)
        rect.offset(at[0], at[1])
        return rect
    }

    /** Where the pile's newest icon rests on screen, the bar in its place. */
    private fun pileSlot(live: Mode): Rect {
        val pile = live.bar.pile
        val at = IntArray(2).also(pile::getLocationOnScreen)
        val size = pile.height * 4 / 5
        val left = at[0] + maxOf(0, pile.width - size)
        val top = at[1] - live.bar.translationY.toInt()
        return Rect(left, top, left + size, top + size)
    }

    /** The first view under [root] on screen that [wanted] takes. */
    private fun findShown(root: View, wanted: (View) -> Boolean): View? {
        if (!root.isShown) return null
        if (wanted(root)) return root
        if (root is ViewGroup) for (i in 0 until root.childCount) findShown(root.getChildAt(i), wanted)?.let { return it }
        return null
    }

    /** The picked apps whose icons are on screen: the pick, its icon and where that is. */
    private fun pickedIcons(live: Mode): List<Triple<DrawerPick, Drawable, Rect>> {
        val waiting = live.marks.picked().associateByTo(HashMap()) { it.user to it.component }
        val found = ArrayList<Triple<DrawerPick, Drawable, Rect>>()
        val visible = Rect()
        // Never true, so every view is visited.
        findShown(live.layer) { view ->
            val item = if (iconClass.isInstance(view) && view.getGlobalVisibleRect(visible)) appOf(view) else null
            if (item != null) {
                val pick = waiting.remove(userOf.get(item) as UserHandle to component.get(item) as ComponentName)
                if (pick?.icon != null) found += Triple(pick, pick.icon, iconRect(view))
            }
            false
        }
        return found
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
                    runCatching { begin(activity, source) }.onFailure {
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

    private fun begin(activity: Activity, first: View) {
        stopUninstalls()
        val dragLayer = requireNotNull(Reflect.method(activity.javaClass, "getDragLayer")?.invoke(activity) as? FrameLayout)
        val bar = DrawerSelectBar(dragLayer.context, strings)
        val back = object : OnBackAnimationCallback {
            override fun onBackProgressed(backEvent: BackEvent) = bar.follow(backEvent.progress)
            override fun onBackCancelled() = bar.follow(0f)
            override fun onBackInvoked() = end()
        }
        bar.close { end() }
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

        val live = Mode(activity, dragLayer, bar, DrawerSelectMarks(checkmark, bar, first), back)
        mode = live
        marks = live.marks
        showCount(live)
        toggle(first)
        redraw(dragLayer)
        bar.enter()
        bar.pile.setOnLongClickListener {
            val newest = mode?.marks?.picked()?.lastOrNull()
            mode === live && newest != null && lift(live, newest)
        }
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

    private fun end(animate: Boolean = true) {
        val live = mode ?: return
        mode = null
        val fast = !animate || !DrawerSelectMotion.animated
        runCatching {
            live.menu?.dismiss()
            live.activity.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(live.back)
            live.padded?.get()?.let { it.setPadding(it.paddingLeft, it.paddingTop, it.paddingRight, maxOf(0, it.paddingBottom - live.padding)) }
            val leaving = live.marks
            if (fast) {
                marks = null
            } else {
                leaving.leave()
                main.postDelayed({
                    if (marks === leaving) {
                        marks = null
                        redraw(live.layer)
                    }
                }, DrawerSelectMarks.EXIT_MS)
            }
            live.bar.leave(!fast) { live.layer.removeView(live.bar) }
            redraw(live.layer)
        }.onFailure {
            marks = null
            (live.bar.parent as? ViewGroup)?.removeView(live.bar)
            context.logger.warn("App drawer: selecting could not be ended cleanly", it)
        }
    }

    /** The icons alone: they are all that carries marks. */
    private fun redraw(view: View) {
        if (iconClass.isInstance(view)) view.invalidate()
        if (view is ViewGroup) for (i in 0 until view.childCount) redraw(view.getChildAt(i))
    }

    private fun say(to: Context, text: String) = Toast.makeText(to, text, Toast.LENGTH_LONG).show()

    private fun plural(id: Int, count: Int): String = strings.getQuantityString(id, count, count)

    /** Ends the mode and runs [act] on what was picked. */
    private fun finish(activity: Activity, act: (List<Any>) -> Unit) {
        val picked = mode?.marks?.picked()?.map { it.app }.orEmpty()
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

    private fun hide(activity: Activity) {
        mode?.marks?.vanish()
        finish(activity) { picked ->
            val store = SharedPreferencesHiddenAppsStore(LauncherSettings.preferences(context.appContext))
            val names = picked.mapTo(HashSet()) { (component.get(it) as ComponentName).packageName }
            // Stored at once; only the list's rebuild waits for the icons to shrink away.
            store.hide(store.hidden() + names)
            if (DrawerSelectMotion.animated) main.postDelayed(AppDrawerList::rebuild, DrawerSelectMarks.VANISH_MS) else AppDrawerList.rebuild()
            say(activity, plural(R.plurals.drawer_select_hidden, names.size))
        }
    }

    /** Ghosts of the picked icons fly into [target], which gives a small bounce. */
    private fun flyInto(live: Mode, anchor: View, target: (View) -> View?): () -> Unit {
        val icons = pickedIcons(live)
        val into = target(live.layer) ?: anchor
        val rect = if (iconClass.isInstance(into)) iconRect(into) else Rect().also {
            val at = IntArray(2).also(into::getLocationOnScreen)
            val half = minOf(into.width, into.height) / 2
            it.set(at[0] + into.width / 2 - half, at[1] + into.height / 2 - half, at[0] + into.width / 2 + half, at[1] + into.height / 2 + half)
        }
        return {
            icons.take(FLIGHTS).forEachIndexed { i, (_, art, from) ->
                DrawerSelectMotion.fly(live.layer, art, from, rect, delay = i * FLIGHT_STAGGER_MS, fade = true)
            }
            if (into !== anchor) main.postDelayed({ DrawerSelectMotion.bounce(into) }, DrawerSelectMotion.FLY_MS)
        }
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
        fun entry(name: String, target: (View) -> View?, change: (DrawerOrganization, List<String>) -> DrawerOrganization) =
            DrawerChipMenu.Action(R.drawable.ic_drawer_menu_add, name, run = {
                val flight = runCatching { mode?.let { flyInto(it, anchor, target) } }.getOrNull()
                finish(activity) { picked ->
                    val me = Process.myUserHandle()
                    val names = picked.filter { userOf.get(it) == me }.map { (component.get(it) as ComponentName).packageName }.distinct()
                    if (names.size < picked.size) say(activity, strings.getString(R.string.drawer_select_own_only))
                    if (names.isNotEmpty()) {
                        editor.update { change(it, names) }
                        AppDrawerList.rebuild()
                        flight?.let { runCatching(it) }
                    }
                }
            })
        val entries = org.folders.map { folder ->
            val row = "drawer.folder.${folder.id}"
            entry(strings.getString(R.string.drawer_select_folder, folder.name), { layer ->
                findShown(layer) { appInfo.isInstance(it.tag) && (component.get(it.tag) as ComponentName?)?.className == row }
            }) { now, names ->
                val held = now.folders.firstOrNull { it.id == folder.id }?.apps.orEmpty()
                DrawerOrganizationEdits.setFolderApps(now, folder.id, held + names, installed = null)
            }
        } + org.tabs.map { tab ->
            entry(strings.getString(R.string.drawer_select_tab, tab.name), { layer ->
                (findShown(layer) { it is DrawerChipBar } as DrawerChipBar?)?.chip(tab.id)
            }) { now, names ->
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
        const val NOT_MARKED = -1

        /** Icons shown in the bar's pile, and ghosts flown into a folder or tab. */
        const val PILE = 4
        const val FLIGHTS = 8
        const val FLIGHT_STAGGER_MS = 30L

        /** Longest wait for the launcher to say an app is placed (it animates home first). */
        const val ADD_TIMEOUT_MS = 5_000L
    }
}
