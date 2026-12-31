package my.github.MrxSiN.pixellauncherevolved.feature.stacks

import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceWhen

/**
 * What a stack member's rule can hold, and how strongly each value asks.
 *
 * A value is one of [GlanceWhen]'s (a part of the day, a state of the phone or a
 * custom time), [MODE] and a Mode's id, [PLACE] and a place's id, or [QUIET],
 * which is no condition: that member is never brought forward for new content.
 */
internal object StackRules {
    const val MODE = GlanceWhen.MODE_PREFIX
    const val PLACE = GlanceWhen.PLACE_PREFIX
    const val QUIET = "quiet"

    /** A pick made for new content, never stored in a rule. */
    const val NEW = "new"

    /** The parts of the day, in [StackGraph.Slot] order from morning. */
    val PARTS = listOf(GlanceWhen.MORNING, GlanceWhen.AFTERNOON, GlanceWhen.EVENING, GlanceWhen.NIGHT)

    /** The states of the phone a widget can come forward for; At a Glance offers more. */
    val STATES = GlanceWhen.stateValues.let { it.subList(0, it.indexOf(GlanceWhen.DND) + 1) }

    private const val RANK_PLACE = 8
    private const val RANK_MODE = 7
    private const val RANK_LISTENING = 6
    private const val RANK_NEW = 5
    private const val RANK_SAVING = 4
    private const val RANK_CHARGING = 3
    private const val RANK_STATE = 2
    private const val RANK_TIME = 1
    private const val RANK_PART = 0

    /** A state of the phone or a time, which [GlanceWhen] can answer; a Mode or place is not. */
    fun isWatched(value: String): Boolean = GlanceWhen.isState(value) || value in PARTS || GlanceWhen.parseCustom(value) >= 0

    /** Higher asks louder; -1 for a value that is no condition, which therefore never holds. */
    fun rank(value: String): Int = when {
        value.startsWith(PLACE) -> RANK_PLACE
        value.startsWith(MODE) -> RANK_MODE
        value == GlanceWhen.MUSIC || value == GlanceWhen.HEADPHONES -> RANK_LISTENING
        value == NEW -> RANK_NEW
        value == GlanceWhen.LOW_BATTERY || value == GlanceWhen.SAVER -> RANK_SAVING
        value == GlanceWhen.CHARGING -> RANK_CHARGING
        GlanceWhen.isState(value) -> RANK_STATE
        value in PARTS -> RANK_PART
        GlanceWhen.parseCustom(value) >= 0 -> RANK_TIME
        else -> -1
    }
}

/**
 * Which widget of a stack should show, and the little it remembers to decide: when the person last
 * chose, which widget a passing condition brought forward and which it replaced, and new content
 * that is still fresh. All in memory, with the time passed in, so it is tested without a phone.
 */
internal class StackRotation {

    /** The member at [index] asks to show because [value] holds. */
    class Pick(val index: Int, val value: String)

    private class Memory {
        var chosenAt = 0L
        var promotedId = 0
        var promotedAt = 0L
        var promotedUntil = 0L
        var broughtId = 0
        var replacedId = 0
    }

    /** By member id, so it follows a stack through reorders and swaps. */
    private val byMember = HashMap<Int, Memory>()

    private fun memory(stack: StackGraph.Stack): Memory {
        val found = stack.members.firstOrNull { it in byMember }?.let(byMember::get) ?: Memory()
        for (id in stack.members) byMember[id] = found
        return found
    }

    /** The person has just chosen what [stack] shows: their choice ends what was brought forward. */
    fun chosen(stack: StackGraph.Stack, now: Long) {
        memory(stack).apply {
            chosenAt = now
            promotedId = 0
            broughtId = 0
            replacedId = 0
        }
    }

    /** How long ago the person last chose what [stack] shows; a long time when never in this process. */
    fun sinceChosen(stack: StackGraph.Stack, now: Long): Long {
        val at = memory(stack).chosenAt
        return if (at == 0L) Long.MAX_VALUE else now - at
    }

    /** Member [id]'s content changed; false when this stack had new content brought forward too recently. */
    fun promote(stack: StackGraph.Stack, id: Int, now: Long): Boolean {
        val memory = memory(stack)
        if (memory.promotedAt != 0L && now - memory.promotedAt < PROMOTE_EVERY_MS) return false
        memory.promotedAt = now
        memory.promotedId = id
        memory.promotedUntil = now + PROMOTED_FOR_MS
        return true
    }

