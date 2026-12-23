package my.github.MrxSiN.pixellauncherevolved.wallpaper

import android.content.SharedPreferences

/**
 * Which home screen and which Mode has which picture, in the launcher's own
 * preference file, beside what [my.github.MrxSiN.pixellauncherevolved.focus.FocusStore]
 * keeps.
 *
 * A screen's picture is keyed by its id, which putting pages in a new order
 * changes and removing a page frees for the next one, so both are followed here.
 */
class PageWallpaperStore(private val preferences: SharedPreferences) {

    fun pages(): Map<Int, WallpaperSpec> = read(PAGE).mapNotNull { (key, spec) -> key.toIntOrNull()?.let { it to spec } }.toMap()

    fun modes(): Map<String, WallpaperSpec> = read(MODE)

    fun setPage(screen: Int, spec: WallpaperSpec?) = write(PAGE + screen, spec)

    fun setMode(modeId: String, spec: WallpaperSpec?) = write(MODE + modeId, spec)

    /** Replaces every picture at once: what "use everywhere" and its undo write. */
    fun replace(pages: Map<Int, WallpaperSpec>, modes: Map<String, WallpaperSpec>) {
        val editor = preferences.edit()
        for (key in preferences.all.keys) if (key.startsWith(PAGE) || key.startsWith(MODE)) editor.remove(key)
        pages.forEach { (screen, spec) -> editor.putString(PAGE + screen, spec.encode()) }
        modes.forEach { (mode, spec) -> editor.putString(MODE + mode, spec.encode()) }
        editor.apply()
    }

    fun renumber(mapping: Map<Int, Int>) {
        val pages = pages()
        if (mapping.keys.any(pages::containsKey)) replace(WallpaperPlan.renumber(pages, mapping), modes())
    }

    fun forgetPages(screens: Set<Int>) {
        val pages = pages()
        if (screens.any(pages::containsKey)) replace(pages - screens, modes())
    }

    fun forgetModesExcept(existing: Set<String>) {
        val modes = modes()
        if (modes.keys.any { it !in existing }) replace(pages(), modes.filterKeys { it in existing })
    }

    /** The picture files still in use. */
    fun files(): Set<String> = (pages().values + modes().values).mapTo(HashSet(), WallpaperSpec::file)

    private fun read(prefix: String): Map<String, WallpaperSpec> =
        preferences.all.entries.mapNotNull { (key, value) ->
            if (!key.startsWith(prefix)) return@mapNotNull null
            WallpaperSpec.decode(value as? String)?.let { key.removePrefix(prefix) to it }
        }.toMap()

    private fun write(key: String, spec: WallpaperSpec?) {
        val editor = preferences.edit()
        if (spec == null) editor.remove(key) else editor.putString(key, spec.encode())
        editor.apply()
    }

    companion object {
        /** `page_wallpaper_<screenId>`. */
        const val PAGE = "page_wallpaper_"

        /** `focus_wallpaper_<modeId>`; also what [my.github.MrxSiN.pixellauncherevolved.focus.ModeOverrides] picks the winner from. */
        const val MODE = "focus_wallpaper_"
    }
}
