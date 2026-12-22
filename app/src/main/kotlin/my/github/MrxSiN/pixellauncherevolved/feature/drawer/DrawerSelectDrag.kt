package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.app.Activity
import android.content.Context
import android.content.res.Resources
import android.graphics.Point
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.Toast

import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.core.Reflect
import my.github.MrxSiN.pixellauncherevolved.hook.FeatureContext

/**
 * Drags every picked app out of the drawer.
 *
 * The drag is the launcher's own, of one app: the launcher shows the home screen, pages it, and
 * places that app. The others follow only where a drop hook saw it land.
 *
 * ```
 * BaseDragLayer.mTouchDispatchState            is a finger down
 * DragController.startDrag(..., DragOptions)   the launcher's drag of the pressed app's AppInfo, held in
 *   DragOptions.preDragCondition               pre-drag until the finger moves; let go, and nothing happened
 * Workspace.onDrop                             DragObject.dragInfo is now the placed item: a cell or the dock
 * FolderIcon.onDrop(ItemInfo, DragObject, ...) / Folder.onDrop   it went into a folder, new or not
 * DragController.callOnDragEnd                 the drag is over; place the others
 * SecondaryDropTarget.supportsDrop             no Uninstall for a drag of several
 * AppInfo.makeWorkspaceItem, ItemInflater.inflateItem, ModelWriter.addItemToDatabase,
 * Workspace.addInScreenFromBind                each other app, as the launcher adds and binds one
 * ```
 *
 * The others take the free cells after the drop on its page, in reading order, then where the
 * launcher's `findSpaceOnWorkspace` says; dropped on a folder they join it. Cancelled, or dropped
 * anywhere else, nothing is added.
 */
internal class DrawerSelectDrag(private val context: FeatureContext, private val strings: Resources) {

    private class Carry(
        val activity: Activity,
        val dragged: DrawerPick,
        val others: List<DrawerPick>,
        val pile: DrawerSelectPile,
        val onStart: () -> Unit,
    ) {
        var started = false
        var follow: ViewTreeObserver.OnPreDrawListener? = null
        val landing = Landing<Any>()
    }

    private var carry: Carry? = null
    private val main = Handler(Looper.getMainLooper())

    private fun cls(name: String) = requireNotNull(context.findClass(name)) { "no $name" }
    private fun method(type: Class<*>, name: String, vararg params: Class<*>): Method =
        requireNotNull(Reflect.method(type, name, *params)) { "no ${type.name}.$name" }
    private fun field(type: Class<*>, name: String) = Reflect.declaredField(type, name)

    private val int = Int::class.javaPrimitiveType!!
    private val float = Float::class.javaPrimitiveType!!
    private val boolean = Boolean::class.javaPrimitiveType!!

    private val launcher = cls("com.android.launcher3.Launcher")
    private val workspaceClass = cls("com.android.launcher3.Workspace")
    private val cellLayout = cls("com.android.launcher3.CellLayout")
    private val folder = cls("com.android.launcher3.folder.Folder")
    private val folderIcon = cls("com.android.launcher3.folder.FolderIcon")
    private val itemInfo = cls("com.android.launcher3.model.data.ItemInfo")
    private val dragController = cls("com.android.launcher3.dragndrop.DragController")
    private val dragObject = cls("com.android.launcher3.DropTarget\$DragObject")
    private val dragOptions = cls("com.android.launcher3.dragndrop.DragOptions")
    private val preDragCondition = cls("com.android.launcher3.dragndrop.DragOptions\$PreDragCondition")
    private val draggableView = cls("com.android.launcher3.dragndrop.DraggableView")
    private val dragSource = cls("com.android.launcher3.DragSource")
    private val modelWriter = cls("com.android.launcher3.model.ModelWriter")
    private val inflater = cls("com.android.launcher3.util.ItemInflater")

    private val startDrag = method(
        dragController, "startDrag",
        Drawable::class.java, View::class.java, draggableView, int, int, dragSource, itemInfo, Rect::class.java, float, float, dragOptions,
    )
    private val touchState = field(cls("com.android.launcher3.views.BaseDragLayer"), "mTouchDispatchState")
    private val canStart = method(cls("com.android.launcher3.touch.ItemLongClickListener"), "canStartAllAppsItemDrag", launcher)
    private val controllerOf = field(launcher, "mDragController")
    private val motionDown = field(dragController, "mMotionDown")
    private val newOptions = dragOptions.getDeclaredConstructor().apply { isAccessible = true }
    private val preDrag = field(dragOptions, "preDragCondition")
    private val appsView = method(launcher, "getAppsView")
    private val dragInfoOf = field(dragObject, "dragInfo")

