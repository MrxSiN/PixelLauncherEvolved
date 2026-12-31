package my.github.MrxSiN.pixellauncherevolved.feature.glance.content

import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.app.smartspace.SmartspaceTarget
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.PathInterpolator
import android.widget.TextView

import java.util.WeakHashMap

import my.github.MrxSiN.pixellauncherevolved.R

/**
 * Material 3 Expressive motion for At a Glance: what changes in it moves in on springs instead of
 * snapping.
 *
 * - A card coming: its page springs in from smaller, bouncy. The pages already there stay as they are.
 * - A page's content changing (Pixel's own pages: weather, date, events): that page rises a little and
 *   settles, never fading, as its old words are already gone. A designed card moves its own picture.
 * - The music cards: a new song or a play/pause swap brings the cover in on a bouncy spring, then
 *   the caption, title and artist rise in one after the other, then the play button pops.
 *   (The visualizer sweeps in by itself, [sources.life.VisualizerView].)
 *
 * Runs on the main thread, once per list the launcher hands a view, at its next draw: nothing per
 * frame beyond the platform's own animators. Off with the system's animations off.
 */
internal object GlanceMotion {

    /** What each At a Glance view last showed: its pages' ids, and what each page said. */
    private class Seen(val ids: Array<String?>, val looks: IntArray)

    private val seen = WeakHashMap<View, Seen>()

    /**
     * Each music card's text when last seen, by At a Glance view, so only a real change animates; and
     * the card view last animated, and when. The launcher may build a card's views again a moment
     * after a change (seen: twice, 33 ms apart): a new copy within [RESTART_MS] plays it again.
     */
    private class Music(val key: String, val root: java.lang.ref.WeakReference<View>, val at: Long)

    private val music = WeakHashMap<View, Music>()

