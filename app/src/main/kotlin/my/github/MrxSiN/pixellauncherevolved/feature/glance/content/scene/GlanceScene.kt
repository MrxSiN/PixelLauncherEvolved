package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene

import android.graphics.drawable.Icon
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.TextView

import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

import my.github.MrxSiN.pixellauncherevolved.R

/**
 * What a designed card draws beside its text: a picture at its start ([Art]) and, under its title, a
 * strip that says where things stand ([Strip]). Plain values, drawn by [SceneView]; two equal scenes
 * draw the same.
 */
data class GlanceScene(
    val art: Art,
    val strip: Strip = Strip.NONE,
    val icon: Icon? = null,
    /** Drawn in place of [icon]: a currency sign, a number. */
    val glyph: String? = null,
    /** 0 to 1; below 0 for none. */
    val progress: Float = -1f,
    /** The cookie's lobes ([Cookie]), or how many stops or segments the strip has. */
    val lobes: Int = 9,
    val steps: Int = 4,
    /** The sparkline's points, or the moon's place in its cycle. */
    val values: List<Float> = emptyList(),
    val pills: List<Pill> = emptyList(),
    /** What a picture with several moods shows: a clock's minute of the day, today's place in the week, a vehicle that stays upright. */
    val mood: Int = 0,
    /** Said over the title in place of the card's name. */
    val caption: String? = null,
    /** The title handwritten. */
    val hand: Boolean = false,
    /** [icon] keeps its own colours (an app's icon). */
    val coloured: Boolean = false,
    /** Set by [SceneDraw]: drawn for dark text, as the wallpaper wants it. */
    val dark: Boolean = false,
) {
    /** A short label, filled to [level] (0 to 1) like a glass; below 0 it is not a level. */
    data class Pill(val label: String, val level: Float = -1f, val icon: Icon? = null)

    enum class Art { RING, COOKIE, LIQUID, MOON, GAUGE, CLOCK, LEAF, BUBBLE, THERMO, CAKE, VINYL, SAND, FLIP }

    enum class Strip { NONE, ROAD, FLIGHT, PILLS, SPARK, WAVE, SEGMENTS, BARS, WEEK }
}

/**
 * The scenes on show, by card. A card is remote views, which cannot hold a view that draws itself, so
 * its layout keeps two empty frames and the card's key in a hidden text; [attach] puts a [SceneView] in
 * each, as its page is built ([watch]). The scene before is
 * kept with the new one, so a level moves on from where it was, however often the launcher builds the
 * card again.
 */
internal object GlanceScenes {

    class Shown(val scene: GlanceScene, val before: GlanceScene?, val at: Long) {
        /** When a view first drew it, on the main thread; its arrival plays then, and not again each time the launcher builds the card anew. */
        var drawnAt = 0L

        /** Not the scene before with new readings in it, but another one: it makes an entrance. */
        val arrives = before == null || before.art != scene.art || before.glyph != scene.glyph

        /** Nothing to move for: the readings in its words changed, no more. */
        val still = !arrives && before?.progress == scene.progress
    }

    private val shown = ConcurrentHashMap<String, Shown>()

    /**
     * One card's movement, kept outside its views: the launcher builds a card's views anew at every
     * update, and the new ones go on from where the old ones were instead of starting over. Main thread.
     */
    class Run {
        private var views = 0
        private var hiddenAt = 0L

        /** When the current movement began; 0 at rest. */
        var movedAt = 0L
            private set

        /** How far the waves had rolled when it began, so they never jump back. */
        private var rolled = 0f

        fun start(now: Long) {
            rolled = roll(now)
            movedAt = now
        }

        /** Eases to a stop, so the waves come to rest rather than being cut off. */
        fun roll(now: Long): Float {
            val left = 1f - ((now - movedAt).coerceAtLeast(0L) / SceneView.ROLL_MS.toFloat()).coerceAtMost(1f)
            return rolled + (1f - left * left * left) * SceneView.TURNS
        }