    private val idOf = field(itemInfo, "id")
    private val containerOf = field(itemInfo, "container")
    private val screenOf = field(itemInfo, "screenId")
    private val xOf = field(itemInfo, "cellX")
    private val yOf = field(itemInfo, "cellY")

    private val workspaceOf = field(launcher, "mWorkspace")
    private val writerOf = field(launcher, "mModelWriter")
    private val inflaterOf = field(launcher, "mItemInflater")
    private val make = method(cls("com.android.launcher3.model.data.AppInfo"), "makeWorkspaceItem", Context::class.java)
    private val inflate = method(inflater, "inflateItem", itemInfo, ViewGroup::class.java, int)
    private val store = method(modelWriter, "addItemToDatabase", itemInfo, int, int, int, int)
    private val bind = method(workspaceClass, "addInScreenFromBind", View::class.java, itemInfo)
    private val screenWithId = method(workspaceClass, "getScreenWithId", int)
    private val screenOfPage = method(workspaceClass, "getScreenIdForPageIndex", int)
    private val currentPage = method(workspaceClass, "getCurrentPage")
    private val columns = field(cellLayout, "mCountX")
    private val rows = field(cellLayout, "mCountY")
    private val occupied = method(cellLayout, "isOccupied", int, int)
    private val delegateOf = method(launcher, "getAccessibilityDelegate")
    private val findSpace = method(cls("com.android.launcher3.accessibility.LauncherAccessibilityDelegate"), "findSpaceOnWorkspace", itemInfo, IntArray::class.java)
    private val extraPages: Any =
        requireNotNull(field(cls("com.android.launcher3.WorkspaceLayoutManager"), "EXTRA_EMPTY_SCREEN_IDS").get(null))
    private val contains = method(extraPages.javaClass, "contains", int)

    private val folderAdd = method(folder, "addFolderContent", itemInfo, int, boolean)
    private val folderClose = method(folder, "close", boolean)
    private val folderOfIcon = field(folderIcon, "mFolder")

    fun install() {
        val options = dragOptions
        context.xposed.hook(method(workspaceClass, "onDrop", dragObject, options)).intercept { chain ->
            chain.proceed().also {
                val live = carry?.takeIf { it.started } ?: return@also
                runCatching {
                    val info = dragInfoOf.get(chain.getArg(0))
                    // The launcher puts the item it made where the drawer's entry was.
                    if (info != null && info !== live.dragged.app && idOf.getInt(info) != NO_ID) live.landing.land(info, folder = false)
                }
            }
        }
        val rect = Rect::class.java
        val intoIcon = Reflect.declaredMethod(folderIcon, "onDrop", itemInfo, dragObject, rect, float, int, boolean)
        context.xposed.hook(intoIcon).intercept { chain ->
            chain.proceed().also {
                val live = carry?.takeIf { it.started } ?: return@also
                runCatching { live.landing.land(folderOfIcon.get(chain.thisObject)!!, folder = true) }
            }
        }
        context.xposed.hook(method(folder, "onDrop", dragObject, options)).intercept { chain ->
            chain.proceed().also { carry?.takeIf { it.started }?.landing?.land(chain.thisObject, folder = true) }
        }
        context.xposed.hook(method(dragController, "callOnDragEnd")).intercept { chain ->
            chain.proceed().also { runCatching { ended() } }
        }
        runCatching {
            context.xposed.hook(method(cls("com.android.launcher3.SecondaryDropTarget"), "supportsDrop", itemInfo)).intercept { chain ->
                if (carry?.let { it.started && it.others.isNotEmpty() } == true) false else chain.proceed()
            }
        }.onFailure { context.logger.warn("App drawer: Uninstall stays offered while several apps are dragged", it) }
    }

