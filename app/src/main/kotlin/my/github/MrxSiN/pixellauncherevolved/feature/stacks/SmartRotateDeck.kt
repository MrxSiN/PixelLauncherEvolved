package my.github.MrxSiN.pixellauncherevolved.feature.stacks

import android.content.Context
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView

import kotlin.math.roundToInt

import my.github.MrxSiN.pixellauncherevolved.core.ExpressiveMotion
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveRole
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveShapes
import my.github.MrxSiN.pixellauncherevolved.feature.settings.ExpressiveType
import my.github.MrxSiN.pixellauncherevolved.feature.settings.dpOf

/**
 * A stack as a fanned deck of its widgets' previews: the one that would show in front, the others
 * peeking out to either side behind it. [show] springs a card to the front. Its caption, not the
 * deck, is what TalkBack reads.
 */
internal class SmartRotateDeck(
    context: Context,
    previews: List<Drawable?>,
    labels: List<CharSequence>,
    private val cardWidth: Int,
    private val cardHeight: Int,
) : FrameLayout(context) {

    private val cards: List<View> = previews.indices.map { index -> card(previews[index], labels[index]) }
    private var front = -1

    init {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        clipChildren = false
        clipToPadding = false
        minimumHeight = cardHeight + context.dpOf(40f)
        for (card in cards) addView(card, LayoutParams(cardWidth, cardHeight, Gravity.CENTER))
    }

    fun show(index: Int, animate: Boolean) {
        if (index == front || index !in cards.indices) return
        front = index
        val end = if (context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL) -1f else 1f
        val order = listOf(index) + cards.indices.filter { it != index }
        order.forEachIndexed { position, at ->
            val card = cards[at]
            // Behind the front card, alternately to the end and the start.
            val level = (position + 1) / 2
            val side = if (position % 2 == 1) end else -end
            val x = if (position == 0) 0f else side * (cardWidth * 0.2f + context.dpOf(12f) * (level - 1))
            val y = context.dpOf(8f).toFloat() * level
            val turn = if (position == 0) 0f else side * 5f * level
            val scale = 1f - (0.1f * level).coerceAtMost(0.3f)
            val alpha = if (position == 0) 1f else (0.85f - 0.2f * (level - 1)).coerceAtLeast(0.3f)
            card.translationZ = context.dpOf(2f).toFloat() * (cards.size - position)
            if (animate) {
                card.animate().translationX(x).translationY(y).rotation(turn).scaleX(scale).scaleY(scale).alpha(alpha)
                    .setDuration(SPRING_MS).setInterpolator(ExpressiveMotion.spatialSpring(SPRING_MS)).start()
            } else {
                card.translationX = x
                card.translationY = y
                card.rotation = turn
                card.scaleX = scale
                card.scaleY = scale
                card.alpha = alpha
            }
        }
    }

    private fun card(preview: Drawable?, label: CharSequence): View = FrameLayout(context).apply {
        val radius = context.dpOf(24f).toFloat()
        background = ExpressiveShapes.rounded(ExpressiveRole.SURFACE_BRIGHT.of(context), radius)
        outlineProvider = ViewOutlineProvider.BACKGROUND
        clipToOutline = true
        val inset = (radius / 3).roundToInt()
        setPadding(inset, inset, inset, inset)
        if (preview != null) {
            // Its own copy: the card list draws the same preview at its own size.
            addView(ImageView(context).apply {
                setImageDrawable(preview.constantState?.newDrawable() ?: preview)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        } else {
            addView(TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                ExpressiveType.TITLE_MEDIUM.applyTo(this, ExpressiveRole.ON_SURFACE)
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
    }

    private companion object {
        const val SPRING_MS = 500L
    }
}
