package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.content.SharedPreferences

/**
 * Every drawer organization a person made: the one for everywhere, and one per Mode that has its
 * own. A Mode's organization stays whatever its id, even for a Mode this phone does not have
 * (it simply never applies), so a backup carries it to the phone that does.
 */
data class DrawerOrganizations(
    val everywhere: DrawerOrganization = DrawerOrganization.NONE,
    val modes: Map<String, DrawerOrganization> = emptyMap(),
) {
    val isEmpty: Boolean get() = everywhere.isEmpty && modes.isEmpty()
}

/** Reads every drawer organization out of the module's preferences and writes a set of them back. */
class DrawerBackup(private val preferences: SharedPreferences) {

    fun snapshot(): DrawerOrganizations {
        val store = DrawerOrganizationStore(preferences)
        return DrawerOrganizations(store.read(), store.modes())
    }

    /** Replaces what is stored with [organizations]: an organization not in it is gone. */
    fun restore(organizations: DrawerOrganizations) {
        val store = DrawerOrganizationStore(preferences)
        store.write(organizations.everywhere)
        val editor = preferences.edit()
        for (id in store.modes().keys) editor.remove(DrawerOrganizationStore.keyOf(id))
        for ((id, org) in organizations.modes) putOwn(editor, id, org)
        editor.apply()
    }

    companion object {
        /**
         * A Mode's own organization, even an empty one: an empty organization of its own is
         * different from none (the Mode then follows everywhere), so unlike
         * [DrawerOrganizationStore.write] it is kept.
         */
        fun putOwn(editor: SharedPreferences.Editor, modeId: String, org: DrawerOrganization) {
            editor.putString(DrawerOrganizationStore.keyOf(modeId), DrawerOrganizationFormat.write(org))
        }
    }
}
