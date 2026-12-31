package my.github.MrxSiN.pixellauncherevolved.feature.glance.content

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.drawable.Icon
import android.os.Handler
import androidx.annotation.StringRes
import my.github.MrxSiN.pixellauncherevolved.core.Logger
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene

/**
 * One kind of content At a Glance can show, rewritten from a Smartspacer built-in.
 *
 * A source runs in the launcher's process while it is switched on: [start] registers whatever tells
 * it its content changed, and calls [GlanceHost.changed] each time; [content] answers what to show
 * right now, or null for nothing. [start] and [stop] run on the main thread; [content] may run on
 * any thread (the launcher hands At a Glance its targets from a background thread too), so it only
 * reads state kept in `@Volatile` fields. Nothing here may block: no Binder call that can wait, no
 * disk, no network.
 *
 * Smartspacer's terms: a [Kind.CARD] is a Target (its own page in At a Glance), a [Kind.EXTRA] a
 * Complication (a short item beside the date).
 */
abstract class GlanceSource(
    /** Stable and never shown; the stored switch is `glance_source_<id>`. */
    val id: String,
    val kind: Kind,
    @param:StringRes val titleRes: Int,
    @param:StringRes val descriptionRes: Int,
) {
    enum class Kind { CARD, EXTRA }

    /** A permission the launcher's process must hold for this source to show anything, or null. */
    open val permission: String? = null

    /** The permissions this module's app must hold for this source (it reads there for the launcher). */
    open val moduleAccess: List<String> = emptyList()

    /** What this source lets the person choose about its content; Hide after applies to every source besides. */
    open val options: List<GlanceOption> = emptyList()

    /** Whether one of [options] already says how long the content shows ("Show for"): Hide after is then neither offered nor applied. */
    open val showsFor: Boolean get() = false

    /** Set before [start]; valid until [stop]. */
    lateinit var host: GlanceHost

    /** This source's target id in At a Glance, made once. */
    internal val targetId: String = GlanceContentFeature.ID_PREFIX + id

    abstract fun start()

    abstract fun stop()

    abstract fun content(): GlanceItem?

    /**
     * What the settings preview shows at [moment] (Demo): [content], unless what this source shows
     * follows the phone's own state (plugged in, say), when it follows [moment]'s instead. Main thread.
     */
    open fun preview(moment: GlanceMoment): GlanceItem? = content()

    /**
     * What the customization page shows while there is nothing real: made-up content through the same
     * options, read as they are now, so each change can be seen. Main thread; [host] is set, but the
     * source may be switched off, so nothing [start] prepares may be needed. Null when only real content will do.
     */
    open fun example(): GlanceItem? = content()

    /** An example showing what option [name] changes, when what shows now would not; null when it does. */
    open fun exampleOf(name: String): GlanceItem? = null

    /** Main thread: one of the `glance_option_` values changed. Cache what is needed in `@Volatile` fields. */
    open fun onOptionsChanged() {}

    /** Main thread: [GlanceHost.cardSize] changed. */
    open fun onCardSizeChanged() {}

    /** This source's stored value for option [name], or null for the default. */
    protected fun option(name: String): String? = host.option(id, name)

    /** Whether the [GlanceOption.Type.TOGGLE] option [name] is on. */
    protected fun on(name: String): Boolean = GlanceOptions.isOn(options.firstOrNull { it.name == name }, option(name))
}

/**
 * What a source shows.
 *
 * For a card, [title] and [subtitle] are its two lines. For an extra, only [title] (keep it short,
 * Smartspacer trims to 12 characters) and [icon] show. [feature] names a `SmartspaceTarget.FEATURE_*`
 * constant, resolved at run time; unknown names read as `FEATURE_UNDEFINED`.
 */
data class GlanceItem(
    val title: CharSequence,
    val subtitle: CharSequence? = null,
    val icon: Icon? = null,
    val tap: PendingIntent? = null,
    val tapIntent: Intent? = null,
    val feature: String = "FEATURE_UNDEFINED",
    /** Whether the icon takes the At a Glance text colour; false keeps a coloured icon as drawn. */
    val tintIcon: Boolean = true,
    /** A card only: remote views the launcher draws instead of the text template (a hosted app widget). */
    val remoteViews: android.widget.RemoteViews? = null,
    /** A card only: its text is a reading that ticks (watts, °C), so a change in it updates in place, unanimated. */
    val live: Boolean = false,
    /** A card only: what is drawn around its text ([SceneDraw] turns it into [remoteViews]). */
    val scene: GlanceScene? = null,
    /** What a tap on the scene's picture does, when that is not what a tap on the card does, and its name. */
    val action: PendingIntent? = null,
    @param:StringRes val actionRes: Int = 0,
)

/** What a running source may use. */
interface GlanceHost {
    /** The launcher's application context. */
    val context: Context

    /** This module's resources, for strings; null when its APK cannot be opened. */
    val resources: Resources?

    /** This module's package, for icons drawn from its resources ([icon]). */
    val modulePackage: String

    val main: Handler

    val logger: Logger

    /**
     * The room a card has, in dp, as measured on a live At a Glance view: its pager's width, and its
     * height less the page dots drawn over the pager's bottom. Null until a view has been laid out.
     */
    val cardSize: android.util.Size?

    /** In pixels, the page dots' height at the bottom of a card, which a card drawing to its edge should keep clear; 0 when no dots show. */
    val cardInset: Int

    /** Tells At a Glance this source's [GlanceSource.content] may have changed. Main thread or not. */
    fun changed()

    /** The stored value of [source]'s option [name] (`glance_option_<source>_<name>`), or null. */
    fun option(source: String, name: String): String?

    /** One of this module's drawables as an Icon the launcher can draw. */
    fun icon(drawable: Int): Icon = Icon.createWithResource(modulePackage, drawable)

    /** Formatted only with [args]: a plain text may hold a percent sign. */
    fun string(@StringRes id: Int, vararg args: Any): String = (if (args.isEmpty()) resources?.getString(id) else resources?.getString(id, *args)).orEmpty()
}