    /**
     * Lifts [picks] under the finger, [dragged] on top; [onStart] once the finger moves and the drag
     * is on. [icons] are where picked icons are on screen, to gather from. False when no drag can
     * start now.
     */
    fun lift(
        activity: Activity,
        layer: ViewGroup,
        dragged: DrawerPick,
        picks: List<DrawerPick>,
        icons: List<Pair<Drawable, Rect>>,
        onStart: () -> Unit,
    ): Boolean {
        if (carry?.started == true) return false
        carry?.let(::unfollow)
        carry = null
        return runCatching {
            // A long press with no finger down (an accessibility service's) has nothing to drag with.
            if (touchState.getInt(layer) and FINGER_DOWN == 0 || canStart.invoke(null, activity) != true) return false
            val controller = controllerOf.get(activity) ?: return false
            val art = dragged.icon ?: return false
            val size = dragged.size
            val down = motionDown.get(controller) as Point
            val others = picks.filter { it !== dragged }
            val pile = DrawerSelectPile(layer.context, size, behind = true)
            pile.show(others.mapNotNull { it.icon }.takeLast(BEHIND), picks.size)

            val next = Carry(activity, dragged, others, pile, onStart)
            val options = newOptions.newInstance()
            preDrag.set(options, preDragOf(next, ViewConfiguration.get(activity).scaledTouchSlop))
            // Set first: the launcher calls the pre-drag condition from inside startDrag.
            carry = next
            val icon = LayerDrawable(arrayOf(with(DrawerSelectMotion) { art.copy() })).apply { setLayerSize(0, size, size) }
            val dragView = startDrag.invoke(
                controller, icon, null, draggable(size), down.x - size / 2, down.y - size / 2,
                appsView.invoke(activity), dragged.app, null, 1f, 1f, options,
            ) as View

            layer.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            follow(next, layer, dragView)
            val at = IntArray(2).also(layer::getLocationOnScreen)
            val finger = Rect(at[0] + down.x - size / 2, at[1] + down.y - size / 2, at[0] + down.x + size / 2, at[1] + down.y + size / 2)
            icons.forEach { (ghost, from) -> DrawerSelectMotion.fly(layer, ghost, from, finger, fade = true) }
            true
        }.onFailure {
            context.logger.warn("App drawer: the picked apps cannot be dragged", it)
            carry?.let(::unfollow)
            carry = null
        }.getOrDefault(false)
    }

    /** The launcher asks: has the finger moved far enough, and how did the pre-drag end. */
    private fun preDragOf(of: Carry, slop: Int): Any =
        Proxy.newProxyInstance(preDragCondition.classLoader, arrayOf(preDragCondition), InvocationHandler { proxy, method, args ->
            when (method.name) {
                "shouldStartDrag" -> (args!![0] as Double) > slop
                "onPreDragEnd" -> {
                    runCatching {
                        if (carry !== of) return@runCatching
                        if (args!![1] as Boolean) {
                            of.started = true
                            of.onStart()
                        } else {
                            unfollow(of)
                            carry = null
                        }
                    }.onFailure { context.logger.warn("App drawer: the drag did not start cleanly", it) }
                    null
                }
                "equals" -> proxy === args?.get(0)
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "ple_select_predrag"
                else -> null
            }
        })

    /** An icon's `DraggableView`, `size` square: the drag has no view of its own. */
    private fun draggable(size: Int): Any =
        Proxy.newProxyInstance(draggableView.classLoader, arrayOf(draggableView), InvocationHandler { proxy, method, args ->
            when (method.name) {
                "getViewType" -> DRAGGABLE_ICON
                "getSourceVisualDragBounds", "getWorkspaceVisualDragBounds" -> {
                    (args!![0] as Rect).set(0, 0, size, size)
                    null
                }
                "prepareDrawDragView" -> Proxy.newProxyInstance(draggableView.classLoader, arrayOf(method.returnType)) { _, _, _ -> null }
                "equals" -> proxy === args?.get(0)
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "ple_select_draggable"
                else -> null
            }
        })

    /** The pile rides under the launcher's drag view, wherever the launcher takes that. */
    private fun follow(of: Carry, layer: ViewGroup, dragView: View) {
        val pile = of.pile
        pile.visibility = View.INVISIBLE
        layer.addView(pile, layer.indexOfChild(dragView).coerceAtLeast(0), FrameLayout.LayoutParams(pile.side, pile.side))
        val listener = ViewTreeObserver.OnPreDrawListener {
            if (!dragView.isAttachedToWindow) {
                main.post { unfollow(of) }
            } else {
                pile.x = dragView.x + (dragView.width - pile.side) / 2f
                pile.y = dragView.y + (dragView.height - pile.side) / 2f
                pile.scaleX = dragView.scaleX
                pile.scaleY = dragView.scaleY
                pile.alpha = dragView.alpha
                pile.visibility = dragView.visibility
            }
            true
        }
        of.follow = listener
        layer.viewTreeObserver.addOnPreDrawListener(listener)
    }

    private fun unfollow(of: Carry) {
        val layer = of.pile.parent as? ViewGroup ?: return
        of.follow?.let(layer.viewTreeObserver::removeOnPreDrawListener)
        layer.removeView(of.pile)
    }