        /** A view of the card came on screen; true when none was a moment ago, so it is back rather than built anew. */
        fun show(now: Long): Boolean = views++ == 0 && now - hiddenAt > REBUILT_MS

        fun hide(now: Long) {
            views--
            hiddenAt = now
        }
    }

    private val runs = ConcurrentHashMap<String, Run>()

    fun run(key: String): Run = runs.getOrPut(key) { Run() }

    /** [key]'s scene makes its entrance again at its next draw. */
    fun replay(key: String) {
        shown.computeIfPresent(key) { _, now -> Shown(now.scene, null, SystemClock.uptimeMillis()) }
    }

    fun put(key: String, scene: GlanceScene) {
        val now = shown[key]
        if (now?.scene != scene) shown[key] = Shown(scene, now?.scene, SystemClock.uptimeMillis())
    }

    fun get(key: String): Shown? = shown[key]

    fun forget(key: String) {
        shown.remove(key)
        runs.remove(key)
    }

    /**
     * Main thread, once per At a Glance view. A page the launcher binds again brings a layout of the
     * window; one it builds as it is swiped to is only added to the pager, with no layout beyond it, so
     * the pager's new children are listened to as well. A failure stays here.
     */
    fun watch(owner: View) {
        val listener = ViewTreeObserver.OnGlobalLayoutListener { runCatching { attach(owner) } }
        owner.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = view.viewTreeObserver.addOnGlobalLayoutListener(listener)
            override fun onViewDetachedFromWindow(view: View) = view.viewTreeObserver.removeOnGlobalLayoutListener(listener)
        })
        if (owner.isAttachedToWindow) owner.viewTreeObserver.addOnGlobalLayoutListener(listener)
        attach(owner)
    }

    /** Main thread: a view in every scene frame under [root] that has none. */
    fun attach(root: View) {
        if (shown.isNotEmpty()) walk(root)
    }

    private val pagers = Collections.newSetFromMap(WeakHashMap<ViewGroup, Boolean>())

    private val pages = object : ViewGroup.OnHierarchyChangeListener {
        override fun onChildViewAdded(parent: View, child: View) {
            runCatching { attach(child) }
        }

        override fun onChildViewRemoved(parent: View, child: View) = Unit
    }

    private fun walk(view: View) {
        if (view !is ViewGroup) return
        if (view.id == R.id.glance_scene_root) return fill(view)
        // The pager is whatever scrolls sideways: its class has no name to go by in the launcher.
        if ((view.canScrollHorizontally(1) || view.canScrollHorizontally(-1)) && pagers.add(view)) view.setOnHierarchyChangeListener(pages)
        for (i in 0 until view.childCount) walk(view.getChildAt(i))
    }

    // The ids are this module's own, inside its own layout, so findViewById sees them from the card's root.
    private fun fill(card: ViewGroup) {
        val key = card.findViewById<TextView>(R.id.glance_scene_key)?.text?.toString() ?: return
        for (id in FRAMES) {
            val frame = card.findViewById<ViewGroup>(id) ?: continue
            if (frame.childCount != 0) continue
            put(frame, SceneView(frame.context, key, strip = id == R.id.glance_scene_strip))
        }
    }

    /**
     * [view] filling [frame]. A frame already laid out lays it out at once: this runs after the window's
     * layout and before its draw, so waiting for the next layout would leave the frame empty for one frame.
     */
    fun put(frame: ViewGroup, view: View) {
        frame.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        if (frame.width == 0 || frame.height == 0) return
        view.measure(
            View.MeasureSpec.makeMeasureSpec(frame.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(frame.height, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, frame.width, frame.height)
    }

    /** Views gone for less than this were replaced by an update, not left. */
    const val REBUILT_MS = 500L

    private val FRAMES = intArrayOf(R.id.glance_scene_art, R.id.glance_scene_strip)
}
