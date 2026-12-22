package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.content.res.ColorStateList
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveGrouping
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressivePage
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveRole
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveShapes
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveType

/**
 * Every app, searchable, to tick any number of them at once or to tap one by one.
 *
 * A Settings screen of its own, as App labels is, because it is a long list with a search field.
 * [onDone] hears the final selection once, when the screen is left, however it is left.
 *
 * With [onPick] the list is not ticked: a tap on an app calls it, the screen stays, and
 * [refresh] draws the rows' [summaryOf] again.
 */
internal class DrawerAppPickerScreen(
    private val ui: DrawerUi,
    private val apps: List<DrawerApp>,
    private val title: CharSequence,
    private val description: CharSequence,
    private val selected: Set<String> = emptySet(),
    private val summaryOf: (DrawerApp) -> CharSequence? = { null },
    private val onPick: ((DrawerApp) -> Unit)? = null,
    private val onDone: (Set<String>) -> Unit = {},
) {

    private val context = ui.context
    private val checked = LinkedHashSet(selected)
    private val rows = ArrayList<PickerRow>()
    private lateinit var list: LinearLayout
    private lateinit var empty: TextView
    private var query = ""

    fun show() {
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            // See the settings page scroll trap: a page that fits would never collapse the title bar.
            minimumHeight = context.resources.displayMetrics.heightPixels
            addView(searchField(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(56f)).apply {
                marginStart = ui.dp(24f)
                marginEnd = ui.dp(24f)
                bottomMargin = ui.dp(16f)
            })
            empty = TextView(context).apply {
                text = ui.string(R.string.drawer_org_pick_no_match)
                ExpressiveType.BODY_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE_VARIANT)
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, ui.dp(24f), 0, ui.dp(24f))
                visibility = View.GONE
            }
            addView(empty)
            list = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(ui.dp(16f), 0, ui.dp(16f), 0)
            }
            addView(list)
        }
        for (app in apps) {
            val row = PickerRow(app)
            rows += row
            list.addView(row.view)
        }
        filter()
        ExpressivePage(context)
            .title(title)
            .description(description)
            .backLabel(ui.string(R.string.action_navigate_up))
            .content(content)
            .onClose { onDone(checked.toSet()) }
            .show()
    }

    /** Draws every row's summary again, after [onPick] changed what [summaryOf] says. */
    fun refresh() = rows.forEach(PickerRow::bind)

    private fun searchField() = EditText(context).apply {
        hint = ui.string(R.string.drawer_org_pick_search_hint)
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        ExpressiveType.BODY_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
        setHintTextColor(ExpressiveRole.ON_SURFACE_VARIANT.of(context))
        background = ExpressiveShapes.pill(context, ExpressiveRole.SURFACE_CONTAINER_HIGH.of(context))
        setPadding(ui.dp(20f), 0, ui.dp(20f), 0)
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim().orEmpty()
                filter()
            }
        })
    }

    /** Hides what does not match and regroups what does into one card. */
    private fun filter() {
        val shown = rows.filter { it.app.label.contains(query, ignoreCase = true) }
        for (row in rows) row.view.visibility = View.GONE
        shown.forEachIndexed { index, row ->
            row.view.visibility = View.VISIBLE
            row.view.background = ExpressiveShapes.card(context, ExpressiveGrouping.placementOf(index, shown.size))
            (row.view.layoutParams as LinearLayout.LayoutParams).bottomMargin =
                if (index < shown.lastIndex) ui.dp(ExpressiveShapes.ROW_GAP_DP) else 0
        }
        empty.visibility = if (shown.isEmpty() && rows.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private inner class PickerRow(val app: DrawerApp) {

        private val box = CheckBox(context).apply {
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            buttonTintList = ColorStateList.valueOf(ExpressiveRole.PRIMARY.of(context))
            isChecked = app.packageName in checked
            visibility = if (onPick == null) View.VISIBLE else View.GONE
        }
        private val row: OrganizeRow = ui.row(app.label, null, start = ui.appIcon(app), end = box) {
            if (onPick != null) {
                onPick.invoke(app)
            } else {
                box.toggle()
                if (box.isChecked) checked += app.packageName else checked -= app.packageName
                row.announceAs(CheckBox::class.java.name, box.isChecked)
            }
        }
        val view: View = row.view.apply {
            minimumHeight = ui.dp(72f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            isClickable = true
            isFocusable = true
            setOnClickListener { row.onClick() }
        }

        init {
            if (onPick == null) row.announceAs(CheckBox::class.java.name, box.isChecked)
            bind()
        }

        fun bind() = row.summary(summaryOf(app))
    }
}
