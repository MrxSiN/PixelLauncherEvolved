package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.content.SharedPreferences

import my.github.MrxSiN.pixellauncherevolved.focus.ModeOverrides

/**
 * The organization one page edits, everywhere ([modeId] null) or for one Mode, read from and
 * written to the module's preferences on every change, through [DrawerOrganizationStore].
 *
 * Nothing is held between calls: the Organize apps screen and the folder page it opens both go
 * through one of these, so each always starts from what is stored and neither can undo the other.
 * The launcher picks a stored change up when it next resumes.
 */
internal class DrawerEditor(private val preferences: SharedPreferences, val modeId: String?) {

    private val store = DrawerOrganizationStore(preferences)

    fun current(): DrawerOrganization = store.read(modeId)

    /** Applies [change] to what is stored, writes the result when it differs, and returns it. */
    fun update(change: (DrawerOrganization) -> DrawerOrganization): DrawerOrganization {
        val before = current()
        val after = change(before)
        if (after != before) save(after)
        return after
    }

    /** Whether there is an organization to edit: always for everywhere, only a Mode's own for a Mode. */
    fun hasOwn(): Boolean = modeId == null || preferences.contains(DrawerOrganizationStore.keyOf(modeId))

    /** Gives the Mode an organization of its own, starting as [from]. */
    fun createOwn(from: DrawerOrganization) {
        if (modeId != null) save(from)
    }

    /** Takes the Mode's own organization away: it follows everywhere again. */
    fun removeOwn() {
        if (modeId == null) return
        preferences.edit().remove(DrawerOrganizationStore.keyOf(modeId)).apply()
        ModeOverrides.recompute(preferences)
    }

    private fun save(org: DrawerOrganization) {
        if (modeId == null) {
            store.write(org)
            return
        }
        // A Mode's own organization is kept even when empty: it is then a plain drawer, where no
        // organization of its own would follow everywhere.
        preferences.edit().also { DrawerBackup.putOwn(it, modeId, org) }.apply()
        ModeOverrides.recompute(preferences)
    }
}
