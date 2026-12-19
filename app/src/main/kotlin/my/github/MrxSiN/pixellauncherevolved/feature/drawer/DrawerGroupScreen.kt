package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.app.Dialog
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ChipFlow
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveDialog
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressivePage
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveRole
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveType
import my.github.MrxSiN.pixellauncherevolved.feature.settings.PageHandle
import my.github.MrxSiN.pixellauncherevolved.feature.settings.PageHost
import my.github.MrxSiN.pixellauncherevolved.feature.settings.activityOrNull

/** The colours a folder can be, as ARGB with the string that names each (dynamic is no colour: null). */
internal object DrawerFolderColors {
    val PALETTE: List<Pair<Int, Int>> = listOf(
        0xFFE57373.toInt() to R.string.drawer_org_color_red,
        0xFFFFB74D.toInt() to R.string.drawer_org_color_orange,
        0xFFFFF176.toInt() to R.string.drawer_org_color_yellow,
        0xFF81C784.toInt() to R.string.drawer_org_color_green,
        0xFF64B5F6.toInt() to R.string.drawer_org_color_blue,
        0xFFBA68C8.toInt() to R.string.drawer_org_color_purple,
        0xFFF06292.toInt() to R.string.drawer_org_color_pink,
        0xFF90A4AE.toInt() to R.string.drawer_org_color_grey,
    )
}

/**
 * One folder or one tab: its name, for a folder its colour with a preview, its apps, and delete.
 *
 * Every change is stored at once through [editor]; the page it was opened from draws itself again
 * when this one closes. A folder that is gone (deleted here) closes the page.
 */
internal class DrawerGroupScreen(
    private val ui: DrawerUi,
    private val editor: DrawerEditor,
    private val apps: List<DrawerApp>,
    private val isFolder: Boolean,
    private val id: String,
    private val onClose: () -> Unit,
) {

    private val context = ui.context
    private val byPackage = apps.associateBy { it.packageName }
    private val installed = byPackage.keys
    private lateinit var root: LinearLayout
    private lateinit var page: PageHandle

    private val folder: DrawerFolder? get() = if (isFolder) editor.current().folders.firstOrNull { it.id == id } else null
    private val tab: DrawerTab? get() = if (isFolder) null else editor.current().tabs.firstOrNull { it.id == id }
    private val name: String? get() = if (isFolder) folder?.name else tab?.name
    private val members: List<String> get() = (if (isFolder) folder?.apps else tab?.apps).orEmpty()

    fun show() {
        root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            // See the settings page scroll trap: a page that fits would never collapse the title bar.
            minimumHeight = context.resources.displayMetrics.heightPixels
        }
        page = ExpressivePage(context)
            .title(name.orEmpty())
            .description(ui.string(if (isFolder) R.string.drawer_org_group_description_folder else R.string.drawer_org_group_description_tab))
            .backLabel(ui.string(R.string.action_navigate_up))
            .content(root)
            .onClose(onClose)
            .show()
        render()
    }

    private fun render() {
        val current = name
        if (current == null) {
            page.dismiss()
            return
        }
        root.removeAllViews()

        folder?.let { folder ->
            root.addView(
                FrameLayout(context).apply {
                    addView(ui.folderPreview(folder, byPackage, PREVIEW_DP), FrameLayout.LayoutParams(ui.dp(PREVIEW_DP), ui.dp(PREVIEW_DP), Gravity.CENTER_HORIZONTAL))
                },
                ui.spacing(0f),
            )
        }

        val top = ArrayList<OrganizeRow>()
        top += ui.row(ui.string(R.string.drawer_org_name_title), current) {
            ui.askName(ui.string(if (isFolder) R.string.drawer_org_name_rename_folder else R.string.drawer_org_name_rename_tab), current, ui.string(R.string.drawer_org_name_save)) { name ->
                editor.update { if (isFolder) DrawerOrganizationEdits.renameFolder(it, id, name) else DrawerOrganizationEdits.renameTab(it, id, name) }
                context.activityOrNull()?.title = name
                render()
            }
        }
        folder?.let { folder ->
            top += ui.row(
                ui.string(R.string.drawer_org_group_appearance),
                colorName(folder.color),
                end = swatchDot(folder.color),
            ) { chooseColor(folder) }
        }
        val count = members.count { it in installed }
        top += ui.row(
            ui.string(R.string.drawer_org_group_choose_apps),
            if (count == 0) ui.string(R.string.drawer_org_apps_none) else ui.strings.getQuantityString(R.plurals.drawer_org_apps_count, count, count),
        ) { chooseApps(current) }
        root.addView(ui.card(top), ui.spacing(16f))

        root.addView(ui.heading(ui.string(if (isFolder) R.string.drawer_org_group_apps_folder else R.string.drawer_org_group_apps_tab)))
        val listed = members.mapNotNull(byPackage::get)
        if (listed.isEmpty()) {
            root.addView(ui.note(ui.string(R.string.drawer_org_group_no_apps)))
        } else {
            root.addView(ui.card(listed.map { app -> memberRow(app) }))
        }

        val delete = ui.row(
            ui.string(if (isFolder) R.string.drawer_org_delete_folder else R.string.drawer_org_delete_tab),
            ui.string(if (isFolder) R.string.drawer_org_delete_folder_summary else R.string.drawer_org_delete_tab_summary),
            titleRole = ExpressiveRole.ERROR,
        ) { confirmDelete(current) }
        root.addView(ui.card(listOf(delete)), ui.spacing(24f))
    }

    /** An app of the group, with Remove at its end; the whole row removes it, and says so. */
    private fun memberRow(app: DrawerApp): OrganizeRow {
        val row = ui.row(app.label, start = ui.appIcon(app), end = ui.valueText(ui.string(R.string.drawer_org_remove))) {
            editor.update { if (isFolder) DrawerOrganizationEdits.removeFromFolder(it, id, app.packageName) else DrawerOrganizationEdits.removeFromTab(it, id, app.packageName) }
            render()
        }
        row.view.contentDescription = ui.string(R.string.drawer_org_remove_app, app.label)
        return row
    }

    private fun chooseApps(groupName: String) {
        DrawerGroupPicker.open(context, ui, editor, apps, isFolder, id, groupName) { render() }
    }

    private fun confirmDelete(groupName: String) {
        ExpressiveDialog(context)
            .title(ui.string(R.string.drawer_org_delete_title, groupName))
            .message(ui.string(R.string.drawer_org_delete_message))
            .dismiss(context.getString(android.R.string.cancel))
            .confirm(ui.string(R.string.drawer_org_delete_confirm)) {
                editor.update { if (isFolder) DrawerOrganizationEdits.deleteFolder(it, id) else DrawerOrganizationEdits.deleteTab(it, id) }
                page.dismiss()
            }
            .show()
    }

    private fun colorName(color: Int?): String =
        DrawerFolderColors.PALETTE.firstOrNull { it.first == color }?.let { ui.string(it.second) } ?: ui.string(R.string.drawer_org_color_dynamic)

    private fun swatchDot(color: Int?): View = View(context).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(ui.backdrop(color))
        }
        layoutParams = LinearLayout.LayoutParams(ui.dp(24f), ui.dp(24f))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Dynamic colour, then the palette, as tappable swatches; a tap picks and closes. */
    private fun chooseColor(folder: DrawerFolder) {
        lateinit var dialog: Dialog
        val flow = ChipFlow(context, ui.dp(12f)).apply { setPadding(ui.dp(24f), 0, ui.dp(24f), 0) }
        fun add(color: Int?, label: String, wide: Boolean) {
            val on = folder.color == color
            val swatch = TextView(context).apply {
                if (wide) {
                    text = label
                    ExpressiveType.LABEL_LARGE.applyTo(this, ExpressiveRole.ON_PRIMARY_CONTAINER)
                    gravity = Gravity.CENTER
                    setPadding(ui.dp(20f), 0, ui.dp(20f), 0)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = ui.dp(24f).toFloat()
                    setColor(ui.backdrop(color))
                    setStroke(ui.dp(if (on) 3f else 1f), (if (on) ExpressiveRole.ON_SURFACE else ExpressiveRole.OUTLINE_VARIANT).of(context))
                }
                contentDescription = if (on) ui.string(R.string.drawer_org_color_selected, label) else label
                isSelected = on
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    dialog.dismiss()
                    editor.update { DrawerOrganizationEdits.setFolderColor(it, this@DrawerGroupScreen.id, color) }
                    render()
                }
            }
            flow.addView(swatch, ViewGroup.LayoutParams(if (wide) ViewGroup.LayoutParams.WRAP_CONTENT else ui.dp(48f), ui.dp(48f)))
        }
        add(null, ui.string(R.string.drawer_org_color_dynamic), wide = true)
        for ((color, label) in DrawerFolderColors.PALETTE) add(color, ui.string(label), wide = false)
        dialog = ExpressiveDialog(context)
            .title(ui.string(R.string.drawer_org_color_title))
            .content(flow)
            .dismiss(context.getString(android.R.string.cancel))
            .show()
    }

    private companion object {
        const val PREVIEW_DP = 96f
    }
}

