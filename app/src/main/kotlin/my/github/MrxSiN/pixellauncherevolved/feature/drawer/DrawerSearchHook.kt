package my.github.MrxSiN.pixellauncherevolved.feature.drawer

import android.content.ComponentName
import android.os.Process

import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method

import my.github.MrxSiN.pixellauncherevolved.core.Invoke
import my.github.MrxSiN.pixellauncherevolved.core.Reflect
import my.github.MrxSiN.pixellauncherevolved.feature.search.SearchResultItems
import my.github.MrxSiN.pixellauncherevolved.feature.search.SearchTargets
import my.github.MrxSiN.pixellauncherevolved.feature.search.isApp
import my.github.MrxSiN.pixellauncherevolved.hook.FeatureContext

/**
 * Typing the name of a folder or a tab finds its apps.
 *
 * Search already finds an app inside a folder by its own name, because nothing here filters the
 * results. This adds the other half: a name that matches a folder or tab ([DrawerSearch]) puts
 * that group's apps at the head of the results, as the drawer's own app entries, the way
 * `AppLabelSearch` puts a renamed app. An app the results already hold is not added twice, and an
 * app hidden from the drawer is never added. Only the person's own profile: a work or private
 * app is not offered by a name that is not its own.
 */
internal class DrawerSearchHook(
    private val context: FeatureContext,
    private val organization: () -> DrawerOrganization,
    private val hidden: () -> Set<String>,
) {

    private class Parts(
        val show: Method,
        val container: Class<*>,
        val searchUi: Field,
        val editText: Method,
        val store: Field,
        val storeApps: Field,
        val newItem: Constructor<*>,
        val itemOf: Field,
        val item: Class<*>,
        val component: Field,
        val user: Field,
    )

    /** Null when search is hooked; otherwise why it is not. */
    fun install(): Throwable? = context.part {
        val container = requireNotNull(context.findClass(ALL_APPS_VIEW))
        val item = requireNotNull(context.findClass(ADAPTER_ITEM))
        val own = Parts(
            show = Reflect.declaredMethod(container, "setSearchResults", ArrayList::class.java, Boolean::class.javaPrimitiveType!!),
            container = container,
            searchUi = Reflect.declaredField(container, "mSearchUiManager"),
            editText = Reflect.declaredMethod(requireNotNull(context.findClass(SEARCH_UI)), "getEditText"),
            store = Reflect.declaredField(container, "mAllAppsStore"),
            storeApps = Reflect.declaredField(requireNotNull(context.findClass(APPS_STORE)), "mApps"),
            newItem = item.getDeclaredConstructor(Int::class.javaPrimitiveType).apply { isAccessible = true },
            itemOf = Reflect.declaredField(item, "itemInfo"),
            item = item,
            component = Reflect.declaredField(requireNotNull(context.findClass(APP_INFO)), "componentName"),
            user = Reflect.declaredField(requireNotNull(context.findClass(ITEM_INFO)), "user"),
        )
        val targets = SearchTargets(context)?.let(::SearchResultItems)
        val me = Process.myUserHandle()

        context.xposed.hook(own.show).intercept { chain ->
            val org = organization()
            val results = chain.getArg(0) as? ArrayList<*>
            if (results == null || (org.folders.isEmpty() && org.tabs.isEmpty())) return@intercept chain.proceed()

            val added = runCatching { withGroups(own, targets, chain.thisObject, results, org, me) }
                .onFailure { context.logger.warn("App drawer: folder and tab names are not matched in these results", it) }
                .getOrNull()
            if (added == null) chain.proceed() else chain.proceed(arrayOf(added, chain.getArg(1)))
        }
        context.logger.info("App drawer: search finds a folder's or tab's apps by its name")
    }

    /** [results] with the matched groups' apps put first, or null when there is nothing to add. */
    private fun withGroups(
        own: Parts,
        targets: SearchResultItems?,
        view: Any,
        results: ArrayList<*>,
        org: DrawerOrganization,
        me: android.os.UserHandle,
    ): ArrayList<Any?>? {
        val typed = (Invoke.noArgs(own.editText, own.searchUi.get(view) ?: return null) as? android.widget.TextView)?.text?.toString()
            ?: return null
        val packages = DrawerSearch.packagesMatching(typed, org)
        if (packages.isEmpty()) return null
        val apps = own.storeApps.get(own.store.get(view) ?: return null) as? Array<*> ?: return null
        val skip = hidden()

        var all: ArrayList<Any?>? = null
        for (app in apps) {
            if (app == null || own.user.get(app) != me) continue
            val name = (own.component.get(app) as? ComponentName)?.packageName ?: continue
            if (name !in packages || name in skip) continue
            if (results.any { has(own, targets, it, app, name) }) continue
            val into = all ?: ArrayList<Any?>(results.size + packages.size).also { all = it }
            into += own.newItem.newInstance(VIEW_TYPE_ICON).also { own.itemOf.set(it, app) }
        }
        return all?.apply { addAll(results) }
    }

    /** Whether [result] is [app] already: the drawer's own entry for it, or the service's app result. */
    private fun has(own: Parts, targets: SearchResultItems?, result: Any?, app: Any, packageName: String): Boolean {
        if (own.item.isInstance(result) && own.itemOf.get(result) === app) return true
        val read = targets?.read(result) ?: return false
        return read.isApp && read.packageName == packageName
    }

    private companion object {
        const val ALL_APPS_VIEW = "com.android.launcher3.allapps.ActivityAllAppsContainerView"
        const val SEARCH_UI = "com.android.launcher3.allapps.SearchUiManager"
        const val APPS_STORE = "com.android.launcher3.allapps.AllAppsStore"
        const val ADAPTER_ITEM = "com.android.launcher3.allapps.BaseAllAppsAdapter\$AdapterItem"
        const val APP_INFO = "com.android.launcher3.model.data.AppInfo"
        const val ITEM_INFO = "com.android.launcher3.model.data.ItemInfo"

        /** `BaseAllAppsAdapter.VIEW_TYPE_ICON`. */
        const val VIEW_TYPE_ICON = 2
    }
}
