package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences

import java.security.SecureRandom
import java.util.concurrent.CopyOnWriteArrayList

import org.json.JSONArray

import my.github.MrxSiN.pixellauncherevolved.core.Logger
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.GlanceWorker
import my.github.MrxSiN.pixellauncherevolved.settings.LauncherSettings

/**
 * Where plugins' cards arrive ([GlancePush]): a broadcast, taken only while a card that shows them is on.
 *
 * Any app may send a broadcast, so one is believed only with the person's own [key], or from an app they
 * allowed, whose name Android vouches for (`getSentFromPackage`, which an app shares by choice). An app
 * that shares its name and is not allowed yet is listed for the person to decide on; anything else is
 * dropped unread. Cards outlive a launcher restart, each until its time is up.
 */
internal object GlanceInbox {

    private const val KEY = "glance_plugin_key"
    private const val CARDS = "glance_plugin_cards"
    private const val ALLOWED = "glance_plugin_apps"
    private const val ASKED = "glance_plugin_asked"
    private const val MAX_CARDS = 24
    private const val MAX_ASKED = 8
    private const val KEY_LENGTH = 12

    /** No letters or digits that read alike, as a person may type it. */
    private const val KEY_LETTERS = "abcdefghjkmnpqrstuvwxyz23456789"

    @Volatile private var cards: List<GlancePush> = emptyList()
    private val users = CopyOnWriteArrayList<() -> Unit>()
    private var context: Context? = null
    private var logger: Logger? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // A malformed bundle throws when it is opened: that is the sender's trouble, not the launcher's.
            runCatching { take(context, intent, sentFromPackage) }.onFailure { logger?.warn("A plugin's At a Glance card could not be read", it) }
        }
    }

    /** Main thread: [user] is told, on the worker, of each change until [release]. */
    fun acquire(context: Context, logger: Logger, user: () -> Unit) {
        users += user
        if (this.context != null) return
        this.context = context
        this.logger = logger
        val stored = runCatching { JSONArray(preferences(context).getString(CARDS, null) ?: "[]") }.getOrDefault(JSONArray())
        cards = List(stored.length()) { stored.optJSONObject(it)?.let(GlancePush::ofJson) }.filterNotNull()
        val handler = GlanceWorker.acquire()
        // One filter for a bare action, one for the action with a glance:// address: a filter takes only one or the other.
        context.registerReceiver(receiver, IntentFilter(GlancePush.ACTION), null, handler, Context.RECEIVER_EXPORTED)
        context.registerReceiver(receiver, IntentFilter(GlancePush.ACTION).apply { addDataScheme(GlancePush.SCHEME) }, null, handler, Context.RECEIVER_EXPORTED)
    }

    /** Main thread. */
    fun release(user: () -> Unit) {
        users -= user
        val context = context ?: return
        if (users.isNotEmpty()) return
        runCatching { context.unregisterReceiver(receiver) }
        this.context = null
        GlanceWorker.release(this)
    }

    /** Whether any card that plugins can fill is on; without one nothing is taken. */
    val listening: Boolean get() = context != null

    /** The newest card in [category] still in time. */
    fun card(category: String, now: Long = System.currentTimeMillis()): GlancePush? = cards.lastOrNull { it.category == category && it.until > now }

    private fun take(context: Context, intent: Intent, sender: String?) {
        val extras = intent.extras
        val data = intent.data
        val read = { name: String ->
            @Suppress("DEPRECATION") // Tasker sends numbers as numbers: any type is read as its text.
            extras?.get(name)?.toString() ?: data?.takeIf { it.isHierarchical }?.let { if (name == GlancePush.CATEGORY) it.host else it.getQueryParameter(name) }
        }
        val preferences = preferences(context)
        if (!believed(preferences, read(GlancePush.KEY), sender)) return
        accept(context, read)
    }

    private fun believed(preferences: SharedPreferences, given: String?, sender: String?): Boolean {
        val key = preferences.getString(KEY, null)
        if (key != null && given != null && java.security.MessageDigest.isEqual(key.toByteArray(), given.trim().toByteArray())) return true
        if (sender == null) return false
        if (sender in allowed(preferences)) return true
        val asked = asked(preferences)
        if (sender !in asked && asked.size < MAX_ASKED) preferences.edit().putString(ASKED, (asked + sender).joinToString(",")).apply()
        return false
    }

    /** Takes one card in, already believed: from [take], or a sample from settings. */
    fun accept(context: Context, read: (String) -> String?) {
        if (!listening) return
        val now = System.currentTimeMillis()
        val category = GlancePush.category(read)
        val id = GlancePush.id(read)
        val clear = read(GlancePush.CLEAR)?.trim()?.lowercase() in setOf("1", "true", "yes")
        val card = if (clear) null else GlancePush.parse(now, read) ?: return
        synchronized(this) {
            val kept = cards.filter { it.until > now && !(it.category == category && it.id == id) }
            cards = (kept + listOfNotNull(card)).takeLast(MAX_CARDS)
            preferences(context).edit().putString(CARDS, JSONArray(cards.map { it.toJson() }).toString()).apply()
        }
        for (user in users) user()
    }

    // ---- What the settings show -----------------------------------------------------------------

    /** The person's key, made on first use. */
    fun key(context: Context): String = preferences(context).getString(KEY, null) ?: newKey(context)

    fun newKey(context: Context): String {
        val random = SecureRandom()
        val key = String(CharArray(KEY_LENGTH) { KEY_LETTERS[random.nextInt(KEY_LETTERS.length)] })
        preferences(context).edit().putString(KEY, key).apply()
        return key
    }

    /** Apps that sent a card by name, and whether each is allowed. */
    fun apps(context: Context): Map<String, Boolean> {
        val preferences = preferences(context)
        val allowed = allowed(preferences)
        return (allowed + asked(preferences)).associateWith { it in allowed }
    }

    fun allow(context: Context, app: String, on: Boolean) {
        val preferences = preferences(context)
        val allowed = allowed(preferences).let { if (on) it + app else it - app }
        val asked = asked(preferences).let { if (on) it - app else it + app }
        preferences.edit().putString(ALLOWED, allowed.joinToString(",")).putString(ASKED, asked.joinToString(",")).apply()
    }

    private fun allowed(preferences: SharedPreferences) = names(preferences, ALLOWED)
    private fun asked(preferences: SharedPreferences) = names(preferences, ASKED)
    private fun names(preferences: SharedPreferences, key: String): Set<String> =
        preferences.getString(key, null).orEmpty().split(',').filterTo(LinkedHashSet()) { it.isNotEmpty() }

    private fun preferences(context: Context) = LauncherSettings.preferences(context)
}