/** The page where a folder's or tab's apps are chosen, from its own page or from a tab chip's menu. */
internal object DrawerGroupPicker {

    /** Opens it over [from] for the group [id] named [groupName]; [onDone] runs once the choice is stored. */
    fun open(from: Context, ui: DrawerUi, editor: DrawerEditor, apps: List<DrawerApp>, isFolder: Boolean, id: String, groupName: String, onDone: () -> Unit) {
        val org = editor.current()
        val installed = apps.mapTo(HashSet()) { it.packageName }
        val members = (if (isFolder) org.folders.firstOrNull { it.id == id }?.apps else org.tabs.firstOrNull { it.id == id }?.apps).orEmpty()
        val selected = members.filterTo(LinkedHashSet()) { it in installed }
        PageHost.open(from, ui.string(R.string.drawer_org_pick_folder_title, groupName)) { screen ->
            val pickerUi = DrawerUi(screen, ui.strings)
            DrawerAppPickerScreen(
                pickerUi,
                apps,
                title = ui.string(R.string.drawer_org_pick_folder_title, groupName),
                description = ui.string(if (isFolder) R.string.drawer_org_pick_description_folder else R.string.drawer_org_pick_description_tab),
                selected = selected,
                // An app in another folder moves here when ticked: say so.
                summaryOf = { app ->
                    org.folderOf(app.packageName)?.takeIf { isFolder && it.id != id }?.let { pickerUi.string(R.string.drawer_org_pick_in_folder, it.name) }
                },
                onDone = { chosen ->
                    editor.update { if (isFolder) DrawerOrganizationEdits.setFolderApps(it, id, chosen, installed) else DrawerOrganizationEdits.setTabApps(it, id, chosen, installed) }
                    onDone()
                },
            ).show()
        }
    }
}
