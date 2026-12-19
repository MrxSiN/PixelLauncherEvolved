package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.content.SharedPreferences

import my.github.MrxSiN.pixellauncherevolved.focus.ModeOverrides

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** How All apps is ordered. Stored by [key], so the names can change. */
enum class DrawerSort(val key: String) {
    ALPHABETICAL("alpha"),
    INSTALLED("installed"),
    USAGE("usage"),
    MANUAL("manual");

    companion object {
        fun of(key: String?): DrawerSort = entries.firstOrNull { it.key == key } ?: ALPHABETICAL
    }
}

/**
 * The smart categories, each with the `ApplicationInfo.category` values that put an app in it
 * (Android declares no finance or shopping category: those come from [DrawerCategoryData] and
 * from a person's own choice, [DrawerOrganization.categoryOverrides]).
 */
enum class DrawerCategory(val key: String, val androidCategories: IntArray) {
    GAMES("games", intArrayOf(CATEGORY_GAME)),
    FINANCE("finance", intArrayOf()),
    SOCIAL("social", intArrayOf(CATEGORY_SOCIAL)),
    SHOPPING("shopping", intArrayOf()),
    PRODUCTIVITY("productivity", intArrayOf(CATEGORY_PRODUCTIVITY));

    companion object {
        fun of(key: String?): DrawerCategory? = entries.firstOrNull { it.key == key }

        /** The category an app's own declaration puts it in, or null. */
        fun ofAndroid(category: Int): DrawerCategory? = entries.firstOrNull { category in it.androidCategories }
    }
}

/** `ApplicationInfo.CATEGORY_GAME`, `CATEGORY_SOCIAL`, `CATEGORY_PRODUCTIVITY` (platform API constants). */
private const val CATEGORY_GAME = 0
private const val CATEGORY_SOCIAL = 4
private const val CATEGORY_PRODUCTIVITY = 7

/**
 * A folder in All apps. Apps are named by package, as hidden apps and a Mode's drawer apps are.
 * @property color an ARGB colour, or null for the wallpaper's (dynamic) colour.
 */
data class DrawerFolder(val id: String, val name: String, val apps: List<String>, val color: Int? = null)

/** A tab of a person's own: a named group of apps. */
data class DrawerTab(val id: String, val name: String, val apps: List<String>)

/**
 * How All apps is organized, everywhere or for one Mode.
 *
 * @property order the manual order ([DrawerSort.MANUAL]): packages and [folderKey]s; anything not
 * in it follows, alphabetically.
 * @property smartCategories whether the smart category tabs are shown.
 * @property categoryOverrides a person's own category for a package; [NO_CATEGORY] takes it out of all.
 */
data class DrawerOrganization(
    val sort: DrawerSort = DrawerSort.ALPHABETICAL,
    val folders: List<DrawerFolder> = emptyList(),
    val tabs: List<DrawerTab> = emptyList(),
    val smartCategories: Boolean = false,
    val order: List<String> = emptyList(),
    val categoryOverrides: Map<String, String> = emptyMap(),
) {
    val isEmpty: Boolean
        get() = sort == DrawerSort.ALPHABETICAL && folders.isEmpty() && tabs.isEmpty() && !smartCategories &&
            order.isEmpty() && categoryOverrides.isEmpty()

    /** The folder [packageName] is in; an app is in one folder at most, the first that lists it. */
    fun folderOf(packageName: String): DrawerFolder? = folders.firstOrNull { packageName in it.apps }

    /** The smart category of [packageName]: a person's choice, else the data file's, else the app's own. */
    fun categoryOf(packageName: String, androidCategory: Int, data: DrawerCategoryData): DrawerCategory? {
        categoryOverrides[packageName]?.let { return DrawerCategory.of(it) }
        return data.categoryOf(packageName) ?: DrawerCategory.ofAndroid(androidCategory)
    }

    companion object {
        val NONE = DrawerOrganization()
        const val NO_CATEGORY = "none"
        fun folderKey(id: String) = "folder:$id"
    }
}

/** Packages Android files under no category that a smart category still claims, read from an asset. */
class DrawerCategoryData(private val byPackage: Map<String, DrawerCategory>) {
    fun categoryOf(packageName: String): DrawerCategory? = byPackage[packageName]

    companion object {
        val NONE = DrawerCategoryData(emptyMap())

        /** `{"finance":["com.example.bank"],"shopping":[...]}`; unknown categories are skipped. */
        fun read(text: String): DrawerCategoryData {
            val json = try { JSONObject(text) } catch (_: JSONException) { return NONE }
            val map = HashMap<String, DrawerCategory>()
            for (key in json.keys()) {
                val category = DrawerCategory.of(key) ?: continue
                val apps = json.optJSONArray(key) ?: continue
                for (i in 0 until apps.length()) apps.optString(i).takeIf { it.isNotBlank() }?.let { map.putIfAbsent(it, category) }
            }
            return DrawerCategoryData(map)
        }
    }
}

/**
 * The organization as stored text. JSON, as app labels are: names are free text.
 * ```
 * {"version":1,"sort":"manual","smart":true,"order":["com.a","folder:f1"],
 *  "folders":[{"id":"f1","name":"Work","color":null,"apps":["com.b"]}],
 *  "tabs":[{"id":"t1","name":"Daily","apps":["com.c"]}],"categories":{"com.d":"finance"}}
 * ```
 * A newer version reads as [DrawerOrganization.NONE]; bad entries are skipped and the rest kept.
 */
object DrawerOrganizationFormat {

    const val VERSION = 1

