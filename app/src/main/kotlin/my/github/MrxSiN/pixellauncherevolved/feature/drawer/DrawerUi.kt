package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.content.Context
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.Switch
import android.widget.TextView

import kotlin.math.roundToInt

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveCardList
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveDialog
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveRadio
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveRole
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveShapes
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveType

/**
 * What the pages of Organize apps are drawn from: rows, headings, buttons and the small views
 * those need, in the same Material 3 Expressive cards the rest of this module's pages use.
 *
 * @param context the Settings screen the page is in.
 * @param strings this module's own resources; a view's `resources` is the launcher's.
 */
internal class DrawerUi(val context: Context, val strings: Resources) {

    fun dp(value: Float): Int = (value * context.resources.displayMetrics.density).roundToInt()

    fun string(id: Int, vararg arguments: Any): String = strings.getString(id, *arguments)

    /** A section's name over its card, in line with the text inside the card. */
    fun heading(text: CharSequence) = TextView(context).apply {
        this.text = text
        ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.PRIMARY)
        isAccessibilityHeading = true
        setPadding(dp(32f), dp(24f), dp(32f), dp(8f))
    }

    /** A line of explanation, in line with the text inside a card. */
    fun note(text: CharSequence) = TextView(context).apply {
        this.text = text
        ExpressiveType.BODY_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE_VARIANT)
        setPadding(dp(32f), dp(8f), dp(32f), dp(8f))
    }

    /** [rows] as one grouped card; a tap runs the row's own action, unless the row is [OrganizeRow.enabled] false. */
    fun card(rows: List<OrganizeRow>): View =
        ExpressiveCardList.build(context, rows.map { it.view }) { index -> rows[index].takeIf { it.enabled }?.onClick?.invoke() }

    fun spacing(top: Float) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        .apply { topMargin = dp(top) }

    fun row(
        title: CharSequence,
        summary: CharSequence? = null,
        start: View? = null,
        end: View? = null,
        titleRole: ExpressiveRole = ExpressiveRole.ON_SURFACE,
        onClick: () -> Unit = {},
    ) = OrganizeRow(this, title, summary, start, end, titleRole, onClick)

    /** A row with a radio at its end that reads as a radio button to a screen reader. */
    fun radioRow(title: CharSequence, summary: CharSequence?, checked: Boolean, onClick: () -> Unit): OrganizeRow {
        val radio = ExpressiveRadio(context).apply { setChecked(checked, animate = false) }
        return row(title, summary, end = radio, onClick = onClick).also { it.announceAs(RadioButton::class.java.name, checked) }
    }

    /** A row with a switch at its end; the row takes the tap and a screen reader reads it as a switch. */
    fun switchRow(title: CharSequence, summary: CharSequence?, checked: Boolean, onChange: (Boolean) -> Unit): OrganizeRow {
        val switch = Switch(context).apply {
            isChecked = checked
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        lateinit var row: OrganizeRow
        row = row(title, summary, end = switch) {
            switch.toggle()
            switch.performHapticFeedback(if (switch.isChecked) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF)
            row.announceAs(Switch::class.java.name, switch.isChecked)
            onChange(switch.isChecked)
        }
        row.announceAs(Switch::class.java.name, checked)
        return row
    }

    /** A pill button; [filled] for the action that commits. */
    fun button(label: CharSequence, filled: Boolean, onClick: () -> Unit) = TextView(context).apply {
        text = label
        ExpressiveType.LABEL_LARGE.applyTo(this, if (filled) ExpressiveRole.ON_PRIMARY else ExpressiveRole.PRIMARY)
        gravity = Gravity.CENTER
        minHeight = dp(48f)
        setPadding(dp(24f), 0, dp(24f), 0)
        background = ExpressiveShapes.pill(context, if (filled) ExpressiveRole.PRIMARY.of(context) else ExpressiveRole.PRIMARY_CONTAINER.of(context))
        if (!filled) setTextColor(ExpressiveRole.ON_PRIMARY_CONTAINER.of(context))
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    /** An app's icon at [sizeDp], or nothing drawn while it is unavailable. */
    fun appIcon(app: DrawerApp, sizeDp: Float = ICON_DP) = ImageView(context).apply {
        setImageDrawable(app.newIcon())
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    fun folderPreview(folder: DrawerFolder, byPackage: Map<String, DrawerApp>, sizeDp: Float = ICON_DP): FolderPreviewView =
        FolderPreviewView(context, backdrop(folder.color)).apply {
            icons = folder.apps.asSequence().mapNotNull { byPackage[it]?.newIcon() }.take(FolderPreviewView.MAX_ICONS).toList()
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }

    /** What a folder is drawn on: its own colour, or the wallpaper's (the system's accent). */
    fun backdrop(color: Int?): Int = color ?: ExpressiveRole.PRIMARY_CONTAINER.of(context)

    /**
     * Asks for a name: [initial] in a filled field. A blank answer is not accepted ([onDone] is not
     * called), so nothing is ever left without a name.
     */
    fun askName(title: CharSequence, initial: String, confirm: CharSequence, onDone: (String) -> Unit) {
        val field = EditText(context).apply {
            setText(initial)
            setSelection(text.length)
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            filters = arrayOf(InputFilter.LengthFilter(DrawerOrganizationFormat.MAX_NAME * 2))
            hint = string(R.string.drawer_org_name_title)
            ExpressiveType.BODY_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
            setHintTextColor(ExpressiveRole.ON_SURFACE_VARIANT.of(context))
            background = ExpressiveShapes.rounded(ExpressiveRole.SURFACE_BRIGHT.of(context), dp(16f).toFloat())
            setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
        }
        val content = LinearLayout(context).apply {
            setPadding(dp(24f), 0, dp(24f), 0)
            addView(field, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val dialog = ExpressiveDialog(context)
            .title(title)
            .content(content)
            .dismiss(context.getString(android.R.string.cancel))
            .confirm(confirm) {
                val name = DrawerOrganizationFormat.normalizeName(field.text)
                if (name.isNotEmpty()) onDone(name)
            }
            .show()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        field.requestFocus()
    }

    companion object {
        const val ICON_DP = 40f
        const val DISABLED_ALPHA = 0.38f
    }
}

/**
 * One row of a grouped card, as Android 17 settings draws it: [start] (an icon or a preview), the
 * title with the summary under it, and [end] (a switch, a radio or a short text).
 */
internal class OrganizeRow(
    private val ui: DrawerUi,
    title: CharSequence,
    summary: CharSequence?,
    start: View?,
    end: View?,
    titleRole: ExpressiveRole,
    val onClick: () -> Unit,
) {

    private val context = ui.context
    private val title = TextView(context).apply {
        text = title
        ExpressiveType.TITLE_MEDIUM.applyTo(this, titleRole)
    }
    private val summary = TextView(context).apply {
        ExpressiveType.BODY_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE_VARIANT)
    }

    var enabled: Boolean = true
        set(value) {
            field = value
            view.alpha = if (value) 1f else DrawerUi.DISABLED_ALPHA
        }

    val view: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(ui.dp(16f), ui.dp(12f), ui.dp(20f), ui.dp(12f))
        start?.let { addView(it, (it.layoutParams as? LinearLayout.LayoutParams ?: LinearLayout.LayoutParams(ui.dp(DrawerUi.ICON_DP), ui.dp(DrawerUi.ICON_DP))).apply { marginEnd = ui.dp(16f) }) }
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(this@OrganizeRow.title)
            addView(this@OrganizeRow.summary)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        end?.let { addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = ui.dp(16f) }) }
    }

    init {
        summary(summary)
    }

    fun summary(text: CharSequence?) {
        summary.text = text
        summary.visibility = if (text.isNullOrEmpty()) View.GONE else View.VISIBLE
    }

    fun title(text: CharSequence) {
        title.text = text
    }

    /** Says what the row is to a screen reader: a switch or a radio button, and whether it is on. */
    fun announceAs(className: String, checked: Boolean) {
        view.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = className
                info.isCheckable = true
                info.isChecked = checked
            }
        }
    }
}