    private fun ended() {
        val live = carry?.takeIf { it.started } ?: return
        carry = null
        unfollow(live)
        val spot = live.landing.take() ?: return
        if (live.others.isEmpty()) return
        fun later(delay: Long, act: () -> Unit) = main.postDelayed({
            runCatching(act).onFailure {
                context.logger.warn("App drawer: the other dragged apps could not be added", it)
                say(live.activity, strings.getString(R.string.drawer_select_failed))
            }
        }, delay)
        fun fill() = live.others.forEach { folderAdd.invoke(spot.item, make.invoke(it.app, live.activity), Int.MAX_VALUE, true) }
        when {
            // Once the launcher is done with its own drop.
            !spot.folder -> later(0) { Placing(live.activity, live.others.map { it.app }).beside(spot.item) }
            // An open folder keeps the size it opened with, so more rows would hang out of it.
            (spot.item as View).isShown -> later(FOLDER_MS) {
                folderClose.invoke(spot.item, DrawerSelectMotion.animated)
                later(FOLDER_MS, ::fill)
            }
            else -> later(0, ::fill)
        }
    }

    private fun say(to: Context, text: String) = Toast.makeText(to, text, Toast.LENGTH_LONG).show()

    /** Puts [apps] on the home screen around the one the launcher placed. */
    private inner class Placing(private val activity: Activity, apps: List<Any>) {
        private val left = ArrayDeque(apps)
        private val total = apps.size
        private val placed = ArrayList<View>()
        private val workspace = workspaceOf.get(activity)!!

        fun beside(dropped: Any) {
            val container = containerOf.getInt(dropped)
            if (container != DESKTOP && container != HOTSEAT) return
            val onPage = container == DESKTOP
            val screen = if (onPage) screenOf.getInt(dropped) else screenOfPage.invoke(workspace, currentPage.invoke(workspace)) as Int
            val page = if (isExtra(screen)) null else screenWithId.invoke(workspace, screen) as ViewGroup?
            if (page != null) {
                // ponytail: model and shown cells are the same on a phone's one-panel home screen; a
                // two-panel one would need the launcher's CellPosMapper here.
                val from = if (onPage) xOf.getInt(dropped) else -1
                freeCells(columns.getInt(page), rows.getInt(page), from, yOf.getInt(dropped), left.size) { x, y ->
                    occupied.invoke(page, x, y) as Boolean
                }.forEach { (x, y) -> add(left.removeFirst(), screen, page, x, y) }
            }
            rest(0)
        }

        private fun isExtra(screen: Int) = contains.invoke(extraPages, screen) == true

        /** Those the drop's page had no room for, where the launcher finds room. */
        private fun rest(tries: Int) {
            val delegate = delegateOf.invoke(activity)
            while (left.isNotEmpty()) {
                val cell = IntArray(2)
                val screen = findSpace.invoke(delegate, left.first(), cell) as Int
                // The drag's extra page is still being put away: an item stored on it kills the
                // launcher. Its id is negative too, so it is told apart before "no room".
                if (isExtra(screen)) {
                    if (tries >= TRIES) break
                    main.postDelayed({
                        runCatching { rest(tries + 1) }.onFailure { context.logger.warn("App drawer: apps could not be added", it) }
                    }, RETRY_MS)
                    return
                }
                if (screen < 0) break
                add(left.removeFirst(), screen, screenWithId.invoke(workspace, screen) as ViewGroup, cell[0], cell[1])
            }
            arrive()
        }

        private fun add(app: Any, screen: Int, page: ViewGroup, x: Int, y: Int) {
            val item = make.invoke(app, activity)!!
            val view = inflate.invoke(inflaterOf.get(activity), item, page, DESKTOP) as View
            store.invoke(writerOf.get(activity), item, DESKTOP, screen, x, y)
            bind.invoke(workspace, view, item)
            placed += view
        }

        private fun arrive() {
            if (DrawerSelectMotion.animated) placed.forEachIndexed { i, view ->
                view.scaleX = 0f
                view.scaleY = 0f
                DrawerSelectMotion.springHome(view, i * ARRIVE_MS)
            }
            if (placed.size < total) say(activity, strings.getString(R.string.drawer_select_added_some, placed.size + 1, total + 1))
        }
    }

    private companion object {
        const val NO_ID = -1
        const val DESKTOP = -100
        const val HOTSEAT = -101
        const val DRAGGABLE_ICON = 0
        const val FINGER_DOWN = 1
        const val BEHIND = 3
        const val TRIES = 30
        const val RETRY_MS = 100L
        const val ARRIVE_MS = 45L

        /** The launcher's own drop into a folder, and a folder's closing, are over by then. */
        const val FOLDER_MS = 450L
    }
}
