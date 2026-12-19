package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.core.Logger
import my.github.MrxSiN.pixellauncherevolved.feature.focus.FocusPagesDialog
import my.github.MrxSiN.pixellauncherevolved.feature.settings.DragList
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveDialog
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressivePage
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveRole
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveShapes
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveType
import my.github.MrxSiN.pixellauncherevolved.feature.settings.PageHost
import my.github.MrxSiN.pixellauncherevolved.focus.FocusMode

/**
 * How All apps is organized: its sort, smart categories, folders, tabs and, when the sort is
 * manual, the order of its apps and folders, for everywhere or for one Mode.
 *
 * Every change is stored as it is made ([DrawerEditor]) and the page is drawn again from what is
 * stored, so what is on screen is what the launcher will read. A Mode that has no organization of
 * its own uses the one for everywhere; it can be given one, which starts as a copy, and be taken
 * away again.
 *
 * Folders, tabs and the app pickers are Settings screens of their own, opened over this one.
 *
 * @param modes the device's Modes, or empty when they cannot be read: then only everywhere is offered.
 * @param initialMode the Mode, one of [modes], whose organization the page opens on; null for everywhere.
 */
internal class DrawerOrganizeScreen(
    private val ui: DrawerUi,
    private val preferences: SharedPreferences,
    private val modes: List<FocusMode>,
    private val logger: Logger,
    initialMode: String? = null,
) {

    private val context = ui.context
    private lateinit var root: LinearLayout
    private var apps: List<DrawerApp>? = null
    private var modeId: String? = initialMode

    fun show() {
        root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            // See the settings page scroll trap: a page that fits would never collapse the title bar.
            minimumHeight = context.resources.displayMetrics.heightPixels
        }
        ExpressivePage(context)
            .title(ui.string(R.string.drawer_org_title))
            .description(ui.string(R.string.drawer_org_description))
            .backLabel(ui.string(R.string.action_navigate_up))
            .content(root)
            .show()
        render()
        DrawerApps.load(context, logger) { loaded ->
            apps = loaded
            render()
        }
    }

    private fun render() {
        runCatching { draw() }.onFailure { logger.warn("Organize apps: the page could not be drawn", it) }
    }

    private fun draw() {
        root.removeAllViews()
        val apps = apps
        if (apps == null) {
            root.addView(ui.note(ui.string(R.string.drawer_org_loading)))
            return
        }
        if (modes.isNotEmpty() && modes.none { it.id == modeId }) modeId = null
        val editor = DrawerEditor(preferences, modeId)

        if (modes.isNotEmpty()) scope(editor)

        if (!editor.hasOwn()) {
            root.addView(ui.note(ui.string(R.string.drawer_org_mode_follows)))
            root.addView(
                ui.card(listOf(ui.row(ui.string(R.string.drawer_org_mode_separate), ui.string(R.string.drawer_org_mode_separate_summary)) {
                    editor.createOwn(DrawerEditor(preferences, null).current())
                    render()
                })),
                ui.spacing(8f),
            )
            return
        }

        val org = editor.current()
        sort(editor, org)
        categories(editor, org, apps)
        folders(editor, org, apps)
        tabs(editor, org, apps)
        if (org.sort == DrawerSort.MANUAL) manualOrder(editor, org, apps)
        if (editor.modeId != null) removeOwn(editor)
    }

    // ---- Which organization ------------------------------------------------------------------

    private fun scope(editor: DrawerEditor) {
        val chosen = modes.firstOrNull { it.id == modeId }
        root.addView(ui.heading(ui.string(R.string.drawer_org_scope_heading)))
        root.addView(
            ui.card(listOf(ui.row(ui.string(R.string.drawer_org_scope_title), chosen?.let { scopeName(it) } ?: ui.string(R.string.drawer_org_scope_everywhere)) {
                val choices = listOf<Pair<String?, CharSequence>>(null to ui.string(R.string.drawer_org_scope_everywhere)) +
                    modes.map { it.id to scopeName(it) as CharSequence }
                FocusPagesDialog.choose(context, ui.strings, ui.string(R.string.drawer_org_scope_title), choices, editor.modeId) { value, _ ->
                    modeId = value
                    render()
                }
            })),
        )
    }

    /** A Mode's name, marked when it has an organization of its own. */
    private fun scopeName(mode: FocusMode): String =
        if (DrawerEditor(preferences, mode.id).hasOwn()) ui.string(R.string.drawer_org_scope_mode_separate, mode.name) else mode.name

    private fun removeOwn(editor: DrawerEditor) {
        val name = modes.firstOrNull { it.id == editor.modeId }?.name.orEmpty()
        val row = ui.row(
            ui.string(R.string.drawer_org_mode_remove),
            ui.string(R.string.drawer_org_mode_remove_summary),
            titleRole = ExpressiveRole.ERROR,
        ) {
            ExpressiveDialog(context)
                .title(ui.string(R.string.drawer_org_mode_remove_title))
                .message(ui.string(R.string.drawer_org_mode_remove_message, name))
                .dismiss(context.getString(android.R.string.cancel))
                .confirm(ui.string(R.string.drawer_org_mode_remove_confirm)) {
                    editor.removeOwn()
                    render()
                }
                .show()
        }
        root.addView(ui.card(listOf(row)), ui.spacing(24f))
    }

    // ---- Sort and categories -----------------------------------------------------------------

    private fun sort(editor: DrawerEditor, org: DrawerOrganization) {
        val choices = listOf(
            DrawerSort.ALPHABETICAL to R.string.drawer_org_sort_alpha,
            DrawerSort.INSTALLED to R.string.drawer_org_sort_installed,
            DrawerSort.USAGE to R.string.drawer_org_sort_usage,
            DrawerSort.MANUAL to R.string.drawer_org_sort_manual,
        )
        root.addView(ui.heading(ui.string(R.string.drawer_org_sort_heading)))
        root.addView(ui.card(choices.map { (sort, title) ->
            ui.radioRow(ui.string(title), if (sort == DrawerSort.MANUAL) ui.string(R.string.drawer_org_sort_manual_summary) else null, org.sort == sort) {
                editor.update { DrawerOrganizationEdits.setSort(it, sort) }
                render()
            }
        }))
    }

    private fun categories(editor: DrawerEditor, org: DrawerOrganization, apps: List<DrawerApp>) {
        root.addView(ui.heading(ui.string(R.string.drawer_org_categories_heading)))
        val rows = ArrayList<OrganizeRow>()
        rows += ui.switchRow(ui.string(R.string.drawer_org_categories_title), ui.string(R.string.drawer_org_categories_summary), org.smartCategories) { on ->
            editor.update { DrawerOrganizationEdits.setSmartCategories(it, on) }
            render()
        }
        if (org.smartCategories) {
            val set = org.categoryOverrides.size
            rows += ui.row(
                ui.string(R.string.drawer_org_category_change_title),
                if (set == 0) ui.string(R.string.drawer_org_category_change_none) else ui.strings.getQuantityString(R.plurals.drawer_org_category_change_summary, set, set),
            ) { DrawerCategoryPicker.open(context, ui, editor, apps) { render() } }
        }
        root.addView(ui.card(rows))
    }

    // ---- Folders and tabs --------------------------------------------------------------------

    private fun folders(editor: DrawerEditor, org: DrawerOrganization, apps: List<DrawerApp>) {
        val byPackage = apps.associateBy { it.packageName }
        root.addView(ui.heading(ui.string(R.string.drawer_org_folders_heading)))
        val rows = ArrayList<OrganizeRow>()
        for (folder in org.folders) {
            rows += ui.row(
                folder.name,
                countText(folder.apps.count { it in byPackage }),
                start = ui.folderPreview(folder, byPackage),
            ) { openGroup(editor, apps, isFolder = true, id = folder.id, name = folder.name) }
        }
        val canAdd = DrawerOrganizationEdits.canAddFolder(org)
        rows += ui.row(
            ui.string(R.string.drawer_org_folder_new),
            if (canAdd) ui.string(R.string.drawer_org_folder_new_summary) else ui.string(R.string.drawer_org_folder_limit, DrawerOrganizationFormat.MAX_GROUPS),
        ) {
            ui.askName(ui.string(R.string.drawer_org_name_new_folder), ui.string(R.string.drawer_org_folder_default_name), ui.string(R.string.drawer_org_name_create)) { name ->
                var made: DrawerDrop? = null
                editor.update { current -> DrawerOrganizationEdits.addFolder(current, name).also { made = it }?.organization ?: current }
                made?.createdFolder?.let { openGroup(editor, apps, isFolder = true, id = it, name = name) }
                render()
            }
        }.also { it.enabled = canAdd }
        root.addView(ui.card(rows))
    }

    private fun tabs(editor: DrawerEditor, org: DrawerOrganization, apps: List<DrawerApp>) {
        val installed = apps.mapTo(HashSet()) { it.packageName }
        root.addView(ui.heading(ui.string(R.string.drawer_org_tabs_heading)))
        val rows = ArrayList<OrganizeRow>()
        for (tab in org.tabs) {
            rows += ui.row(tab.name, countText(tab.apps.count { it in installed })) {
                openGroup(editor, apps, isFolder = false, id = tab.id, name = tab.name)
            }
        }
        val canAdd = DrawerOrganizationEdits.canAddTab(org)
        rows += ui.row(
            ui.string(R.string.drawer_org_tab_new),
            if (canAdd) ui.string(R.string.drawer_org_tab_new_summary) else ui.string(R.string.drawer_org_tab_limit, DrawerOrganizationFormat.MAX_GROUPS),
        ) {
            ui.askName(ui.string(R.string.drawer_org_name_new_tab), ui.string(R.string.drawer_org_tab_default_name), ui.string(R.string.drawer_org_name_create)) { name ->
                var made: DrawerDrop? = null
                editor.update { current -> DrawerOrganizationEdits.addTab(current, name).also { made = it }?.organization ?: current }
                made?.createdFolder?.let { openGroup(editor, apps, isFolder = false, id = it, name = name) }
                render()
            }
        }.also { it.enabled = canAdd }
        root.addView(ui.card(rows))
    }

    private fun countText(count: Int): String =
        if (count == 0) ui.string(R.string.drawer_org_apps_none) else ui.strings.getQuantityString(R.plurals.drawer_org_apps_count, count, count)

    private fun openGroup(editor: DrawerEditor, apps: List<DrawerApp>, isFolder: Boolean, id: String, name: String) {
        PageHost.open(context, name) { screen ->
            DrawerGroupScreen(DrawerUi(screen, ui.strings), DrawerEditor(preferences, editor.modeId), apps, isFolder, id) { render() }.show()
        }
    }

    // ---- Manual order ------------------------------------------------------------------------

    private fun manualOrder(editor: DrawerEditor, org: DrawerOrganization, apps: List<DrawerApp>) {
        val byPackage = apps.associateBy { it.packageName }
        var items = DrawerOrganizationEdits.manualItems(org, apps.map { it.packageName to it.label })
        val folders = org.folders.associateBy { it.id }

        root.addView(ui.heading(ui.string(R.string.drawer_org_order_heading)))
        root.addView(ui.note(ui.string(R.string.drawer_org_order_hint)))
        val rows = items.map { item -> orderRow(item, byPackage, folders) }
        val list = DragList(
            context,
            rows,
            ui.string(R.string.drawer_org_order_up),
            ui.string(R.string.drawer_org_order_down),
            onMove = { from, to ->
                items = DrawerOrganizationEdits.move(items, from, to)
                val order = items
                editor.update { DrawerOrganizationEdits.withOrder(it, order) }
            },
            canMerge = { from, target -> DrawerOrganizationEdits.canDrop(items, from, target) },
            onMerge = { from, target ->
                val order = items
                editor.update { current ->
                    DrawerOrganizationEdits.drop(current, order, from, target, ui.string(R.string.drawer_org_folder_default_name))?.organization ?: current
                }
                render()
            },
        )
        root.addView(list)
    }

    /** One app or folder of the order: a handle to drag by, its icon and its name. */
    private fun orderRow(item: DrawerItem, byPackage: Map<String, DrawerApp>, folders: Map<String, DrawerFolder>): View {
        val app = (item as? DrawerItem.App)?.let { byPackage[it.packageName] }
        val folder = (item as? DrawerItem.Folder)?.let { folders[it.id] }
        val name = app?.label ?: folder?.name ?: item.key
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = ui.dp(64f)
            setPadding(ui.dp(8f), ui.dp(4f), ui.dp(20f), ui.dp(4f))
            background = ExpressiveShapes.rounded(ExpressiveRole.SURFACE_BRIGHT.of(context), ui.dp(20f).toFloat())
            addView(ImageView(context).apply {
                setImageDrawable(ui.strings.getDrawable(R.drawable.ic_glance_drag, null)?.mutate())
                imageTintList = ColorStateList.valueOf(ExpressiveRole.ON_SURFACE_VARIANT.of(context))
                setPadding(ui.dp(12f), ui.dp(12f), ui.dp(12f), ui.dp(12f))
                tag = DragList.HANDLE
                contentDescription = ui.string(R.string.drawer_org_order_handle)
            }, LinearLayout.LayoutParams(ui.dp(48f), ui.dp(48f)))
            when {
                app != null -> addView(ui.appIcon(app), LinearLayout.LayoutParams(ui.dp(DrawerUi.ICON_DP), ui.dp(DrawerUi.ICON_DP)).apply { marginEnd = ui.dp(16f) })
                folder != null -> addView(ui.folderPreview(folder, byPackage), LinearLayout.LayoutParams(ui.dp(DrawerUi.ICON_DP), ui.dp(DrawerUi.ICON_DP)).apply { marginEnd = ui.dp(16f) })
            }
            addView(TextView(context).apply {
                text = name
                ExpressiveType.BODY_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (folder != null) {
                addView(TextView(context).apply {
                    text = countText(folder.apps.count { it in byPackage })
                    ExpressiveType.LABEL_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE_VARIANT)
                })
            }
            contentDescription = name
        }
    }
}