    /**
     * The member [stack] should show now, or -1 to leave it as it is.
     *
     * [smart] counts the members' rules and the day's turns, [promoting] new content. A condition
     * that started holding ([since], 0 for unknown) after the person's choice may rotate at once;
     * anything else waits [GRACE_MS]. When what brought a member forward ends and nothing else
     * holds, the member it replaced comes back.
     */
    fun evaluate(
        stack: StackGraph.Stack,
        smart: Boolean,
        promoting: Boolean,
        now: Long,
        slot: Int,
        holds: (String) -> Boolean,
        since: (String) -> Long,
    ): Int {
        val memory = memory(stack)
        if (memory.promotedId != 0 && (!promoting || now >= memory.promotedUntil || stack.indexOf(memory.promotedId) < 0)) {
            memory.promotedId = 0
        }
        if (memory.broughtId != 0 && stack.shownId != memory.broughtId) forget(memory)

        val chosenAt = memory.chosenAt
        val graceOver = chosenAt == 0L || now - chosenAt > GRACE_MS
        val fresh = if (chosenAt == 0L || now - chosenAt > PROMOTED_GRACE_MS) memory.promotedId else 0
        val pick = pick(stack, smart, fresh, holds) { graceOver || since(it) > chosenAt }
        if (pick != null) {
            val id = stack.members[pick.index]
            if (pick.value in StackRules.PARTS) {
                forget(memory)
            } else if (id != stack.shownId) {
                if (memory.broughtId == 0) memory.replacedId = stack.shownId
                memory.broughtId = id
            }
            return pick.index
        }
        if (smart && graceOver && stack.isUnconditioned) {
            forget(memory)
            return stack.shareOfDay(slot)
        }
        if (memory.broughtId == 0) return -1
        val back = stack.indexOf(memory.replacedId)
        forget(memory)
        return back
    }

    private fun forget(memory: Memory) {
        memory.broughtId = 0
        memory.replacedId = 0
    }

    companion object {
        /** Smart rotate leaves a stack alone this long after the person chose its widget. */
        const val GRACE_MS = 2 * 60 * 60 * 1000L

        /** New content waits this long after the person's choice instead. */
        const val PROMOTED_GRACE_MS = 5 * 60 * 1000L

        /** New content stays brought forward this long. */
        const val PROMOTED_FOR_MS = 30 * 60 * 1000L

        /** At most one stack's new content in this long. */
        const val PROMOTE_EVERY_MS = 2 * 60 * 1000L

        /**
         * The member asking loudest among those whose condition [holds] and is [eligible], ties to
         * the earlier one, or null when none asks. [promoted] is the member with fresh content.
         */
        fun pick(
            stack: StackGraph.Stack,
            smart: Boolean,
            promoted: Int,
            holds: (String) -> Boolean,
            eligible: (String) -> Boolean = { true },
        ): Pick? {
            var best = -1
            var bestRank = -1
            var bestValue = ""
            for (index in stack.members.indices) {
                if (smart) {
                    for (value in stack.rules[index]) {
                        val rank = StackRules.rank(value)
                        if (rank > bestRank && holds(value) && eligible(value)) {
                            best = index
                            bestRank = rank
                            bestValue = value
                        }
                    }
                }
                if (stack.members[index] == promoted && StackRules.rank(StackRules.NEW) > bestRank) {
                    best = index
                    bestRank = StackRules.rank(StackRules.NEW)
                    bestValue = StackRules.NEW
                }
            }
            return if (best < 0) null else Pick(best, bestValue)
        }
    }
}

/** When each condition in use last started to hold, for [StackRotation]'s grace. */
internal class ConditionClock {
    private val started = HashMap<String, Long>()
    private val seenOff = HashSet<String>()

    /**
     * Notes which of [values] hold at [now]. One already holding when first seen started at an
     * unknown time, 0: only a change seen here counts as starting.
     */
    fun observe(values: Set<String>, now: Long, holds: (String) -> Boolean) {
        for (value in values) {
            if (holds(value)) {
                if (value !in started) started[value] = if (value in seenOff) now else 0L
            } else {
                started.remove(value)
                seenOff.add(value)
            }
        }
        started.keys.retainAll(values)
        seenOff.retainAll(values)
    }

    fun since(value: String): Long = started[value] ?: 0L
}
