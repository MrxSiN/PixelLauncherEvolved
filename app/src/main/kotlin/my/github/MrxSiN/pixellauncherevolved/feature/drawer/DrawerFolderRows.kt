package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.LocaleList

import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.IdentityHashMap
import java.util.WeakHashMap

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.core.Reflect
import my.github.MrxSiN.pixellauncherevolved.hook.FeatureContext

/** The apps behind a folder's row in the list. [members] are the launcher's own app entries, in the folder's order. */
internal class FolderHandle(val folder: DrawerFolder, val members: List<Any>)

/**
 * Makes the row that stands for a folder in the drawer, and knows which rows are folders.
 *
 * The row is a copy of the folder's first app's entry in the launcher's own app class
 * (`new AppInfo(AppInfo)`), so the launcher binds, diffs and lays it out as it does an app: the
 * copy is given the folder's name for its title, a made-up component of this module's so that no
 * label, dot or notification of the first app lands on it, and a bitmap of the folder's preview.
 * A tap or long-press on it is taken in [DrawerOrganizationFeature]; if that ever fails the copy
 * still launches the first app, which is the harmless way for it to fail.
 */
internal class FolderRows private constructor(
    private val context: FeatureContext,
    private val copy: Constructor<*>,
    private val title: Field,
    private val description: Field,
    private val appTitle: Field?,
    private val component: Field,
    private val section: Field,
    private val bitmapOf: Field,
    private val status: Field?,
    private val iconOf: Field,
    /** The receiver for [fromBitmap]: null where R8 made it static (latest build) and left `Companion` unset. */
    private val companion: Any?,
    private val fromBitmap: Method,
    private val sections: Sections?,
    private val modulePackage: String,
) {

    private data class Key(val id: String, val name: String, val color: Int?, val night: Boolean, val icons: List<Bitmap>, val count: Int)

    private var previous = HashMap<Key, Any>()
    private var cache = HashMap<Key, Any>()
    private val perList = WeakHashMap<Any, IdentityHashMap<Any, FolderHandle>>()

    /** Whether any list currently carries a folder's row. */
    @Volatile
    var active = false
        private set

    /** What the rows of list [owner] are; replaces the last answer for it. Call once per build, with the rows [rowFor] made. */
    fun publish(owner: Any, handles: IdentityHashMap<Any, FolderHandle>) {
        if (handles.isEmpty()) perList.remove(owner) else perList[owner] = handles
        active = perList.values.any { it.isNotEmpty() }
    }

    fun handleOf(tag: Any?): FolderHandle? {
        if (tag == null || !active) return null
        for (handles in perList.values) handles[tag]?.let { return it }
        return null
    }

    /** Called before a build: rows made for the last one that this build does not ask for again are dropped after it. */
    fun beginBuild() {
        previous = cache
        cache = HashMap()
    }

    fun rowFor(folder: DrawerFolder, members: List<Any>, night: Boolean): Any {
        val icons = members.asSequence().mapNotNull { iconOfApp(it) }.take(PREVIEW_ICONS).toList()
        val key = Key(folder.id, folder.name, folder.color, night, icons, members.size)
        val row = previous[key] ?: make(folder, members, icons, night)
        cache[key] = row
        return row
    }

    private fun iconOfApp(app: Any): Bitmap? {
        val info = bitmapOf.get(app) ?: return null
        return (iconOf.get(info) as? Bitmap)?.takeIf { it.width > 1 && it.height > 1 }
    }

    private fun make(folder: DrawerFolder, members: List<Any>, icons: List<Bitmap>, night: Boolean): Any {
        val first = members.first()
        val row = copy.newInstance(first)
        val name = folder.name.ifBlank { (title.get(first) as CharSequence?)?.toString().orEmpty() }
        title.set(row, name)
        appTitle?.set(row, null)
        description.set(row, folderDescription(name, members.size))
        component.set(row, ComponentName(modulePackage, "$FOLDER_CLASS${folder.id}"))
        section.set(row, sections?.of(name) ?: name.take(1).uppercase())
        status?.setInt(row, 0)
        val size = icons.firstOrNull()?.width ?: DEFAULT_SIZE
        val preview = FolderPreview.draw(size, folder.color ?: FolderPreview.dynamicColor(context.appContext, night), icons)
        bitmapOf.set(row, fromBitmap.invoke(companion, preview))
        return row
    }

    private fun folderDescription(name: String, count: Int): String {
        val resources = context.moduleResources ?: return name
        return resources.getQuantityString(R.plurals.drawer_hooks_folder_description, count, name, count)
    }

    /** The launcher's own letter index, so a folder is filed under the letter its name would be. */
    private class Sections(private val context: Context, private val index: Constructor<*>, private val compute: Method) {
        private var locales: LocaleList? = null
        private var built: Any? = null

        fun of(name: String): String? = runCatching {
            val now = context.resources.configuration.locales
            if (built == null || now != locales) {
                built = index.newInstance(now)
                locales = now
            }
            compute.invoke(built, name) as? String
        }.getOrNull()
    }

    companion object {
        private const val PREVIEW_ICONS = 4
        private const val DEFAULT_SIZE = 192
        private const val FOLDER_CLASS = "drawer.folder."
        private const val APP_INFO = "com.android.launcher3.model.data.AppInfo"
        private const val ITEM_INFO = "com.android.launcher3.model.data.ItemInfo"
        private const val ITEM_INFO_WITH_ICON = "com.android.launcher3.model.data.ItemInfoWithIcon"
        private const val BITMAP_INFO = "com.android.launcher3.icons.BitmapInfo"
        private const val ALPHABETIC_INDEX = "com.android.launcher3.compat.AlphabeticIndexCompat"

        /** Null, and the reason logged, when this launcher cannot make the row; apps then stay in their own places. */
        fun of(context: FeatureContext): FolderRows? = runCatching {
            val appInfo = requireNotNull(context.findClass(APP_INFO))
            val itemInfo = requireNotNull(context.findClass(ITEM_INFO))
            val withIcon = requireNotNull(context.findClass(ITEM_INFO_WITH_ICON))
            val bitmapInfo = requireNotNull(context.findClass(BITMAP_INFO))
            val companionType = Reflect.declaredField(bitmapInfo, "Companion").type
            val fromBitmap = Reflect.declaredMethod(companionType, "fromBitmap", Bitmap::class.java).apply { isAccessible = true }
            // Latest build: a static method on the companion class, whose instance is never made; earlier: an instance method.
            val companion = if (Modifier.isStatic(fromBitmap.modifiers)) null else requireNotNull(Reflect.declaredField(bitmapInfo, "Companion").get(null))
            val sections = context.findClass(ALPHABETIC_INDEX)?.let { index ->
                runCatching {
                    Sections(
                        context.appContext,
                        index.getDeclaredConstructor(LocaleList::class.java).apply { isAccessible = true },
                        Reflect.declaredMethod(index, "computeSectionName", CharSequence::class.java),
                    )
                }.getOrNull()
            }
            FolderRows(
                context = context,
                copy = appInfo.getDeclaredConstructor(appInfo).apply { isAccessible = true },
                title = Reflect.declaredField(itemInfo, "title"),
                description = Reflect.declaredField(itemInfo, "contentDescription"),
                appTitle = Reflect.field(itemInfo, "appTitle"),
                component = Reflect.declaredField(appInfo, "componentName"),
                section = Reflect.declaredField(appInfo, "sectionName"),
                bitmapOf = Reflect.declaredField(withIcon, "bitmap"),
                status = Reflect.field(withIcon, "runtimeStatusFlags"),
                iconOf = Reflect.declaredField(bitmapInfo, "icon"),
                companion = companion,
                fromBitmap = fromBitmap,
                sections = sections,
                modulePackage = context.xposed.moduleApplicationInfo.packageName,
            )
        }.onFailure { context.logger.warn("App drawer: folders cannot be shown as rows in this launcher", it) }.getOrNull()
    }
}

