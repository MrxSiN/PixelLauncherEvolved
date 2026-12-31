package my.github.MrxSiN.pixellauncherevolved.feature.glance.content

import android.app.smartspace.SmartspaceTarget
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Resources
import android.os.Handler
import android.os.Looper
import android.view.View

import java.lang.reflect.Method
import java.util.WeakHashMap

import my.github.MrxSiN.pixellauncherevolved.core.Logger
import my.github.MrxSiN.pixellauncherevolved.core.Reflect
import my.github.MrxSiN.pixellauncherevolved.diagnostics.CompatibilityFeature
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScenes
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.SceneDraw
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.MusicVisualizer
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.more.NotificationFeed
import my.github.MrxSiN.pixellauncherevolved.feature.stacks.StackPlaces
import my.github.MrxSiN.pixellauncherevolved.focus.ModeOverrides
import my.github.MrxSiN.pixellauncherevolved.hook.FeatureContext
import my.github.MrxSiN.pixellauncherevolved.hook.LauncherFeature
import my.github.MrxSiN.pixellauncherevolved.settings.LauncherSettings
import my.github.MrxSiN.pixellauncherevolved.settings.SettingsSource

/**
 * Adds this module's own At a Glance content: information cards and extra information rewritten
 * from Smartspacer's built-ins ([GlanceSources]), on the home screen only.
 *
 * ```
 * com.google.android.systemui.smartspace.BcSmartspaceView
 *   onSmartspaceTargetsUpdated(List, Runnable)     // every At a Glance view, copies included
 * ```
 * Each view is handed the system Smartspace session's targets; the hook hands it those plus the
 * switched-on sources' content ([GlanceTargets.merge]). The list each view was last given is kept
 * (weakly, per view), so a source changing hands the same views their list again through the
 * public one-argument overload. The lock screen draws its own view in SystemUI and is untouched.
 */
class GlanceContentFeature : LauncherFeature, SharedPreferences.OnSharedPreferenceChangeListener {

    override val id: String = "glance_content"

    override val compatibility = CompatibilityFeature.AT_A_GLANCE

    override fun isEnabled(settings: SettingsSource): Boolean = true

    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** Sources switched on now, in [GlanceSources.all] order. Written on the main thread only. */
    private val running = LinkedHashMap<String, GlanceSource>()

    /**
     * [running] as the hook reads it. The launcher hands its views their lists from a background
     * thread as well as the main one, so the hook only ever reads this immutable copy.
     */
    @Volatile
    private var active: List<GlanceSource> = emptyList()

    /** Card ids placed before the launcher's own pages ([GlancePrefs.beforeStock]); null keeps them after its first page. */
    @Volatile
    private var beforeStock: Set<String>? = null

    /** The launcher's own pages are left out while any card of ours shows ([GlancePrefs.STOCK_HIDE]). */
    @Volatile
    private var hideStock = false

    /** Each running source's "When to show" ([GlanceRule]); absent is always. */
    @Volatile
    private var whenOf: Map<String, GlanceRule> = emptyMap()

    /** Each running source's Hide after minutes ([GlanceOptions]); absent is never. */
    @Volatile
    private var hideOf: Map<String, Int> = emptyMap()

    /** Each start is stored as `glance_seen_<id>`, so a launcher restart keeps the clock. */
    private val hideAfter = GlanceHideAfter { id, value ->
        val editor = preferences.edit()
        if (value == null) editor.remove(GlanceOptions.SEEN_PREFIX + id) else editor.putString(GlanceOptions.SEEN_PREFIX + id, value)
        editor.apply()
    }

    /** Main thread: when the one pending Hide after callback fires (wall-clock time), or 0. */
    private var expiryAt = 0L

    private val expire = Runnable {
        expiryAt = 0L
        refresh()
    }

    private lateinit var conditions: GlanceConditions

    /** The list each live view was last handed by the launcher. Guarded by itself. */
    private val handed = WeakHashMap<View, List<*>>()

