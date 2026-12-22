package my.github.MrxSiN.pixellauncherevolved.feature.glance.content

import android.app.smartspace.SmartspaceAction
import android.app.smartspace.SmartspaceTarget
import android.app.smartspace.uitemplatedata.BaseTemplateData
import android.app.smartspace.uitemplatedata.TapAction
import android.app.smartspace.uitemplatedata.Text
import android.content.ComponentName
import android.os.Process

import android.app.smartspace.uitemplatedata.Icon as TemplateIcon

/**
 * Turns [GlanceItem]s into the framework's `SmartspaceTarget`s and merges them into the list the
 * launcher's At a Glance view is given.
 *
 * Rewritten from Smartspacer's `TargetTemplate.Basic`, `ComplicationTemplate.Basic` and the
 * default `TargetMerger`: a card is its own page with a header action and a default template; an
 * extra fills the first free item beside the date on the first page that has a template.
 */
internal class GlanceTargets(private val component: ComponentName) {

    /** `SmartspaceTarget.FEATURE_*` and `UI_TEMPLATE_DEFAULT`, read once from the framework, not inlined. */
    private val constants = HashMap<String, Int>()

    private fun constant(name: String): Int = constants.getOrPut(name) {
        runCatching { SmartspaceTarget::class.java.getField(name).getInt(null) }.getOrDefault(0)
    }

    /** The card last built for each id and the item it was built from (see [card]). */
    private class Built(val item: GlanceItem, val target: SmartspaceTarget)

    private val built = java.util.concurrent.ConcurrentHashMap<String, Built>()

    /**
     * [item] as a card. The same item object as last time (most sources keep theirs until it
     * changes) gives back the same target, without building it again: a target never changes.
     */
    fun card(id: String, item: GlanceItem): SmartspaceTarget {
        built[id]?.let { if (it.item === item) return it.target }
        if (item.live) liveIds += id else liveIds -= id
        return build(id, item).also { built[id] = Built(item, it) }
    }

    /**
     * [item] as a card for the settings preview: built afresh and remembered nowhere, so showing what
     * a source would do at another moment never replaces the home screen's card for it.
     */
    fun sample(id: String, item: GlanceItem): SmartspaceTarget = build(id, item)

    /** A source stopped: its last card is let go. */
    fun forget(id: String) {
        built.remove(id)
    }

    private fun build(id: String, item: GlanceItem): SmartspaceTarget {
        val header = SmartspaceAction.Builder("${id}_header", item.title.toString())
            .setSubtitle(item.subtitle)
            .setIcon(item.icon)
            .setPendingIntent(item.tap)
            .setIntent(item.tapIntent)
            .build()
        // A card of remote views (a hosted widget) carries no text template; the adapter keeps it for its remote views.
        val template = if (item.remoteViews != null) null else BaseTemplateData.Builder(constant(UI_TEMPLATE_DEFAULT))
            .setPrimaryItem(subItem("${id}_primary", item.title, null, item))
            .setSubtitleItem(subItem("${id}_subtitle", item.subtitle ?: "", item.icon, item))
            .build()
        // The framework refuses a sub-item with no text, icon or tap, so a card with only a title
        // (a greeting, say) leaves its subtitle out rather than passing an empty one.
        return SmartspaceTarget.Builder(id, component, Process.myUserHandle())
            .setFeatureType(constant(item.feature))
            .setHeaderAction(header)
            .setBaseAction(SmartspaceAction.Builder("${id}_base", "").build())
            .apply { if (template != null) setTemplateData(template) }
            .setRemoteViews(item.remoteViews)
            .build()
    }

