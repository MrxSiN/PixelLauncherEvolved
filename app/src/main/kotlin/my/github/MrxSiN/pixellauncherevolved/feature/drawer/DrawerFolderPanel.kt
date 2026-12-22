package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.app.Activity
import android.app.Dialog
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.LauncherApps
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.UserHandle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

import java.lang.reflect.Field
import java.lang.reflect.Method

import my.github.MrxSiN.pixellauncherevolved.core.Reflect
import my.github.MrxSiN.pixellauncherevolved.feature.overview.LauncherResources
import my.github.MrxSiN.pixellauncherevolved.hook.FeatureContext

/**
 * The panel a folder opens: its apps, in a card over the drawer.
 *
 * Each app is the launcher's own icon view (`all_apps_icon`, a `BubbleTextView` bound to the
 * app's own entry) with the launcher's own click handler, so a tap launches exactly as in the
 * drawer: same transition, same profile, same analytics. Where the launcher's layout, view or
 * handler cannot be reached, the cell is a plain icon and label that start the app through
 * `LauncherApps`, which keeps the right profile. A long-press in the panel does nothing: the
 * launcher's own menu and drag belong to its own window, which this card covers.
 */
internal class FolderPanel(private val context: FeatureContext) {

    private var open: Dialog? = null

    private class Launchers(
        val inflate: Int,
        val apply: Method,
        val click: View.OnClickListener,
    )

    private class Entry(val bitmapOf: Field, val iconOf: Field, val titleOf: Field, val componentOf: Field, val userOf: Field)

    private val launchers: Launchers? by lazy {
        runCatching {
            val bubble = requireNotNull(context.findClass(BUBBLE_TEXT_VIEW))
            val appInfo = requireNotNull(context.findClass(APP_INFO))
            val handler = requireNotNull(context.findClass(ITEM_CLICK_HANDLER))
            Launchers(
                inflate = LauncherResources(context.appContext).layout(ICON_LAYOUT).also { check(it != 0) },
                apply = Reflect.declaredMethod(bubble, "applyFromApplicationInfo", appInfo),
                click = Reflect.declaredField(handler, "INSTANCE").get(null) as View.OnClickListener,
            )
        }.onFailure { context.logger.warn("App drawer: a folder's apps open as plain icons in this launcher", it) }.getOrNull()
    }

    private val entry: Entry? by lazy {
        runCatching {
            val appInfo = requireNotNull(context.findClass(APP_INFO))
            val itemInfo = requireNotNull(context.findClass(ITEM_INFO))
            val withIcon = requireNotNull(context.findClass(ITEM_INFO_WITH_ICON))
            val bitmapInfo = requireNotNull(context.findClass(BITMAP_INFO))
            Entry(
                Reflect.declaredField(withIcon, "bitmap"),
                Reflect.declaredField(bitmapInfo, "icon"),
                Reflect.declaredField(itemInfo, "title"),
                Reflect.declaredField(appInfo, "componentName"),
                Reflect.declaredField(itemInfo, "user"),
            )
        }.getOrNull()
    }