    private lateinit var targets: GlanceTargets
    private lateinit var update: Method
    private lateinit var preferences: SharedPreferences
    private lateinit var host: GlanceHost
    private lateinit var scenes: SceneDraw

    private var refreshPosted = false

    /** Which of [active] the lists last handed out let show ([held]), and whether some view may have been handed another answer. */
    @Volatile
    private var heldBy = 0L
    @Volatile
    private var mixed = false

    /** [GlanceHost.cardSize] as last measured (main thread writes), and the pager and dots view ids (-1 not looked up, 0 absent). */
    @Volatile
    private var cardSize: android.util.Size? = null
    @Volatile
    private var cardInset = 0
    private var pagerId = -1
    private var dotsId = -1

    /** Every layout of an At a Glance view; only a changed size reaches the sources. */
    private val measurer = View.OnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
        // Runs inside the launcher's layout pass: a failure here must stay here.
        runCatching {
            measure(view)
            MusicVisualizer.attach(view)
        }.onFailure { host.logger.warn("At a Glance could not be measured", it) }
    }

    override fun install(context: FeatureContext) {
        val view = context.findClass(SMARTSPACE_VIEW)
        val updated = view?.let { Reflect.declared(it, UPDATED) { m -> m.parameterTypes.size == 2 && m.parameterTypes[0] == List::class.java } }
        val publicUpdate = view?.let { Reflect.declared(it, UPDATED) { m -> m.parameterTypes.size == 1 && m.parameterTypes[0] == List::class.java } }
        if (updated == null || publicUpdate == null) {
            context.logger.warn("The launcher's At a Glance view is unavailable; At a Glance content is not installed")
            return
        }
        update = publicUpdate
        targets = GlanceTargets(ComponentName(context.appContext.packageName, COMPONENT))
        preferences = LauncherSettings.preferences(context.appContext)
        host = Host(context.appContext, context.moduleResources, context.xposed.moduleApplicationInfo.packageName, main, context.logger)
        scenes = SceneDraw(host, ::refreshLater)
        conditions = GlanceConditions(context.appContext, main, host.modulePackage, context.logger, ::conditionsChanged)

        context.xposed.hook(updated).intercept { chain ->
            val owner = chain.thisObject as? View
            val given = chain.args[0] as? List<*>
            if (owner != null && given != null) {
                val seen = synchronized(handed) { handed.put(owner, given) != null }
                if (!seen) main.post {
                    owner.addOnLayoutChangeListener(measurer)
                    MusicVisualizer.watch(owner)
                    // Home is back: a place the phone has since reached or left is asked about.
                    owner.viewTreeObserver.addOnWindowFocusChangeListener { focused -> if (focused) conditions.homeBack() }
                    GlanceScenes.watch(owner)
                }
            }
            if (owner == null || given == null) return@intercept chain.proceed()
            if (active.isEmpty()) {
                GlancePreview.publish(given, given)
                return@intercept chain.proceed().also { moved(owner, given) }
            }
            val merged = runCatching { merge(given) }
                .onFailure { context.logger.warn("At a Glance content could not be added", it) }
                .getOrNull() ?: given
            GlancePreview.publish(given, merged)
            chain.proceed(chain.args.toTypedArray().also { it[0] = merged }).also { moved(owner, merged) }
        }

        // The notification card's source of notifications; hooked once, whether or not the card is on.
        context.part { NotificationFeed.install(context) }?.let { context.logger.warn("The notification feed could not be hooked", it) }
        // "At a Glance settings" in the menu a long press on At a Glance opens.
        context.part { GlanceMenu.install(context) }?.let { context.logger.warn("The At a Glance menu could not be hooked", it) }

        GlancePreview.simulator = ::preview
        GlancePreview.reader = conditions::moment
        GlancePreview.looker = ::look
        main.post { sync() }
        preferences.registerOnSharedPreferenceChangeListener(this)
        context.logger.info("At a Glance content ready")
    }

    override fun onSharedPreferenceChanged(preferences: SharedPreferences, key: String?) {
        if (key == null) return
        if (key.startsWith(GlanceSources.KEY_PREFIX) || key.startsWith(GlanceWhen.KEY_PREFIX) || key == GlancePrefs.ORDER || key == StackPlaces.KEY) {
            main.post { sync() }
        } else if (key.startsWith(GlanceOptions.KEY_PREFIX)) {
            main.post {
                // Hide after and the choice about the launcher's own pages are this feature's; the rest are the sources'.
                if (key.endsWith(GlanceOptions.HIDE_AFTER) || key == GlanceOptions.key(GlancePrefs.STOCK, GlancePrefs.STOCK_HIDE)) sync() else refresh()
                // One id may begin another ("date", "date_short"): then both are told. The others have nothing to read again.
                for (source in running.values) {
                    if (!key.startsWith(source.id + "_", GlanceOptions.KEY_PREFIX.length)) continue
                    runCatching { source.onOptionsChanged() }.onFailure { host.logger.warn("At a Glance source ${source.id} failed on an option", it) }
                }
            }
        }
    }

    /** Starts the sources switched on and stops the ones switched off, then refreshes. */
    private fun sync() {
        for (entry in GlanceSources.entries) {
            val on = preferences.getBoolean(entry.key, false)
            if (on == entry.id in running) continue
            val source = entry.source
            if (on) {
                source.host = host
                runCatching { source.start() }
                    .onSuccess { running[source.id] = source }
                    .onFailure { host.logger.warn("At a Glance source ${source.id} could not start", it) }
            } else {
                running.remove(source.id)
                targets.forget(source.targetId)
                scenes.forget(source.id)
                scenes.forget(source.id + SAMPLE)
                runCatching { source.stop() }.onFailure { host.logger.warn("At a Glance source ${source.id} could not stop", it) }
            }
        }
        val order = GlancePrefs(preferences).order()
        active = GlancePrefs.ordered(running.values.toList(), order) { it.id }
        beforeStock = GlancePrefs.beforeStock(order)
        hideStock = preferences.getString(GlanceOptions.key(GlancePrefs.STOCK, GlancePrefs.STOCK_HIDE), null) == GlancePrefs.HIDE_WITH_CARDS
        whenOf = running.values.mapNotNull { source -> preferences.getString(GlanceWhen.key(source), null)?.let { source.id to GlanceRule.parse(it) } }.toMap()
        conditions.update(whenOf.values.flatMapTo(HashSet()) { it.values })
        hideOf = running.values.mapNotNull { source ->
            if (source.showsFor) return@mapNotNull null
            GlanceOptions.hideMinutes(preferences.getString(GlanceOptions.key(source.id, GlanceOptions.HIDE_AFTER), null))
                .takeIf { it > 0 }?.let { source.id to it }
        }.toMap()
        for (id in hideOf.keys) hideAfter.restore(id, preferences.getString(GlanceOptions.SEEN_PREFIX + id, null))
        hideAfter.retain(hideOf.keys)
        // A start stored while Hide after was on, for a source since switched off or set to never.
        val stale = preferences.all.keys.filter { it.startsWith(GlanceOptions.SEEN_PREFIX) && it.removePrefix(GlanceOptions.SEEN_PREFIX) !in hideOf }
        if (stale.isNotEmpty()) preferences.edit().apply { stale.forEach(::remove) }.apply()
        refresh()
    }

    /** Main thread: one callback for the soonest [at] (wall-clock time) unless an earlier one is already pending. */
    private fun armExpiry(at: Long) {
        val now = System.currentTimeMillis()
        if (expiryAt > now && expiryAt <= at) return
        main.removeCallbacks(expire)
        expiryAt = at
        main.postDelayed(expire, (at - now).coerceAtLeast(0L))
    }

    /** A bit for each of [sources] (fewer than 64, as a test checks) whose "When to show" holds now. */
    private fun held(sources: List<GlanceSource>, whens: Map<String, GlanceRule>): Long {
        var bits = 0L
        var clock = -1
        for (i in sources.indices) {
            val rule = whens[sources[i].id]
            if (rule != null) {
                if (clock < 0 && rule.needsClock) clock = conditions.clock()
                if (!conditions.holds(rule, clock.coerceAtLeast(0))) continue
            }
            bits = bits or (1L shl i)
        }
        return bits
    }

    /** A condition in use may have flipped: hands the lists again only when that lets another source show or hides one. */
    private fun conditionsChanged() {
        if (mixed || held(active, whenOf) != heldBy) refresh()
    }

    private fun merge(given: List<*>): List<*> {
        val cards = ArrayList<SmartspaceTarget>()
        val extras = ArrayList<Pair<String, GlanceItem>>()
        val sources = active
        val held = held(sources, whenOf)
        if (held != heldBy) {
            heldBy = held
            mixed = true
        }
        val hides = hideOf
        val before = beforeStock
        var lead = 0
        val now = System.currentTimeMillis()
        var soonest = GlanceHideAfter.NEVER
        for (i in sources.indices) {
            if (held and (1L shl i) == 0L) continue
            val source = sources[i]
            // One source failing, in its own code or in the framework's builders, leaves out only its content.
            runCatching {
                val item = source.content()
                if (item == null) {
                    if (source.id in hides) hideAfter.forget(source.id)
                    return@runCatching
                }
                val minutes = hides[source.id] ?: 0
                if (minutes > 0) {
                    val expires = hideAfter.check(source.id, GlanceOptions.fingerprint(item), now, minutes)
                    if (expires <= now) return@runCatching
                    if (expires < soonest) soonest = expires
                }
                val id = source.targetId
                if (source.kind == GlanceSource.Kind.CARD) {
                    cards += targets.card(id, scenes.draw(source, item))
                    if (before?.contains(source.id) == true) lead++
                } else {
                    extras += id to item
                }
            }.onFailure { host.logger.warn("At a Glance source ${source.id} failed", it) }
        }
        if (soonest != GlanceHideAfter.NEVER) main.post { armExpiry(soonest) }
        return targets.merge(given, cards, if (before == null) -1 else lead, extras, hideStock)
    }

    /**
     * Main thread: the room a card has in [view], in dp: its pager's size less the page dots, which the
     * launcher lays over the pager's bottom. Ids are looked up by name once; a launcher without them
     * measures the whole view.
     */
    private fun measure(view: View) {
        if (pagerId < 0) {
            val res = view.resources
            pagerId = res.getIdentifier(PAGER, "id", view.context.packageName)
            dotsId = res.getIdentifier(DOTS, "id", view.context.packageName)
        }
        val pager = (if (pagerId != 0) view.findViewById<View>(pagerId) else null) ?: view
        val dots = if (dotsId != 0) view.findViewById<View>(dotsId) else null
        val density = view.resources.displayMetrics.density
        val width = (pager.width / density).toInt()
        val inset = if (dots != null && dots.visibility == View.VISIBLE) dots.height else 0
        val height = ((pager.height - inset) / density).toInt()
        if (width <= 0 || height <= 0) return
        val known = cardSize
        if (known != null && known.width == width && known.height == height && inset == cardInset) return
        cardInset = inset
        cardSize = android.util.Size(width, height)
        for (source in running.values) {
            runCatching { source.onCardSizeChanged() }.onFailure { host.logger.warn("At a Glance source ${source.id} failed on a size", it) }
        }
        refresh()
    }

    /**
     * The settings preview's list for [moment]: as [merge], with "When to show" read at [moment] and
     * no Hide after (a preview shows what a source has, however long it has shown it). Runs on the
     * main thread, only while the preview is open, and never touches the home screen's state.
     */
    private fun preview(given: List<*>, moment: GlanceMoment): List<*> {
        val cards = ArrayList<SmartspaceTarget>()
        val extras = ArrayList<Pair<String, GlanceItem>>()
        val whens = whenOf
        val before = beforeStock
        var lead = 0
        for (source in active) {
            if (!moment.holds(whens[source.id], ModeOverrides.activeModes, conditions.inside)) continue
            runCatching {
                val item = source.preview(moment) ?: return@runCatching
                val id = source.targetId
                if (source.kind == GlanceSource.Kind.CARD) {
                    cards += targets.sample(id, scenes.draw(source, item, source.id + SAMPLE))
                    if (before?.contains(source.id) == true) lead++
                } else {
                    extras += id to item
                }
            }.onFailure { host.logger.warn("At a Glance source ${source.id} failed in the preview", it) }
        }
        return targets.merge(given, cards, if (before == null) -1 else lead, extras, hideStock)
    }

    /** [source] alone as it is now: its content while it has some, else an example, else its name. Main thread. */
    private fun look(source: GlanceSource, editing: String?): GlancePreview.Look {
        val on = source.id in running
        // A source switched off has no host yet; [sync] sets this same one when it starts.
        if (!on) source.host = host
        val asked = editing?.let(source::exampleOf)
        val real = if (on && asked == null) source.content() else null
        val item = asked ?: real
            ?: runCatching { source.example() }.onFailure { host.logger.warn("At a Glance source ${source.id} has no example", it) }.getOrNull()
            ?: GlanceItem(title = host.string(source.titleRes), subtitle = host.string(source.descriptionRes))
        val card = source.kind == GlanceSource.Kind.CARD
        return GlancePreview.Look(item, if (card) targets.sample(source.targetId, scenes.draw(source, item, source.id + SAMPLE)) else null, real != null)
    }

    /** After [owner] took [list] (on any thread): its changes animate in on the main thread ([GlanceMotion]). */
    private fun moved(owner: View, list: List<*>) {
        main.post {
            runCatching { GlanceMotion.handed(owner, list, pagerId) }
                .onFailure { host.logger.warn("At a Glance could not animate", it) }
        }
    }

    /** Hands every live At a Glance view its last list again, once per burst of changes. */
    private fun refresh() {
        if (refreshPosted) return
        refreshPosted = true
        main.post {
            refreshPosted = false
            val views = synchronized(handed) { handed.entries.map { it.key to it.value } }
            views.forEachIndexed { index, (view, given) ->
                runCatching { update.invoke(view, given) }
                    .onFailure { host.logger.warn("At a Glance could not be refreshed", it) }
                // The first settles the answer; one that differs for a later view leaves them mixed.
                if (index == 0) mixed = false
            }
        }
    }

    private inner class Host(
        override val context: Context,
        override val resources: Resources?,
        override val modulePackage: String,
        override val main: Handler,
        override val logger: Logger,
    ) : GlanceHost {
        override val cardSize: android.util.Size? get() = this@GlanceContentFeature.cardSize

        override val cardInset: Int get() = this@GlanceContentFeature.cardInset

        override fun changed() = refreshLater()

        /** One Icon per drawable, so equal items compare equal. */
        private val icons = java.util.concurrent.ConcurrentHashMap<Int, android.graphics.drawable.Icon>()

        override fun icon(drawable: Int) = icons.getOrPut(drawable) { super.icon(drawable) }

        override fun option(source: String, name: String): String? = preferences.getString(GlanceOptions.key(source, name), null)
    }

    private fun refreshLater() {
        main.post { refresh() }
    }

    internal companion object {
        const val SMARTSPACE_VIEW = "com.google.android.systemui.smartspace.BcSmartspaceView"
        const val UPDATED = "onSmartspaceTargetsUpdated"
        const val PAGER = "smartspace_card_pager"
        const val DOTS = "smartspace_page_indicator"
        const val COMPONENT = "my.github.MrxSiN.pixellauncherevolved.glance"
        /** The settings preview's own copy of a card, beside the one on the home screen. */
        const val SAMPLE = "#demo"
        /** Prefixes every id this module adds, so none can equal a system target's. */
        const val ID_PREFIX = "ple_glance_"
    }
}