    /**
     * [targets] with [extras] beside the date and [cards] placed: the first [lead] cards before the
     * launcher's own pages and the rest after them, or, for a [lead] below 0 (its place never
     * chosen), every card after the launcher's first page. With [hideStock], while there is any card,
     * only the cards, the extras beside their text. [targets] itself when there is nothing to add.
     * Never changes [targets] or what it holds.
     */
    fun merge(targets: List<*>, cards: List<SmartspaceTarget>, lead: Int, extras: List<Pair<String, GlanceItem>>, hideStock: Boolean = false): List<*> {
        if (cards.isEmpty() && extras.isEmpty()) return targets
        if (hideStock && cards.isNotEmpty()) {
            var left = extras
            return cards.map { card ->
                if (left.isEmpty() || card.templateData == null) return@map card
                val (placed, rest) = withExtras(card, left)
                left = rest
                placed
            }
        }
        // A card the system already shows a card of the same kind for (Pixel's own torch card, say)
        // is left out rather than shown twice.
        val undefined = constant(FEATURE_UNDEFINED)
        val out = ArrayList<Any?>(targets.size + cards.size)
        var before = 0
        val after = ArrayList<SmartspaceTarget>(cards.size)
        cards.forEachIndexed { index, card ->
            if (card.featureType != undefined && targets.any { it is SmartspaceTarget && it.featureType == card.featureType }) return@forEachIndexed
            if (index < lead) {
                out += card
                before++
            } else {
                after += card
            }
        }
        var pending = extras
        for (index in targets.indices) {
            var target = targets[index]
            if (pending.isNotEmpty() && target is SmartspaceTarget && target.templateData != null) {
                val (placed, left) = withExtras(target, pending)
                target = placed
                pending = left
            }
            out += target
            if (index == 0 && lead < 0) out.addAll(after)
        }
        if (targets.isEmpty() || lead >= 0) out.addAll(after)
        return out
    }

    /** [target] with as many [extras] as it has free items for, and the extras left over. */
    private fun withExtras(target: SmartspaceTarget, extras: List<Pair<String, GlanceItem>>): Pair<SmartspaceTarget, List<Pair<String, GlanceItem>>> {
        val data = target.templateData ?: return target to extras
        val queue = ArrayDeque(extras)
        fun next() = queue.removeFirstOrNull()?.let { (id, item) -> subItem(id, item.title, item.icon, item) }
        val subtitle = data.subtitleItem ?: next()
        val supplemental = data.subtitleSupplementalItem ?: next()
        if (queue.size == extras.size) return target to extras

        val rebuilt = BaseTemplateData.Builder(data.templateType)
            .setPrimaryItem(data.primaryItem)
            .setSubtitleItem(subtitle)
            .setSubtitleSupplementalItem(supplemental)
            .setSupplementalLineItem(data.supplementalLineItem)
            .setSupplementalAlarmItem(data.supplementalAlarmItem)
            .setLayoutWeight(data.layoutWeight)
            .build()
        return copy(target, rebuilt) to queue.toList()
    }

    private fun copy(target: SmartspaceTarget, data: BaseTemplateData): SmartspaceTarget =
        SmartspaceTarget.Builder(target.smartspaceTargetId, target.componentName, target.userHandle)
            .setHeaderAction(target.headerAction)
            .setBaseAction(target.baseAction)
            .setCreationTimeMillis(target.creationTimeMillis)
            .setExpiryTimeMillis(target.expiryTimeMillis)
            .setScore(target.score)
            .setActionChips(target.actionChips)
            .setIconGrid(target.iconGrid)
            .setFeatureType(target.featureType)
            .setSensitive(target.isSensitive)
            .setShouldShowExpanded(target.shouldShowExpanded())
            .setSourceNotificationKey(target.sourceNotificationKey)
            .setAssociatedSmartspaceTargetId(target.associatedSmartspaceTargetId)
            .setSliceUri(target.sliceUri)
            .setWidget(target.widget)
            .setTemplateData(data)
            .setRemoteViews(target.remoteViews)
            .build()

    private fun subItem(id: String, text: CharSequence, icon: android.graphics.drawable.Icon?, item: GlanceItem): BaseTemplateData.SubItemInfo? {
        if (text.isEmpty() && icon == null) return null
        val builder = BaseTemplateData.SubItemInfo.Builder().setText(Text.Builder(text).build())
        if (icon != null) builder.setIcon(TemplateIcon.Builder(icon).setShouldTint(item.tintIcon).build())
        if (item.tap != null || item.tapIntent != null) {
            builder.setTapAction(TapAction.Builder(id).setPendingIntent(item.tap).setIntent(item.tapIntent).build())
        }
        return builder.build()
    }

    companion object {
        /** Ids of the cards last built from a [GlanceItem.live] item; each id is one source's, so a set is enough. */
        private val liveIds: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

        /** Whether [target] is one of this module's [GlanceItem.live] cards. */
        fun live(target: SmartspaceTarget): Boolean = target.smartspaceTargetId in liveIds

        private const val UI_TEMPLATE_DEFAULT = "UI_TEMPLATE_DEFAULT"
        private const val FEATURE_UNDEFINED = "FEATURE_UNDEFINED"
    }
}