    /**
     * Main thread: [owner] was handed [targets]. Compared with what it showed before, the pages that
     * changed are animated at the next draw, once the launcher has bound them.
     */
    fun handed(owner: View, targets: List<*>, pagerId: Int) {
        val n = targets.size
        val ids = arrayOfNulls<String>(n)
        val looks = IntArray(n)
        for (i in 0 until n) {
            val target = targets[i] as? SmartspaceTarget ?: continue
            ids[i] = target.smartspaceTargetId
            looks[i] = look(target)
        }
        val before = seen.put(owner, Seen(ids, looks))
        if (!ValueAnimator.areAnimatorsEnabled()) return
        // Nothing to move, unless a music card may be built anew ([RESTART_MS]).
        if (before != null && before.ids.contentEquals(ids) && before.looks.contentEquals(looks)) {
            val last = music[owner]
            if (last == null || android.os.SystemClock.uptimeMillis() - last.at >= RESTART_MS) return
        }
        // What the changed pages say, which is how they are found again among the pager's views.
        val came = HashSet<String>()
        val changed = HashSet<String>()
        if (before != null) for (i in 0 until n) {
            val at = before.ids.indexOf(ids[i])
            if (at < 0) words(targets[i], came) else if (before.looks[at] != looks[i]) words(targets[i], changed)
        }
        // A music card is told apart by its own text, below; the first list a view gets is not a change.
        val observer = owner.viewTreeObserver
        observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (owner.viewTreeObserver.isAlive) owner.viewTreeObserver.removeOnPreDrawListener(this)
                runCatching { animate(owner, pagerId, came, changed, before == null) }
                return true
            }
        })
    }

    /** What a target shows, as far as a change in it needs animating: its texts and its layout. A live card's ticking text never counts. */
    private fun look(target: SmartspaceTarget): Int {
        var h = target.featureType
        if (GlanceTargets.live(target)) return h * 31 + (target.templateData?.templateType ?: 0)
        target.headerAction?.let { h = h * 31 + (it.title?.toString()?.hashCode() ?: 0); h = h * 31 + (it.subtitle?.toString()?.hashCode() ?: 0) }
        target.baseAction?.let { h = h * 31 + (it.title?.toString()?.hashCode() ?: 0); h = h * 31 + (it.subtitle?.toString()?.hashCode() ?: 0) }
        h = h * 31 + (target.templateData?.templateType ?: 0)
        return h
    }

    private fun words(target: Any?, into: MutableSet<String>) {
        if (target !is SmartspaceTarget) return
        val data = target.templateData
        for (text in arrayOf(target.headerAction?.title, target.headerAction?.subtitle, data?.primaryItem?.text?.text, data?.subtitleItem?.text?.text)) {
            if (!text.isNullOrEmpty()) into += text.toString()
        }
    }

    private fun says(view: View, words: Set<String>): Boolean {
        if (view is TextView) return view.text.toString() in words
        if (view !is ViewGroup) return false
        for (i in 0 until view.childCount) if (says(view.getChildAt(i), words)) return true
        return false
    }

    private fun animate(owner: View, pagerId: Int, came: Set<String>, changed: Set<String>, first: Boolean) {
        val pages = if (came.isEmpty() && changed.isEmpty()) null else pages(owner, pagerId)
        if (pages != null) for (i in 0 until pages.childCount) {
            val page = pages.getChildAt(i)
            if (came.isNotEmpty() && says(page, came)) arrive(page)
            // Designed and music cards move their own parts.
            else if (changed.isNotEmpty() && find(page, R.id.glance_scene_root) == null && find(page, R.id.glance_music_root) == null && says(page, changed)) settle(page)
        }
        musicCards(owner, first)
    }

    /** The view holding the pages: the pager's list, or failing that the At a Glance view itself. */
    private fun pages(owner: View, pagerId: Int): ViewGroup? {
        val pager = if (pagerId > 0) owner.findViewById<View>(pagerId) else null
        val list = (pager as? ViewGroup)?.takeIf { it.childCount > 0 }?.getChildAt(0)
        return list as? ViewGroup ?: pager as? ViewGroup
    }

    /** A card came: its page springs in from smaller, with a bounce. */
    private fun arrive(page: View) {
        page.animate().cancel()
        page.scaleX = 0.86f
        page.scaleY = 0.86f
        page.alpha = 0f
        page.animate().setStartDelay(0).scaleX(1f).scaleY(1f).setInterpolator(BOUNCY).setDuration(BOUNCY.duration).start()
        page.animate().alpha(1f).setInterpolator(EMPHASIZED_DECELERATE).setDuration(FADE_MS)
    }

    /** A page's content changed: it rises a little and settles. */
    private fun settle(page: View) {
        page.animate().cancel()
        page.alpha = 1f
        page.translationY = RISE_DP * page.resources.displayMetrics.density
        page.scaleX = 0.96f
        page.scaleY = 0.96f
        page.animate().setStartDelay(0).translationY(0f).scaleX(1f).scaleY(1f)
            .setInterpolator(DEFAULT).setDuration(DEFAULT.duration).start()
    }

    /** Every music card under [owner]: when its text changed, its parts move in one after the other. */
    private fun musicCards(owner: View, first: Boolean) {
        val root = find(owner, R.id.glance_music_root) ?: run { music.remove(owner); return }
        val caption = root.findViewById<TextView>(R.id.glance_music_caption)
        val title = root.findViewById<TextView>(R.id.glance_music_title)
        val artist = root.findViewById<TextView>(R.id.glance_music_artist)
        val key = "${caption?.text}\u0000${title?.text}\u0000${artist?.text}"
        val before = music[owner]
        val now = android.os.SystemClock.uptimeMillis()
        val changed = before?.key != key
        val rebuilt = !changed && before!!.root.get() !== root && now - before.at < RESTART_MS
        if (!changed && !rebuilt) return
        music[owner] = Music(key, java.lang.ref.WeakReference(root), if (changed) now else before!!.at)
        if (first && before == null && !root.isShown) return
        val density = root.resources.displayMetrics.density
        root.findViewById<View>(R.id.glance_music_art)?.let { art ->
            art.animate().cancel()
            art.scaleX = 0.6f
            art.scaleY = 0.6f
            art.alpha = 0f
            art.animate().setStartDelay(0).scaleX(1f).scaleY(1f).setInterpolator(BOUNCY).setDuration(BOUNCY.duration).start()
            art.animate().alpha(1f).setInterpolator(EMPHASIZED_DECELERATE).setDuration(FADE_MS)
        }
        var delay = TEXT_DELAY_MS
        for (text in arrayOf<View?>(caption, title, artist)) {
            if (text == null || text.visibility != View.VISIBLE) continue
            text.animate().cancel()
            text.alpha = 0f
            text.translationY = TEXT_RISE_DP * density
            text.animate().alpha(1f).translationY(0f).setStartDelay(delay)
                .setInterpolator(DEFAULT).setDuration(DEFAULT.duration).start()
            delay += STAGGER_MS
        }
        root.findViewById<View>(R.id.glance_music_play)?.takeIf { it.visibility == View.VISIBLE }?.let { play ->
            play.animate().cancel()
            play.scaleX = 0f
            play.scaleY = 0f
            play.animate().scaleX(1f).scaleY(1f).setStartDelay(delay)
                .setInterpolator(BOUNCY).setDuration(BOUNCY.duration).start()
        }
    }

    /** The view with [id] under [view], walking children: remote views hide theirs from `findViewById`. */
    private fun find(view: View, id: Int): View? {
        if (view.id == id) return view
        if (view !is ViewGroup) return null
        for (i in 0 until view.childCount) find(view.getChildAt(i), id)?.let { return it }
        return null
    }

    /**
     * A damped spring (mass 1) as a time curve: Material 3 Expressive's springs, run by the
     * platform's animators. [duration] is how long it takes to settle within 0.1%.
     */
    class Spring(private val damping: Float, stiffness: Float) : TimeInterpolator {
        private val omega = Math.sqrt(stiffness.toDouble())
        val duration = (Math.log(1000.0) / (damping * omega) * 1000).toLong()

        override fun getInterpolation(t: Float): Float {
            val s = t * duration / 1000.0
            val decay = Math.exp(-damping * omega * s)
            if (damping >= 1f) return (1 - decay * (1 + omega * s)).toFloat()
            val damped = omega * Math.sqrt(1.0 - damping * damping)
            return (1 - decay * (Math.cos(damped * s) + damping * omega / damped * Math.sin(damped * s))).toFloat()
        }
    }

    /** Expressive's fast spatial spring (bouncy) and default spatial spring. */
    private val BOUNCY = Spring(0.6f, 800f)
    private val DEFAULT = Spring(0.8f, 380f)

    /** Material's emphasized decelerate, for fades. */
    private val EMPHASIZED_DECELERATE = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
    private const val FADE_MS = 300L
    private const val RISE_DP = 10f
    private const val TEXT_RISE_DP = 14f
    private const val TEXT_DELAY_MS = 60L
    private const val STAGGER_MS = 50L
    private const val RESTART_MS = 250L
}