    /** Bounds that keep a hand-edited or imported file from stalling a list rebuild. */
    const val MAX_NAME = 40
    const val MAX_GROUPS = 64
    const val MAX_APPS = 2000

    fun write(org: DrawerOrganization): String = toJson(org).toString()

    fun toJson(org: DrawerOrganization): JSONObject = JSONObject().apply {
        put("version", VERSION)
        put("sort", org.sort.key)
        put("smart", org.smartCategories)
        put("order", JSONArray(org.order))
        put("folders", JSONArray().apply {
            for (f in org.folders) put(JSONObject().apply {
                put("id", f.id); put("name", f.name); put("color", f.color ?: JSONObject.NULL); put("apps", JSONArray(f.apps))
            })
        })
        put("tabs", JSONArray().apply {
            for (t in org.tabs) put(JSONObject().apply { put("id", t.id); put("name", t.name); put("apps", JSONArray(t.apps)) })
        })
        put("categories", JSONObject().apply { for ((p, c) in org.categoryOverrides.toSortedMap()) put(p, c) })
    }

    fun read(text: String?): DrawerOrganization {
        if (text.isNullOrBlank()) return DrawerOrganization.NONE
        val json = try { JSONObject(text) } catch (_: JSONException) { return DrawerOrganization.NONE }
        return fromJson(json)
    }

    fun fromJson(json: JSONObject): DrawerOrganization {
        if (json.optInt("version", -1) !in 1..VERSION) return DrawerOrganization.NONE
        val ids = HashSet<String>()
        val folders = objects(json.optJSONArray("folders")).mapNotNull { o ->
            val id = o.optString("id").takeIf { it.isNotBlank() && ids.add(it) } ?: return@mapNotNull null
            DrawerFolder(id, name(o), strings(o.optJSONArray("apps")), if (o.isNull("color") || !o.has("color")) null else o.optInt("color"))
        }
        val tabs = objects(json.optJSONArray("tabs")).mapNotNull { o ->
            val id = o.optString("id").takeIf { it.isNotBlank() && ids.add(it) } ?: return@mapNotNull null
            DrawerTab(id, name(o), strings(o.optJSONArray("apps")))
        }
        val categories = HashMap<String, String>()
        json.optJSONObject("categories")?.let { c ->
            for (p in c.keys()) {
                val v = c.optString(p)
                if (p.isNotBlank() && (v == DrawerOrganization.NO_CATEGORY || DrawerCategory.of(v) != null)) categories[p] = v
                if (categories.size >= MAX_APPS) break
            }
        }
        return DrawerOrganization(
            sort = DrawerSort.of(json.optString("sort")),
            folders = folders.take(MAX_GROUPS),
            tabs = tabs.take(MAX_GROUPS),
            smartCategories = json.optBoolean("smart", false),
            order = strings(json.optJSONArray("order")),
            categoryOverrides = categories,
        )
    }

    /** What a typed name is kept as: control characters to spaces, trimmed, cut at [MAX_NAME] code points. */
    fun normalizeName(text: CharSequence): String {
        val cleaned = buildString(text.length) { for (c in text) append(if (Character.isISOControl(c)) ' ' else c) }.trim()
        return if (cleaned.codePointCount(0, cleaned.length) <= MAX_NAME) cleaned
        else cleaned.substring(0, cleaned.offsetByCodePoints(0, MAX_NAME)).trimEnd()
    }

    private fun name(o: JSONObject) = normalizeName(o.optString("name"))

    private fun objects(array: JSONArray?): List<JSONObject> =
        if (array == null) emptyList() else (0 until array.length()).mapNotNull(array::optJSONObject)

    /** Distinct non-blank strings, in order, at most [MAX_APPS]. */
    private fun strings(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val seen = LinkedHashSet<String>()
        for (i in 0 until array.length()) {
            array.optString(i).takeIf { it.isNotBlank() }?.let(seen::add)
            if (seen.size >= MAX_APPS) break
        }
        return seen.toList()
    }
}

/**
 * Where the organization is kept: [KEY] for everywhere, [MODE_KEY]`<modeId>` for one Mode
 * ([my.github.MrxSiN.pixellauncherevolved.focus.ModeOverrides] picks the winning Mode). In the
 * module's preference file, which Home settings writes and the launcher reads, in one process.
 */
class DrawerOrganizationStore(private val preferences: SharedPreferences) {

    private var lastText: String? = null
    private var last: DrawerOrganization = DrawerOrganization.NONE

    /** Everywhere ([modeId] null) or one Mode's. Parsed only when the text changed. */
    fun read(modeId: String? = null): DrawerOrganization {
        val text = preferences.getString(keyOf(modeId), null)
        if (text == lastText) return last
        return DrawerOrganizationFormat.read(text).also { lastText = text; last = it }
    }

    fun write(org: DrawerOrganization, modeId: String? = null) {
        val editor = preferences.edit()
        if (org.isEmpty) editor.remove(keyOf(modeId)) else editor.putString(keyOf(modeId), DrawerOrganizationFormat.write(org))
        editor.apply()
    }

    /** Every Mode that keeps an organization of its own, by id. */
    fun modes(): Map<String, DrawerOrganization> = preferences.all.mapNotNull { (key, value) ->
        if (!key.startsWith(MODE_KEY) || value !is String) null else key.removePrefix(MODE_KEY) to DrawerOrganizationFormat.read(value)
    }.toMap()

    companion object {
        const val KEY = "app_drawer_organization"
        const val MODE_KEY = ModeOverrides.DRAWER_ORG_KEY
        fun keyOf(modeId: String?) = if (modeId == null) KEY else MODE_KEY + modeId
    }
}
