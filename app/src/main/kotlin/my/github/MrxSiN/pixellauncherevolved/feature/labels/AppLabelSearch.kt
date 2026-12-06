package my.github.MrxSiN.pixellauncherevolved.feature.labels

import android.os.Process
import android.os.UserHandle
import android.os.UserManager

import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method

import my.github.MrxSiN.pixellauncherevolved.core.Invoke
import my.github.MrxSiN.pixellauncherevolved.core.Reflect
import my.github.MrxSiN.pixellauncherevolved.feature.apps.EffectiveHiddenApps
import my.github.MrxSiN.pixellauncherevolved.feature.search.SearchResultItems
import my.github.MrxSiN.pixellauncherevolved.feature.search.SearchTargets
import my.github.MrxSiN.pixellauncherevolved.feature.search.isApp
import my.github.MrxSiN.pixellauncherevolved.hook.FeatureContext
import my.github.MrxSiN.pixellauncherevolved.labels.AppLabels
import my.github.MrxSiN.pixellauncherevolved.labels.Profiles
import my.github.MrxSiN.pixellauncherevolved.settings.LauncherSettings

/**
 * Finds a renamed app by the name it was given.
 *
 * The app drawer's search is answered by a search service (the platform's, or
 * the Google app's through a connector on later builds), which knows each app
 * by its own label and has never heard of this one. Every answer, whichever
 * service gave it, reaches the drawer through one launcher call, and that call
 * is where this adds to it: a renamed app whose new name matches what is typed
 * is put at the head of the results, as the drawer's own app entry (the one
 * the launcher's on-device search makes for an app). An app the service
 * already found is not added twice, and typing the app's own label still finds
 * it, because that is the service's answer and it is left alone.
 *
 * ```
 * ActivityAllAppsContainerView.setSearchResults(ArrayList<AdapterItem>, boolean)
 *   mSearchUiManager.getEditText()               what was typed
 *   mAllAppsStore.mApps                          the drawer's own app entries
 * new BaseAllAppsAdapter.AdapterItem(VIEW_TYPE_ICON).itemInfo = app
 * ```
 *
 * Matching is the launcher's own (`StringMatcherUtility`), word starts and
 * all, so a name is found the way a label is found.
 *
 * Apps of a profile that is paused or locked (a work profile switched off, a
 * locked private space) are never added: their names must not surface while
 * the apps themselves are hidden. Neither are apps hidden from the drawer.
 */
internal object AppLabelSearch {

    fun install(context: FeatureContext) {
        val parts = runCatching { Parts(context) }
            .onFailure { context.logger.warn("App labels: search finds apps by their own labels only", it) }
            .getOrNull() ?: return
        val users = context.appContext.getSystemService(UserManager::class.java)
        val me = Process.myUserHandle()
        val hidden = EffectiveHiddenApps(LauncherSettings.preferences(context.appContext))

        context.xposed.hook(parts.show).intercept { chain ->
            val labels = AppLabels.current()
            val results = chain.getArg(0) as? ArrayList<*>
            if (!labels.hasNames() || AppLabels.homeOnly() || results == null) return@intercept chain.proceed()

            val added = runCatching {
                val typed = parts.typed(chain.thisObject) ?: return@runCatching null
                val matches = parts.matches(labels, typed, users, me) ?: return@runCatching null
                parts.withMatches(chain.thisObject, results, labels, matches, hidden.hidden())
            }.onFailure { context.logger.warn("App labels: renamed apps left out of these results", it) }
                .getOrNull()
            if (added == null) chain.proceed() else chain.proceed(arrayOf(added, chain.getArg(1)))
        }
        context.logger.info("App labels: search finds renamed apps by their new names")
    }

