package my.github.MrxSiN.pixellauncherevolved.feature.wallpaper

import android.animation.ValueAnimator
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.provider.MediaStore
import android.transition.TransitionManager
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

import kotlin.math.roundToInt

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.catalog.Settings
import my.github.MrxSiN.pixellauncherevolved.core.AndroidLogger
import my.github.MrxSiN.pixellauncherevolved.feature.backup.DocumentRequests
import my.github.MrxSiN.pixellauncherevolved.feature.focus.FocusModeIcons
import my.github.MrxSiN.pixellauncherevolved.feature.focus.FocusPagePreview
import my.github.MrxSiN.pixellauncherevolved.feature.focus.FocusPagePreviewSource
import my.github.MrxSiN.pixellauncherevolved.feature.focus.FocusPagePreviewView
import my.github.MrxSiN.pixellauncherevolved.feature.focus.FocusPageRenderer
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ChipFlow
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveDialog
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressivePage
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveRole
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveType
import my.github.MrxSiN.pixellauncherevolved.feature.settings.GlanceButtonGroup
import my.github.MrxSiN.pixellauncherevolved.feature.settings.GlanceMotion
import my.github.MrxSiN.pixellauncherevolved.feature.settings.Surface
import my.github.MrxSiN.pixellauncherevolved.feature.settings.activityOrNull
import my.github.MrxSiN.pixellauncherevolved.feature.settings.dpOf
import my.github.MrxSiN.pixellauncherevolved.focus.FocusMode
import my.github.MrxSiN.pixellauncherevolved.focus.FocusPages
import my.github.MrxSiN.pixellauncherevolved.focus.FocusPlan
import my.github.MrxSiN.pixellauncherevolved.focus.ModeOverrides
import my.github.MrxSiN.pixellauncherevolved.focus.SharedPreferencesFocusStore
import my.github.MrxSiN.pixellauncherevolved.settings.LauncherSettings
import my.github.MrxSiN.pixellauncherevolved.wallpaper.HomeBlurRadius
import my.github.MrxSiN.pixellauncherevolved.wallpaper.PageWallpaperStore
import my.github.MrxSiN.pixellauncherevolved.wallpaper.WallpaperPlan
import my.github.MrxSiN.pixellauncherevolved.wallpaper.WallpaperSpec

/**
 * Which picture each home screen and Mode has: the real screens on phones side
 * by side ([PhoneCarousel]), and under the one in the middle what can be done
 * with it. Every change is stored at once, and can be undone while the page is
 * open; picture files no longer used are deleted as it closes.
 *
 * @param context the themed Settings screen's.
 */
internal class WallpapersScreen(private val context: Context, private val resources: Resources) {

    private val preferences = LauncherSettings.preferences(context)
    private val settings = LauncherSettings.store(context)
    private val store = PageWallpaperStore(preferences)
    private val focus = SharedPreferencesFocusStore(preferences)
    private val source = FocusPagePreviewSource(context, settings)
    private val order = FocusPages.order
    private val assignments = focus.assignments()

    private var modes: List<FocusMode> = emptyList()
    private var onModesTab = false
    private var reading = false
    private var closed = false

    /** Each home screen as the launcher draws it, over the system wallpaper. */
    private var plain: Map<Int, FocusPagePreview> = emptyMap()

    private lateinit var column: LinearLayout
    private lateinit var body: LinearLayout
    private lateinit var carousel: PhoneCarousel
    private lateinit var title: TextView
    private lateinit var titleIcon: ImageView
    private lateinit var status: TextView
    private lateinit var choose: TextView
    private lateinit var actions: ChipFlow
    private lateinit var adjust: View
    private lateinit var everywhere: View
    private lateinit var remove: View
    private lateinit var undoBar: LinearLayout
    private lateinit var undoText: TextView
    private var undo: () -> Unit = {}
    private var tint = 0
    private var tintAnimator: ValueAnimator? = null