/** Draws a folder's icon: up to four app icons in a 2x2 grid on a rounded backdrop. */
internal object FolderPreview {

    /** The system palette's colour for a folder with none of its own. */
    fun dynamicColor(context: Context, night: Boolean): Int =
        context.getColor(if (night) android.R.color.system_neutral1_700 else android.R.color.system_accent1_100)

    fun isNight(context: Context): Boolean =
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    fun draw(size: Int, backdrop: Int, icons: List<Bitmap>): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val s = size.toFloat()
        paint.color = backdrop
        canvas.drawRoundRect(RectF(s * INSET, s * INSET, s * (1 - INSET), s * (1 - INSET)), s * RADIUS, s * RADIUS, paint)
        paint.color = 0xFF000000.toInt()
        val pad = s * PAD
        val gap = s * GAP
        val cell = (s - 2 * pad - gap) / 2
        val target = RectF()
        for ((i, icon) in icons.take(4).withIndex()) {
            val left = pad + (i % 2) * (cell + gap)
            val top = pad + (i / 2) * (cell + gap)
            target.set(left, top, left + cell, top + cell)
            // The launcher's icons are hardware bitmaps, which a software canvas cannot draw: copied once per preview.
            val drawable = if (icon.config == Bitmap.Config.HARDWARE) icon.copy(Bitmap.Config.ARGB_8888, false) else icon
            canvas.drawBitmap(drawable ?: continue, null, target, paint)
        }
        return bitmap
    }

    private const val INSET = 0.04f
    private const val RADIUS = 0.30f
    private const val PAD = 0.15f
    private const val GAP = 0.05f
}