    private class Parts(context: FeatureContext) {
        private val container: Class<*> = requireNotNull(context.findClass(ALL_APPS_VIEW))
        val show: Method = Reflect.declaredMethod(container, "setSearchResults", ArrayList::class.java, Boolean::class.javaPrimitiveType!!)
        private val searchUi: Field = Reflect.declaredField(container, "mSearchUiManager")
        private val editTextOf: Method = Reflect.declaredMethod(requireNotNull(context.findClass(SEARCH_UI)), "getEditText")
        private val storeOf: Field = Reflect.declaredField(container, "mAllAppsStore")
        private val appsOf: Field = Reflect.declaredField(requireNotNull(context.findClass(APPS_STORE)), "mApps")
        private val item: Class<*> = requireNotNull(context.findClass(ADAPTER_ITEM))
        private val newItem: Constructor<*> = item.getDeclaredConstructor(Int::class.javaPrimitiveType).apply { isAccessible = true }
        private val itemInfo: Field = Reflect.declaredField(item, "itemInfo")
        private val identity = AppIdentity(context, requireNotNull(context.findClass(ITEM_INFO)))
        private val targets = SearchTargets(context)?.let(::SearchResultItems)
        private val matcherClass: Class<*> = requireNotNull(context.findClass("$MATCHER_UTILITY\$StringMatcher"))
        private val matcher: Any = matcherClass.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        private val matchesName: Method = Reflect.declaredMethod(
            requireNotNull(context.findClass(MATCHER_UTILITY)),
            "matches",
            String::class.java,
            String::class.java,
            matcherClass,
        )

        /** What is in the drawer's search box now. */
        fun typed(view: Any): String? {
            val ui = searchUi.get(view) ?: return null
            return (Invoke.noArgs(editTextOf, ui) as? android.widget.TextView)?.text?.toString()
        }

        /** The entries whose name matches [input], or null for none. */
        fun matches(labels: AppLabels, input: String, users: UserManager?, me: UserHandle): IntArray? {
            if (input.isBlank()) return null
            val typed = input.trim().lowercase()
            var found: IntArray? = null
            var count = 0
            for (at in 0 until labels.size()) {
                val name = labels.name(at) ?: continue
                if (matchesName.invoke(null, typed, name, matcher) != true) continue
                val user = Profiles.handleOf(labels.userId(at))
                if (user != me && users?.isQuietModeEnabled(user) != false) continue
                val into = found ?: IntArray(labels.size()).also { found = it }
                into[count++] = at
            }
            return found?.copyOf(count)
        }

        /** [results] with the matched drawer apps it lacks put first, or null when it lacks none. */
        fun withMatches(view: Any, results: ArrayList<*>, labels: AppLabels, matched: IntArray, hidden: Set<String>): ArrayList<Any?>? {
            val apps = appsOf.get(storeOf.get(view) ?: return null) as? Array<*> ?: return null
            var all: ArrayList<Any?>? = null
            for (app in apps) {
                val at = identity.find(labels, app)
                if (at < 0 || at !in matched || labels.packageName(at) in hidden) continue
                if (results.any { has(it, app, labels.packageName(at)) }) continue
                val into = all ?: ArrayList<Any?>(results.size + matched.size).also { all = it }
                into += newItem.newInstance(VIEW_TYPE_ICON).also { itemInfo.set(it, app) }
            }
            return all?.apply { addAll(results) }
        }

        /** Whether [result] is [app] already: the drawer's own entry for it, or the service's app result. */
        private fun has(result: Any?, app: Any?, packageName: String): Boolean {
            if (item.isInstance(result) && itemInfo.get(result) === app) return true
            val read = targets?.read(result) ?: return false
            return read.isApp && read.packageName == packageName
        }
    }

    private const val ALL_APPS_VIEW = "com.android.launcher3.allapps.ActivityAllAppsContainerView"
    private const val SEARCH_UI = "com.android.launcher3.allapps.SearchUiManager"
    private const val APPS_STORE = "com.android.launcher3.allapps.AllAppsStore"
    private const val ADAPTER_ITEM = "com.android.launcher3.allapps.BaseAllAppsAdapter\$AdapterItem"
    private const val ITEM_INFO = "com.android.launcher3.model.data.ItemInfo"
    private const val MATCHER_UTILITY = "com.android.launcher3.search.StringMatcherUtility"

    /** `BaseAllAppsAdapter.VIEW_TYPE_ICON`: an app's icon and label, as the drawer draws one. */
    private const val VIEW_TYPE_ICON = 2
}