    fun show(anchor: View, handle: FolderHandle) {
        val activity = activityOf(anchor.context) ?: return
        dismiss()
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(card(dialog, activity, handle))
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setDimAmount(DIM)
        }
        dialog.setOnDismissListener { if (open === dialog) open = null }
        open = dialog
        dialog.show()
    }

    fun dismiss() {
        open?.let { runCatching { it.dismiss() } }
        open = null
    }

    private fun card(dialog: Dialog, activity: Activity, handle: FolderHandle): View {
        val resources = LauncherResources(activity)
        val onSurface = resources.color("materialColorOnSurface", Color.WHITE)
        val columns = columnsFor(handle.members.size)
        val screen = activity.resources.displayMetrics.widthPixels
        val cardWidth = minOf(dp(activity, CARD_DP), screen - 2 * dp(activity, MARGIN_DP))
        val padding = dp(activity, PADDING_DP)
        val cell = (cardWidth - 2 * padding) / columns

        val grid = GridLayout(activity).apply { columnCount = columns }
        for (app in handle.members) {
            val view = iconCell(dialog, activity, app, onSurface) ?: continue
            grid.addView(view, GridLayout.LayoutParams().apply { width = cell; height = cellHeight(view) })
        }
        return LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
            background = GradientDrawable().apply {
                setColor(resources.color("materialColorSurfaceContainerHigh", 0xFF2B2930.toInt()))
                cornerRadius = dp(activity, RADIUS_DP).toFloat()
            }
            addView(TextView(activity).apply {
                text = handle.folder.name
                setTextSize(TypedValue.COMPLEX_UNIT_SP, TITLE_SP)
                setTextColor(onSurface)
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, padding / 2)
                isAccessibilityHeading = true
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(grid, LinearLayout.LayoutParams(cardWidth - 2 * padding, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    /** The app as the launcher draws it in the drawer, or a plain icon and label when it cannot. */
    private fun iconCell(dialog: Dialog, activity: Activity, app: Any, textColor: Int): View? {
        launchers?.let { own ->
            val view = runCatching {
                (LayoutInflater.from(dialog.context).inflate(own.inflate, null, false) as TextView).also {
                    own.apply.invoke(it, app)
                    it.setTextColor(textColor)
                    it.setOnClickListener { v ->
                        runCatching { own.click.onClick(v) }
                            .onFailure { error -> context.logger.warn("App drawer: a folder's app did not start", error) }
                        dialog.dismiss()
                    }
                }
            }.onFailure { context.logger.warn("App drawer: a folder's app could not be drawn as the launcher draws it", it) }.getOrNull()
            if (view != null) return view
        }
        return plainCell(dialog, activity, app, textColor)
    }

    private fun plainCell(dialog: Dialog, activity: Activity, app: Any, textColor: Int): View? = runCatching {
        val fields = requireNotNull(entry)
        val icon = (fields.iconOf.get(fields.bitmapOf.get(app)) as? android.graphics.Bitmap)
        val component = fields.componentOf.get(app) as ComponentName
        val user = fields.userOf.get(app) as UserHandle
        LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(activity, 6), 0, dp(activity, 6))
            addView(ImageView(activity).apply { icon?.let { setImageDrawable(BitmapDrawable(activity.resources, it)) } },
                LinearLayout.LayoutParams(dp(activity, ICON_DP), dp(activity, ICON_DP)))
            addView(TextView(activity).apply {
                text = fields.titleOf.get(app) as CharSequence?
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, LABEL_SP)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
            })
            isClickable = true
            setOnClickListener {
                runCatching { activity.getSystemService(LauncherApps::class.java).startMainActivity(component, user, null, null) }
                    .onFailure { error -> this@FolderPanel.context.logger.warn("App drawer: a folder's app did not start", error) }
                dialog.dismiss()
            }
        }
    }.onFailure { context.logger.warn("App drawer: a folder's app cannot be shown", it) }.getOrNull()

    /**
     * The launcher's icon view takes all the height it is offered (its drawer sizes it from the device
     * profile), so it is given its own: padding, the bound icon, the gap and two lines of label.
     */
    private fun cellHeight(view: View): Int {
        val text = view as? TextView ?: return ViewGroup.LayoutParams.WRAP_CONTENT
        if (text.compoundDrawables[1] == null) return ViewGroup.LayoutParams.WRAP_CONTENT
        val icon = text.compoundDrawables[1].bounds.height()
        return text.paddingTop + icon + text.compoundDrawablePadding + text.lineHeight * LABEL_LINES + text.paddingBottom
    }

    private fun columnsFor(count: Int): Int = if (count <= 3) maxOf(count, 1) else COLUMNS

    private fun activityOf(from: Context): Activity? {
        var current: Context? = from
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }

    private fun dp(context: Context, value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), context.resources.displayMetrics).toInt()

    private companion object {
        const val BUBBLE_TEXT_VIEW = "com.android.launcher3.BubbleTextView"
        const val APP_INFO = "com.android.launcher3.model.data.AppInfo"
        const val ITEM_INFO = "com.android.launcher3.model.data.ItemInfo"
        const val ITEM_INFO_WITH_ICON = "com.android.launcher3.model.data.ItemInfoWithIcon"
        const val BITMAP_INFO = "com.android.launcher3.icons.BitmapInfo"
        const val ITEM_CLICK_HANDLER = "com.android.launcher3.touch.ItemClickHandler"

        /** The launcher's layout for an app in its drawer. */
        const val ICON_LAYOUT = "all_apps_icon"

        const val COLUMNS = 4
        const val LABEL_LINES = 2
        const val CARD_DP = 360
        const val MARGIN_DP = 24
        const val PADDING_DP = 20
        const val RADIUS_DP = 28
        const val ICON_DP = 48
        const val TITLE_SP = 20f
        const val LABEL_SP = 12f
        const val DIM = 0.45f
    }
}