/** The page where each app's smart category is chosen, from Organize apps or from a category chip's menu. */
internal object DrawerCategoryPicker {

    /** Opens the page where each app's smart category is chosen, over [from]; [onDone] runs when it closes. */
    fun open(from: Context, ui: DrawerUi, editor: DrawerEditor, apps: List<DrawerApp>, onDone: () -> Unit) {
        PageHost.open(from, ui.string(R.string.drawer_org_category_pick_title)) { screen ->
            val pickerUi = DrawerUi(screen, ui.strings)
            lateinit var picker: DrawerAppPickerScreen
            picker = DrawerAppPickerScreen(
                pickerUi,
                apps,
                title = pickerUi.string(R.string.drawer_org_category_pick_title),
                description = pickerUi.string(R.string.drawer_org_category_pick_description),
                summaryOf = { app -> editor.current().categoryOverrides[app.packageName]?.let { categoryName(pickerUi, it) } },
                onPick = { app -> chooseCategory(pickerUi, editor, app) { picker.refresh() } },
                onDone = { onDone() },
            )
            picker.show()
        }
    }

    private fun chooseCategory(pickerUi: DrawerUi, editor: DrawerEditor, app: DrawerApp, then: () -> Unit) {
        val choices = listOf<Pair<String?, CharSequence>>(null to categoryName(pickerUi, null)) +
            (DrawerOrganization.NO_CATEGORY to categoryName(pickerUi, DrawerOrganization.NO_CATEGORY)) +
            DrawerCategory.entries.map { it.key to categoryName(pickerUi, it.key) }
        FocusPagesDialog.choose(
            pickerUi.context,
            pickerUi.strings,
            app.label,
            choices,
            editor.current().categoryOverrides[app.packageName],
        ) { value, _ ->
            editor.update { DrawerOrganizationEdits.setCategory(it, app.packageName, value) }
            then()
        }
    }

    /** A category's name, [key] null for automatic. */
    fun categoryName(ui: DrawerUi, key: String?): String = ui.string(
        when (key) {
            null -> R.string.drawer_org_category_automatic
            DrawerOrganization.NO_CATEGORY -> R.string.drawer_org_category_none
            DrawerCategory.GAMES.key -> R.string.drawer_org_category_games
            DrawerCategory.FINANCE.key -> R.string.drawer_org_category_finance
            DrawerCategory.SOCIAL.key -> R.string.drawer_org_category_social
            DrawerCategory.SHOPPING.key -> R.string.drawer_org_category_shopping
            else -> R.string.drawer_org_category_productivity
        },
    )
}
