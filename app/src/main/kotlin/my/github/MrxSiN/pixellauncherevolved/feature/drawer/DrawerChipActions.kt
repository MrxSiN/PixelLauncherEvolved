package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.content.SharedPreferences
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.view.View

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.core.Logger

/**
 * What a long-press on a drawer chip offers ([DrawerChipMenu]), and doing it.
 *
 * - **All**: the sort, as four connected buttons that apply at once; a new tab, named and then filled;
 *   Organize apps.
 * - **A tab**: rename; choose its apps; move it left or right along the row, the menu staying up; delete,
 *   on a second tap.
 * - **A smart category**: change an app's category; turn smart categories off, on a second tap; Organize apps.
 *
 * Every change goes through a [DrawerEditor] on the organization the drawer shows (a Mode's own while one
 * applies, [ownMode]), and the list is built again at once ([rebuild]). Pages (the app pickers, Organize
 * apps) open over the drawer as Settings screens; the launcher builds the list again as it comes back.
 */
internal class DrawerChipActions(
    private val strings: Resources,
    private val logger: Logger,
    private val preferences: SharedPreferences,
    private val model: DrawerChipModel,
    private val organization: () -> DrawerOrganization,
    private val ownMode: () -> String?,
    private val membersOf: (DrawerChip, DrawerOrganization) -> List<Any>,
    private val iconOf: (Any) -> Drawable?,
    private val select: (String, Boolean) -> Unit,
    /** Builds the list again; true fades it across, as for a new sort. */
    private val rebuild: (Boolean) -> Unit,
    private val openOrganize: (View) -> Unit,
) {

    private var menu: DrawerChipMenu? = null

    /** Opens the menu for [chip] at its [view], closing one already open. */
    fun open(chip: DrawerChip, view: View) {
        menu?.dismiss()
        val opened = DrawerChipMenu(view, strings)
        opened.onGone = { if (menu === opened) menu = null }
        menu = opened
        opened.show(spec(chip.id, view))
    }

    private fun spec(id: String, view: View): DrawerChipMenu.Spec {
        val chip = model.chips.firstOrNull { it.id == id } ?: DrawerChip(DrawerTabs.ALL, null, null)
        val org = organization()
        val editor = DrawerEditor(preferences, ownMode())
        val members = membersOf(chip, org)
        val kind = when {
            chip.isAll -> R.string.drawer_menu_kind_all
            chip.tab != null -> R.string.drawer_menu_kind_tab
            else -> R.string.drawer_menu_kind_category
        }
        val subtitle = strings.getString(R.string.drawer_menu_subtitle, strings.getString(kind), strings.getQuantityString(R.plurals.drawer_menu_apps, members.size, members.size))
        val entries = when {
            chip.isAll -> allEntries(org, editor, view)
            chip.tab != null -> tabEntries(chip.tab, org, editor, view)
            else -> categoryEntries(chip, editor, view)
        }
        return DrawerChipMenu.Spec(model.label(chip), subtitle, members.asSequence().mapNotNull(iconOf).take(FAN).toList(), entries)
    }

    private fun allEntries(org: DrawerOrganization, editor: DrawerEditor, view: View): List<DrawerChipMenu.Entry> {
        val entries = ArrayList<DrawerChipMenu.Entry>()
        entries += DrawerChipMenu.Choice(
            text(R.string.drawer_menu_sort),
            SORTS.map { text(it.second) },
            SORTS.indexOfFirst { it.first == org.sort }.coerceAtLeast(0),
        ) { index ->
            editor.update { DrawerOrganizationEdits.setSort(it, SORTS[index].first) }
            rebuild(true)
        }
        if (DrawerOrganizationEdits.canAddTab(org)) {
            entries += DrawerChipMenu.Action(R.drawable.ic_drawer_menu_add, text(R.string.drawer_menu_new_tab)) { newTab(editor, view) }
        }
        entries += DrawerChipMenu.Action(R.drawable.ic_drawer_menu_tune, text(R.string.drawer_org_title)) { openOrganize(view) }
        return entries
    }

    private fun tabEntries(tab: DrawerTab, org: DrawerOrganization, editor: DrawerEditor, view: View): List<DrawerChipMenu.Entry> {
        val entries = ArrayList<DrawerChipMenu.Entry>()
        entries += DrawerChipMenu.Action(R.drawable.ic_drawer_menu_rename, text(R.string.drawer_menu_rename)) {
            ui(view).askName(text(R.string.drawer_org_name_rename_tab), tab.name, text(R.string.drawer_org_name_save)) { name ->
                editor.update { DrawerOrganizationEdits.renameTab(it, tab.id, name) }
                rebuild(false)
            }
        }
        entries += DrawerChipMenu.Action(R.drawable.ic_drawer_menu_apps, text(R.string.drawer_menu_choose_apps)) { chooseApps(editor, view, tab.id, tab.name) }
        val at = org.tabs.indexOfFirst { it.id == tab.id }
        if (org.tabs.size > 1 && at >= 0) {
            val move = { by: Int ->
                editor.update { DrawerOrganizationEdits.moveTab(it, tab.id, by) }
                rebuild(false)
                menu?.update(spec(tab.id, view))
            }
            entries += DrawerChipMenu.Move(
                text(R.string.drawer_menu_move), text(R.string.drawer_menu_move_left), text(R.string.drawer_menu_move_right),
                canLeft = at > 0, canRight = at < org.tabs.lastIndex,
                onLeft = { move(-1) }, onRight = { move(1) },
            )
        }
        entries += DrawerChipMenu.Action(
            R.drawable.ic_drawer_menu_delete, text(R.string.drawer_menu_delete_tab), danger = true, confirm = text(R.string.drawer_menu_confirm),
        ) {
            editor.update { DrawerOrganizationEdits.deleteTab(it, tab.id) }
            if (model.selected == tab.id) select(DrawerTabs.ALL, true) else rebuild(false)
        }
        return entries
    }

    private fun categoryEntries(chip: DrawerChip, editor: DrawerEditor, view: View): List<DrawerChipMenu.Entry> = listOf(
        DrawerChipMenu.Action(R.drawable.ic_drawer_menu_category, text(R.string.drawer_org_category_change_title)) {
            DrawerApps.load(view.context, logger) { apps -> DrawerCategoryPicker.open(view.context, ui(view), editor, apps) { rebuild(false) } }
        },
        DrawerChipMenu.Action(
            R.drawable.ic_drawer_menu_off, text(R.string.drawer_menu_categories_off), danger = true, confirm = text(R.string.drawer_menu_confirm),
        ) {
            editor.update { DrawerOrganizationEdits.setSmartCategories(it, false) }
            if (model.selected == chip.id) select(DrawerTabs.ALL, true) else rebuild(false)
        },
        DrawerChipMenu.Action(R.drawable.ic_drawer_menu_tune, text(R.string.drawer_org_title)) { openOrganize(view) },
    )

    /** Names a new tab, makes it, shows it, and opens its app picker so it does not stand empty. */
    private fun newTab(editor: DrawerEditor, view: View) {
        ui(view).askName(text(R.string.drawer_org_name_new_tab), text(R.string.drawer_org_tab_default_name), text(R.string.drawer_org_name_create)) { name ->
            var made: DrawerDrop? = null
            editor.update { current -> DrawerOrganizationEdits.addTab(current, name).also { made = it }?.organization ?: current }
            val id = made?.createdFolder ?: return@askName
            rebuild(false)
            select(id, true)
            chooseApps(editor, view, id, name)
        }
    }

    private fun chooseApps(editor: DrawerEditor, view: View, id: String, name: String) {
        DrawerApps.load(view.context, logger) { apps ->
            DrawerGroupPicker.open(view.context, ui(view), editor, apps, isFolder = false, id = id, groupName = name) { rebuild(false) }
        }
    }

    private fun ui(view: View) = DrawerUi(view.context, strings)

    private fun text(id: Int): String = strings.getString(id)

    private companion object {
        /** How many of a chip's apps its menu's header shows. */
        const val FAN = 4

        val SORTS = listOf(
            DrawerSort.ALPHABETICAL to R.string.drawer_menu_sort_alpha,
            DrawerSort.INSTALLED to R.string.drawer_menu_sort_installed,
            DrawerSort.USAGE to R.string.drawer_menu_sort_usage,
            DrawerSort.MANUAL to R.string.drawer_menu_sort_manual,
        )
    }
}