    private val hideUndo = Runnable {
        TransitionManager.beginDelayedTransition(column)
        undoBar.visibility = View.GONE
    }

    /** One phone on the carousel: a home screen, or a Mode shown on its first screen. */
    private class Item(val screen: Int, val mode: FocusMode?, val name: CharSequence)

    private var items: List<Item> = emptyList()

    /** The spec each card shows now, so only a changed card is drawn again. */
    private var drawn: Array<String?> = emptyArray()

    /**
     * @param modesProblem why the Modes could not be read, or null.
     * @param startMode the Mode to open at, or null for the home screens.
     * @param onClosed run once the page is left.
     */
    fun show(modes: List<FocusMode>, modesProblem: Int? = null, startMode: String? = null, onClosed: () -> Unit = {}) {
        this.modes = modes
        onModesTab = startMode != null
        column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            setPadding(0, dp(4f), 0, 0)
        }
        column.addView(offCard(), margins(24f, 0f, 24f, 16f))
        if (order.isEmpty()) {
            column.addView(emptyText(R.string.wallpapers_empty_screens), margins(32f, 48f, 32f, 0f))
        } else {
            plain = source.pages(order, assignments, withPictures = false)
            column.addView(
                GlanceButtonGroup(
                    context,
                    listOf(resources.getString(R.string.wallpapers_tab_screens), resources.getString(R.string.wallpapers_tab_modes)),
                    if (onModesTab) 1 else 0,
                ) { tab ->
                    onModesTab = tab == 1
                    TransitionManager.beginDelayedTransition(column)
                    fill(0, modesProblem)
                    enter(body)
                },
                margins(24f, 0f, 24f, 16f),
            )
            body = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                clipChildren = false
            }
            column.addView(body, margins(0f, 0f, 0f, 0f))
            column.addView(undoBar(), margins(24f, 16f, 24f, 0f))
            fill(modes.indexOfFirst { it.id == startMode }.coerceAtLeast(0), modesProblem)
        }

        ExpressivePage(context)
            .title(resources.getString(R.string.wallpapers_title))
            .description(resources.getString(R.string.wallpapers_description))
            .backLabel(resources.getString(R.string.action_navigate_up))
            .content(column)
            .onClose {
                column.removeCallbacks(hideUndo)
                closed = true
                // A picture still being read is not stored as used yet; the next close cleans up instead.
                if (!reading) PageWallpaperPictures.deleteUnused(context) { store.files() }
                onClosed()
            }
            .show()
        enter(column)
    }

    /** Builds the carousel and what is under it for the tab shown. */
    private fun fill(at: Int, modesProblem: Int?) {
        body.removeAllViews()
        items = if (onModesTab) {
            val ordinary = FocusPlan.screens(order, assignments, chosen = null)
            modes.mapNotNull { mode ->
                val screen = order.firstOrNull { it in assignments[mode.id].orEmpty() } ?: ordinary.firstOrNull()
                screen?.let { Item(it, mode, mode.name) }
            }
        } else {
            order.mapIndexed { index, screen -> Item(screen, null, resources.getString(R.string.feature_focus_page, index + 1)) }
        }
        if (items.isEmpty()) {
            body.addView(emptyText(modesProblem ?: R.string.wallpapers_empty_modes), margins(32f, 48f, 32f, 0f))
            return
        }

        val aspect = plain.getValue(items.first().screen).aspectRatio
        val height = (context.resources.displayMetrics.heightPixels * CAROUSEL_SHARE).roundToInt()
        carousel = PhoneCarousel(context, aspect) { refresh(animate = true) }
        drawn = arrayOfNulls(items.size)
        carousel.setCards(items.map { PhoneFrame(context) }, at)
        body.addView(carousel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height))

        body.addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER
            titleIcon = ImageView(context)
            addView(titleIcon, LinearLayout.LayoutParams(dp(24f), dp(24f)).apply { marginEnd = dp(8f) })
            title = TextView(context).apply {
                ExpressiveType.HEADLINE_SMALL.applyTo(this, ExpressiveRole.ON_SURFACE)
                isAccessibilityHeading = true
            }
            addView(title)
        }, margins(24f, 16f, 24f, 0f))
        status = TextView(context).apply {
            ExpressiveType.BODY_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE_VARIANT)
            gravity = Gravity.CENTER
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        body.addView(status, margins(24f, 4f, 24f, 16f))
        choose = button(R.string.wallpapers_choose, ExpressiveRole.PRIMARY, ExpressiveRole.ON_PRIMARY) { pick() }.apply { minHeight = dp(56f) }
        body.addView(choose, margins(24f, 0f, 24f, 8f))
        actions = ChipFlow(context, dp(8f))
        adjust = button(R.string.wallpapers_adjust, ExpressiveRole.SECONDARY_CONTAINER, ExpressiveRole.ON_SECONDARY_CONTAINER) { openAdjust() }
        everywhere = button(R.string.wallpapers_everywhere, ExpressiveRole.SECONDARY_CONTAINER, ExpressiveRole.ON_SECONDARY_CONTAINER) { useEverywhere() }
        remove = button(R.string.wallpapers_remove, ExpressiveRole.SECONDARY_CONTAINER, ExpressiveRole.ON_SECONDARY_CONTAINER) { removePicture() }
        actions.addView(adjust)
        actions.addView(everywhere)
        actions.addView(remove)
        body.addView(actions, margins(24f, 0f, 24f, 0f))
        items.indices.forEach(::draw)
        refresh(animate = false)
    }

    /** The picture the item has of its own, which the buttons act on. */
    private fun own(item: Item): WallpaperSpec? =
        if (item.mode != null) store.modes()[item.mode.id] else store.pages()[item.screen]

    /** What home would show on the item's screen, with its Mode on or off. */
    private fun shown(item: Item): WallpaperSpec? {
        val pages = store.pages()
        val modeId = item.mode?.id ?: ownerOf(item.screen)
        return WallpaperPlan.pick(
            item.screen,
            pages,
            if (item.mode != null) assignments[item.mode.id].orEmpty() else assignments.values.flatten().toSet(),
            modeId?.let { store.modes()[it] },
        )
    }

    private fun ownerOf(screen: Int): String? = assignments.entries.firstOrNull { screen in it.value }?.key

    /** Draws the card at [index] again if what it shows changed, [reveal]ing the change. */
    private fun draw(index: Int, reveal: Boolean = false) {
        val item = items[index]
        val spec = shown(item)
        val key = spec?.encode() ?: SYSTEM
        if (drawn[index] == key) return
        val thumb = spec?.let {
            PageWallpaperPictures.thumb(context, it) { if (index < items.size && items[index] === item) draw(index, reveal) }
        }
        val card = carousel.card(index) ?: return
        card.contentDescription = item.name
        card.stateDescription = resources.getString(if (spec == null) R.string.wallpapers_status_none else R.string.wallpapers_status_own)
        // Not ready: what the card shows stays until it is. A card with nothing yet shows the page alone.
        if (spec != null && thumb == null && card.childCount > 0) return
        val preview = plain.getValue(item.screen)
        card.show(FocusPagePreviewView(context, source.over(preview, thumb?.bitmap), FocusPagePreviewView.Look.TILE), reveal)
        if (spec == null || thumb != null) drawn[index] = key
        if (index == carousel.selected) applyTint(thumb?.tint ?: 0, animate = true)
    }

    /** The words and buttons under the card in the middle, and the page's tint. */
    private fun refresh(animate: Boolean) {
        val item = items.getOrNull(carousel.selected) ?: return
        val own = own(item)
        val spec = shown(item)
        if (animate) TransitionManager.beginDelayedTransition(body)
        title.text = item.name
        val icon = item.mode?.let { FocusModeIcons.load(context, it.icon) }
        titleIcon.visibility = if (icon == null) View.GONE else View.VISIBLE
        titleIcon.setImageDrawable(icon?.mutate()?.apply { setTint(ExpressiveRole.ON_SURFACE.of(context)) })
        status.text = when {
            item.mode != null && own != null -> resources.getString(R.string.wallpapers_status_mode_own)
            item.mode != null -> resources.getString(R.string.wallpapers_status_mode_none)
            own != null -> resources.getString(R.string.wallpapers_status_own)
            spec != null -> resources.getString(
                R.string.wallpapers_status_from_mode,
                modes.firstOrNull { it.id == ownerOf(item.screen) }?.name ?: resources.getString(R.string.wallpapers_tab_modes),
            )
            else -> resources.getString(R.string.wallpapers_status_none)
        }
        choose.text = resources.getString(
            when {
                reading -> R.string.wallpapers_reading
                own != null -> R.string.wallpapers_change
                else -> R.string.wallpapers_choose
            },
        )
        choose.isEnabled = !reading
        val visibility = if (own != null) View.VISIBLE else View.GONE
        val appearing = own != null && adjust.visibility != View.VISIBLE
        adjust.visibility = visibility
        everywhere.visibility = visibility
        remove.visibility = visibility
        if (appearing && animate && ValueAnimator.areAnimatorsEnabled()) enter(actions)
        applyTint(spec?.let { PageWallpaperPictures.thumb(context, it)?.tint } ?: 0, animate)
    }

    private fun redraw(revealAt: Int = -1) {
        items.indices.forEach { draw(it, reveal = it == revealAt) }
        refresh(animate = true)
    }

    private fun save(item: Item, spec: WallpaperSpec?) {
        val mode = item.mode
        if (mode != null) store.setMode(mode.id, spec) else store.setPage(item.screen, spec)
        changed()
    }

    /** The Mode that is on may show another picture now. */
    private fun changed() = ModeOverrides.recompute(preferences, saved = false)

    private fun pick() {
        val item = items.getOrNull(carousel.selected) ?: return
        val index = carousel.selected
        val activity = context.activityOrNull() ?: return
        val intent = Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*")
        DocumentRequests.launch(activity, intent) { uri -> if (uri != null) import(item, index, uri) }
    }

    private fun import(item: Item, index: Int, uri: Uri) {
        reading = true
        refresh(animate = true)
        val lightText = !prefersDarkText()
        PageWallpaperPictures.worker.execute {
            val spec = runCatching { PageWallpaperPictures.import(context.applicationContext, uri, lightText) }
                .onFailure { AndroidLogger.warn("A picked picture could not be read", it) }
                .getOrNull()
            // Not the page's own queue, which stops with the page.
            context.mainExecutor.execute {
                reading = false
                if (closed) {
                    // Saved even if the page has been left: it was chosen.
                    spec?.let { save(item, it) }
                    return@execute
                }
                if (spec == null) {
                    refresh(animate = true)
                    ExpressiveDialog(context)
                        .title(resources.getString(R.string.wallpapers_failed_title))
                        .message(resources.getString(R.string.wallpapers_failed))
                        .dismiss(context.getString(android.R.string.ok))
                        .show()
                    return@execute
                }
                save(item, spec)
                // Revealed once its preview is made, so the shape opens onto the picture.
                column.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                PageWallpaperPictures.thumb(context, spec) { if (items.getOrNull(index) === item) redraw(revealAt = index) }
                    ?.let { redraw(revealAt = index) }
                refresh(animate = true)
            }
        }
    }

    /** Whether the launcher writes its labels dark, over a system wallpaper light enough for it. */
    private fun prefersDarkText(): Boolean = runCatching {
        val colors = WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
        colors != null && colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
    }.getOrDefault(false)

    private fun openAdjust() {
        val item = items.getOrNull(carousel.selected) ?: return
        val index = carousel.selected
        val spec = own(item) ?: return
        val (width, height) = PageWallpaperPictures.displaySize(context)
        val blur = runCatching {
            HomeBlurRadius.of(context, settings[Settings.HOME_BLUR_WALLPAPER], settings[Settings.HOME_BLUR_STRENGTH])
        }.getOrDefault(0)
        PageWallpaperPictures.worker.execute {
            val picture = PageWallpaperPictures.decode(context.applicationContext, spec.file, height) ?: return@execute
            column.post {
                if (context.activityOrNull()?.isFinishing == true) return@post
                val icons = FocusPageRenderer.picture(item.screen)
                WallpaperAdjustDialog(context, resources, picture, icons, width, height, blur, spec) { adjusted ->
                    save(item, adjusted)
                    PageWallpaperPictures.thumb(context, adjusted) { if (items.getOrNull(index) === item) redraw() }?.let { redraw() }
                }.show()
            }
        }
    }

    private fun useEverywhere() {
        val item = items.getOrNull(carousel.selected) ?: return
        val spec = own(item) ?: return
        val pages = store.pages()
        val modeSpecs = store.modes()
        val replaced = pages.values.count { it != spec } + modeSpecs.values.count { it != spec }
        val apply = {
            store.replace(order.associateWith { spec }, emptyMap())
            changed()
            redraw()
            offerUndo(R.string.wallpapers_used_everywhere) {
                store.replace(pages, modeSpecs)
                changed()
                redraw()
            }
        }
        if (replaced == 0) return apply()
        ExpressiveDialog(context)
            .title(resources.getString(R.string.wallpapers_everywhere_title))
            .message(resources.getQuantityString(R.plurals.wallpapers_everywhere_message, replaced, replaced))
            .confirm(resources.getString(R.string.wallpapers_replace)) { apply() }
            .dismiss(context.getString(android.R.string.cancel))
            .show()
    }

    private fun removePicture() {
        val item = items.getOrNull(carousel.selected) ?: return
        val spec = own(item) ?: return
        remove.performHapticFeedback(HapticFeedbackConstants.GESTURE_END)
        save(item, null)
        redraw()
        offerUndo(R.string.wallpapers_removed) {
            save(item, spec)
            redraw()
        }
    }

    private fun undoBar(): View = LinearLayout(context).apply {
        undoBar = this
        visibility = View.GONE
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(20f), dp(4f), dp(8f), dp(4f))
        background = Surface(context, ExpressiveRole.SURFACE_CONTAINER_HIGHEST.of(context), dp(28f).toFloat()).fill
        undoText = TextView(context).apply {
            ExpressiveType.BODY_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        addView(undoText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(button(R.string.wallpapers_undo, null, ExpressiveRole.PRIMARY) {
            column.removeCallbacks(hideUndo)
            hideUndo.run()
            undo()
        })
    }

    private fun offerUndo(message: Int, action: () -> Unit) {
        undo = action
        undoText.text = resources.getString(message)
        TransitionManager.beginDelayedTransition(column)
        undoBar.visibility = View.VISIBLE
        if (ValueAnimator.areAnimatorsEnabled()) {
            undoBar.translationY = dp(24f).toFloat()
            undoBar.animate().translationY(0f).setDuration(GlanceMotion.MEDIUM).setInterpolator(GlanceMotion.SPRING).start()
        }
        column.removeCallbacks(hideUndo)
        val time = context.getSystemService(AccessibilityManager::class.java)
            ?.getRecommendedTimeoutMillis(UNDO_MILLIS, AccessibilityManager.FLAG_CONTENT_CONTROLS or AccessibilityManager.FLAG_CONTENT_TEXT)
            ?: UNDO_MILLIS
        column.postDelayed(hideUndo, time.toLong())
    }

    /** Shown while the switch is off: the page still works, but home does not change until it is on. */
    private fun offCard(): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20f), dp(16f), dp(20f), dp(8f))
        background = Surface(context, ExpressiveRole.TERTIARY_CONTAINER.of(context), dp(28f).toFloat()).fill
        visibility = if (settings[Settings.HOME_PAGE_WALLPAPERS]) View.GONE else View.VISIBLE
        addView(TextView(context).apply {
            text = resources.getString(R.string.wallpapers_off)
            ExpressiveType.BODY_LARGE.applyTo(this, ExpressiveRole.ON_TERTIARY_CONTAINER)
        })
        val card = this
        addView(button(R.string.wallpapers_turn_on, null, ExpressiveRole.ON_TERTIARY_CONTAINER) {
            it.performHapticFeedback(HapticFeedbackConstants.TOGGLE_ON)
            settings.put(Settings.HOME_PAGE_WALLPAPERS, true)
            TransitionManager.beginDelayedTransition(column)
            card.visibility = View.GONE
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.END })
    }

    /** The page takes a soft wash of the picture in the middle, fading to its own colour. */
    private fun applyTint(picture: Int, animate: Boolean) {
        val surface = ExpressiveRole.SURFACE_CONTAINER.of(context)
        val target = if (picture == 0) surface else blend(surface, picture)
        val from = if (tint == 0) surface else tint
        if (target == tint) return
        tint = target
        val fill = column.background as? GradientDrawable ?: GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(surface, surface),
        ).also { column.background = it }
        tintAnimator?.cancel()
        if (animate && ValueAnimator.areAnimatorsEnabled()) {
            tintAnimator = GlanceMotion.color(from, target, GlanceMotion.LONG) { fill.colors = intArrayOf(it, surface) }
        } else {
            fill.colors = intArrayOf(target, surface)
        }
    }

    private fun blend(base: Int, over: Int): Int {
        fun channel(shift: Int): Int {
            val from = (base shr shift) and 0xFF
            val to = (over shr shift) and 0xFF
            return (from + (to - from) * TINT).roundToInt()
        }
        return (0xFF shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    /** Each part rises into place one after another. */
    private fun enter(group: ViewGroup) {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        for (index in 0 until group.childCount) {
            val child = group.getChildAt(index)
            if (child.visibility != View.VISIBLE) continue
            child.alpha = 0f
            child.translationY = dp(24f).toFloat()
            child.animate().alpha(1f).translationY(0f).setStartDelay(60L + index * 45L)
                .setDuration(GlanceMotion.LONG).setInterpolator(GlanceMotion.ENTER).start()
        }
    }

    private fun button(label: Int, fill: ExpressiveRole?, text: ExpressiveRole, onClick: (View) -> Unit) = TextView(context).apply {
        this.text = resources.getString(label)
        ExpressiveType.LABEL_LARGE.applyTo(this, text)
        gravity = Gravity.CENTER
        minHeight = dp(48f)
        setPadding(dp(20f), 0, dp(20f), 0)
        val surface = Surface(context, fill?.of(context) ?: 0, dp(28f).toFloat())
        background = surface.drawable
        isClickable = true
        isFocusable = true
        setOnClickListener(onClick)
        GlanceMotion.pressable(this, 0.96f)
    }

    private fun emptyText(id: Int) = TextView(context).apply {
        text = resources.getString(id)
        ExpressiveType.BODY_LARGE.applyTo(this, ExpressiveRole.ON_SURFACE_VARIANT)
        gravity = Gravity.CENTER
    }

    private fun margins(start: Float, top: Float, end: Float, bottom: Float) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(start)
            topMargin = dp(top)
            marginEnd = dp(end)
            bottomMargin = dp(bottom)
        }

    private fun dp(value: Float): Int = context.dpOf(value)

    private companion object {
        /** A card showing the system wallpaper. */
        const val SYSTEM = ""
        const val CAROUSEL_SHARE = 0.46f
        const val TINT = 0.22f
        const val UNDO_MILLIS = 8_000
    }
}