/**
 * A folder as All apps draws it: up to four icons on a rounded backdrop. Decorative: the name and
 * the count beside it say what it is.
 */
internal class FolderPreviewView(context: Context, private val backdrop: Int) : View(context) {

    var icons: List<Drawable> = emptyList()
        set(value) {
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = backdrop }
    private val rect = RectF()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        val side = minOf(width, height).toFloat()
        rect.set(0f, 0f, side, side)
        canvas.drawRoundRect(rect, side * RADIUS_SHARE, side * RADIUS_SHARE, paint)
        val pad = side * PAD_SHARE
        val cell = (side - pad * 3) / 2
        icons.forEachIndexed { index, icon ->
            val left = (pad + (index % 2) * (cell + pad)).roundToInt()
            val top = (pad + (index / 2) * (cell + pad)).roundToInt()
            icon.setBounds(left, top, left + cell.roundToInt(), top + cell.roundToInt())
            icon.draw(canvas)
        }
    }

    companion object {
        const val MAX_ICONS = 4
        private const val RADIUS_SHARE = 0.3f
        private const val PAD_SHARE = 0.12f
    }
}

/** A single-line, ellipsized value shown at the end of a row. */
internal fun DrawerUi.valueText(text: CharSequence) = TextView(context).apply {
    this.text = text
    ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.PRIMARY)
    maxLines = 1
    ellipsize = TextUtils.TruncateAt.END
}
