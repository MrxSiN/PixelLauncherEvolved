package my.github.MrxSiN.pixellauncherevolved.feature.wallpaper

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver

import java.lang.reflect.Method

import my.github.MrxSiN.pixellauncherevolved.core.ExpressiveMotion
import my.github.MrxSiN.pixellauncherevolved.core.Logger
import my.github.MrxSiN.pixellauncherevolved.wallpaper.WallpaperPlan
import my.github.MrxSiN.pixellauncherevolved.wallpaper.WallpaperSpec

/** Which pictures are assigned, read when something changed. */
internal class AssignedWallpapers(
    val pages: Map<Int, WallpaperSpec> = emptyMap(),
    val modePages: Set<Int> = emptySet(),
    val mode: WallpaperSpec? = null,
) {
    val isEmpty: Boolean get() = pages.isEmpty() && mode == null
}

/**
 * The pictures behind one launcher activity's home screen.
 *
 * What each page of the workspace shows is worked out when pages, pictures or
 * Modes change ([refresh]); scrolling ([onScroll]) only reads those arrays and
 * moves the two layers. Main thread.
 *
 * shortcut: a two panel home takes the leading page's picture, give each panel its own layers if asked for.
 */
internal class PageWallpaperHome(
    val activity: Activity,
    val workspace: ViewGroup,
    private val screenIdAt: Method,
    private val logger: Logger,
) {
    private val main = Handler(Looper.getMainLooper())
    private val decor = activity.window.decorView
    private var assigned = AssignedWallpapers()
    private var layers: PageWallpaperLayers? = null

    /** The size a picture is made at: the window, wider by the drift. */
    private var width = 0
    private var height = 0
    private var margin = 0f

    private var count = 0
    private var pages = arrayOfNulls<View>(0)
    private var specs = arrayOfNulls<WallpaperSpec>(0)
    private var pictures = arrayOfNulls<LayerPicture>(0)

    private val cache = HashMap<String, LayerPicture>()
    private val pending = HashSet<String>()
    private val failed = HashSet<String>()

    /** Where the workspace stands, as [locate] left it: between [leaving] and [arriving]. */
    private var leaving = -1
    private var arriving = -1
    private var fraction = 0f
    private var lastLeaving = -1

    private var fade: ValueAnimator? = null
    private var fadeFrom: LayerPicture? = null
    private var fadeTo: LayerPicture? = null
    private var broken = false
    private var destroyed = false

    private val refreshLater = Runnable { refresh() }
    /** Layout passes are frequent; only other pages or another window size are worth a refresh. */
    private val layout = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
        if (!assigned.isEmpty && (layers == null || resized() || rearranged())) refreshSoon()
    }
    private val attachOnDraw = object : ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            decor.viewTreeObserver.removeOnPreDrawListener(this)
            guarded { decor.rootSurfaceControl?.let { layers?.attach(it) } }
            return true
        }
    }

    init {
        workspace.addOnLayoutChangeListener(layout)
        decor.addOnLayoutChangeListener(layout)
    }

    fun update(next: AssignedWallpapers) {
        assigned = next
        failed.clear()
        refreshSoon()
    }

    /** The window's surface is made again after the launcher was stopped. */
    fun reattach() {
        if (layers == null) return refreshSoon()
        decor.viewTreeObserver.removeOnPreDrawListener(attachOnDraw)
        decor.viewTreeObserver.addOnPreDrawListener(attachOnDraw)
        decor.invalidate()
    }

    private fun wideFor(window: Int) = (window * (1f + WallpaperPlan.PARALLAX)).toInt()

    private fun resized() = wideFor(decor.width) != width || decor.height != height

    private fun rearranged(): Boolean {
        val children = workspace.childCount
        if (children == 0) return false
        if (children != count) return true
        for (index in 0 until children) if (workspace.getChildAt(index) !== pages[index]) return true
        return false
    }

    private fun refreshSoon() {
        main.removeCallbacks(refreshLater)
        main.post(refreshLater)
    }

    private fun refresh() = guarded {
        if (assigned.isEmpty) return@guarded release()
        if (decor.width <= 0 || decor.height <= 0) return@guarded
        val wide = wideFor(decor.width)
        if (resized()) {
            release()
            width = wide
            height = decor.height
            margin = (wide - decor.width).toFloat()
        }
        // No pages while the workspace is being bound again: what is showing stays.
        val children = workspace.childCount
        if (children == 0) return@guarded
        if (children != pages.size) {
            pages = arrayOfNulls(children)
            specs = arrayOfNulls(children)
            pictures = arrayOfNulls(children)
        }
        count = children
        for (index in 0 until children) {
            pages[index] = workspace.getChildAt(index)
            val screen = screenIdAt.invoke(workspace, index) as Int
            specs[index] = WallpaperPlan.pick(screen, assigned.pages, assigned.modePages, assigned.mode)
                ?.takeUnless { key(it) in failed }
        }

        locate()
        val near = (leaving - 1).coerceAtLeast(0)..(leaving + 1).coerceAtMost(count - 1)
        val wanted = HashSet<String>()
        for (index in near) specs[index]?.let { wanted += key(it); load(it) }
        assigned.mode?.let { wanted += key(it); load(it) }
        evict(wanted)
        for (index in 0 until count) pictures[index] = specs[index]?.let { cache[key(it)] }
        lastLeaving = leaving

        // Made even while no picture is near: scrolling reaches one without another refresh.
        if (layers == null) {
            layers = PageWallpaperLayers()
            reattach()
        }
        present()
    }

    private fun key(spec: WallpaperSpec) = spec.encode()

    private fun load(spec: WallpaperSpec) {
        val key = key(spec)
        if (key in cache || !pending.add(key)) return
        val context = activity.applicationContext
        val wide = width
        val tall = height
        PageWallpaperPictures.worker.execute {
            val bitmap = PageWallpaperPictures.render(context, spec, wide, tall)
            main.post {
                pending.remove(key)
                when {
                    destroyed || wide != width || tall != height -> bitmap?.recycle()
                    bitmap == null -> failed += key
                    else -> guarded { cache[key] = LayerPicture(bitmap) }
                }
                if (!destroyed) refreshSoon()
            }
        }
    }

    private fun evict(wanted: Set<String>) {
        val entries = cache.entries.iterator()
        while (entries.hasNext()) {
            val (key, picture) = entries.next()
            if (key in wanted || layers?.holds(picture) == true || picture === fadeFrom || picture === fadeTo) continue
            picture.release()
            entries.remove()
        }
    }

    /** Low on memory: only what is on screen is kept. */
    fun trim() = guarded {
        evict(emptySet())
        for (index in pictures.indices) pictures[index] = specs[index]?.let { cache[key(it)] }
    }

    /** Which two pages the workspace stands between, by where they are laid out. */
    private fun locate() {
        var first = Int.MAX_VALUE
        for (index in 0 until count) first = minOf(first, pages[index]!!.left)
        val scroll = workspace.scrollX
        var before = -1
        var beforeAt = Int.MIN_VALUE
        var after = -1
        var afterAt = Int.MAX_VALUE
        for (index in 0 until count) {
            val at = pages[index]!!.left - first
            if (at <= scroll && at > beforeAt) {
                before = index
                beforeAt = at
            }
            if (at > scroll && at < afterAt) {
                after = index
                afterAt = at
            }
        }
        // Pulled past the first page: it stays, whole.
        leaving = if (before >= 0) before else after
        arriving = if (before >= 0) after else -1
        fraction = if (before >= 0 && after >= 0) (scroll - beforeAt).toFloat() / (afterAt - beforeAt) else 0f
        if (fraction < SETTLED) fraction = 0f
    }

    /** The workspace scrolled. No allocation. */
    fun onScroll() {
        if (broken || layers == null || count == 0 || workspace.childCount != count) return
        try {
            for (index in 0 until count) if (workspace.getChildAt(index) !== pages[index]) return
            locate()
            if (leaving < 0) return
            if (leaving != lastLeaving) {
                // The pages further on want their pictures now.
                lastLeaving = leaving
                refreshSoon()
            }
            val running = fade
            if (running != null) {
                if (fraction == 0f && pictures[leaving] === fadeTo) return
                running.cancel()
            }
            follow()
        } catch (error: Throwable) {
            fail(error)
        }
    }

    /** Places the layers for where the workspace stands. A picture still being made keeps what shows. */
    private fun follow() {
        val layers = layers ?: return
        val from = pictures[leaving]
        if (from == null && specs[leaving] != null) return
        var to: LayerPicture? = null
        if (fraction > 0f) {
            to = pictures[arriving]
            if (to == null && specs[arriving] != null) return
        }
        if (fraction == 0f || from === to) {
            layers.show(from, 1f, -margin / 2f, null, 0f, 0f)
        } else {
            layers.show(
                from, WallpaperPlan.leavingAlpha(to != null, fraction), WallpaperPlan.leavingX(margin, fraction),
                to, fraction, WallpaperPlan.arrivingX(margin, fraction),
            )
        }
    }

    /** Shows the state after a change that was not a scroll: a new picture fades in over the old one. */
    private fun present() {
        val layers = layers ?: return
        if (leaving < 0) return
        if (fraction > 0f) return follow()
        val target = pictures[leaving]
        if (target == null && specs[leaving] != null) return
        if (fade != null && target === fadeTo) return
        fade?.cancel()
        val shown = layers.dominant
        if (target === shown || !ValueAnimator.areAnimatorsEnabled()) return follow()

        fadeFrom = shown
        fadeTo = target
        val centre = -margin / 2f
        fade = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = FADE_MILLIS
            interpolator = ExpressiveMotion.EMPHASIZED_DECELERATE
            addUpdateListener {
                val t = it.animatedValue as Float
                guarded { this@PageWallpaperHome.layers?.show(shown, if (target == null) 1f - t else 1f, centre, target, t, centre) }
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false

                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                    fade = null
                    fadeFrom = null
                    fadeTo = null
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (cancelled) return
                    fade = null
                    fadeFrom = null
                    fadeTo = null
                    guarded { this@PageWallpaperHome.layers?.show(target, 1f, centre, null, 0f, 0f) }
                }
            })
            start()
        }
    }

    /** Takes the layers away and frees every picture, leaving the system wallpaper. */
    fun release() {
        fade?.cancel()
        decor.viewTreeObserver.removeOnPreDrawListener(attachOnDraw)
        runCatching { layers?.release() }.onFailure { logger.warn("Wallpaper layers could not be released", it) }
        layers = null
        count = 0
        pages.fill(null)
        pictures.fill(null)
        cache.values.forEach { runCatching { it.release() } }
        cache.clear()
    }

    fun destroy() {
        destroyed = true
        main.removeCallbacks(refreshLater)
        workspace.removeOnLayoutChangeListener(layout)
        decor.removeOnLayoutChangeListener(layout)
        release()
    }

    private inline fun guarded(action: () -> Unit) {
        if (broken || destroyed) return
        try {
            action()
        } catch (error: Throwable) {
            fail(error)
        }
    }

    private fun fail(error: Throwable) {
        broken = true
        logger.warn("Home screen wallpapers stopped; the system wallpaper shows", error)
        release()
    }

    private companion object {
        const val FADE_MILLIS = 450L
        const val SETTLED = 0.001f
    }
}
