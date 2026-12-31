package my.github.MrxSiN.pixellauncherevolved.feature.stacks

import android.content.Context
import android.content.res.Resources

import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceWhen
import my.github.MrxSiN.pixellauncherevolved.feature.settings.GlanceSourceDialog

/** A rule in plain words: "With music, or in the evening". */
internal class StackRuleText(
    private val context: Context,
    private val strings: Resources,
    /** A Mode's name by id, or null when not known. */
    private val modeName: (String) -> String?,
    /** A saved place's name by id, or null when it is gone. */
    private val placeName: (String) -> String?,
) {

    /** The words for [rule], or null when it names no condition. */
    fun summary(rule: List<String>): String? {
        val parts = rule.mapNotNull(::phrase)
        if (parts.isEmpty()) return null
        val joined = if (parts.size == 1) parts[0]
        else strings.getString(R.string.widget_stacks_when_or, parts.dropLast(1).joinToString(", "), parts.last())
        return joined.replaceFirstChar { it.titlecase(strings.configuration.locales[0]) }
    }

    /** One value as the end of a sentence, or null for one that is no condition. */
    fun phrase(value: String): String? {
        val fixed = when (value) {
            GlanceWhen.MUSIC -> R.string.widget_stacks_when_music
            GlanceWhen.HEADPHONES -> R.string.widget_stacks_when_headphones
            GlanceWhen.CHARGING -> R.string.widget_stacks_when_charging
            GlanceWhen.LOW_BATTERY -> R.string.widget_stacks_when_low_battery
            GlanceWhen.WIFI -> R.string.widget_stacks_when_wifi
            GlanceWhen.MOBILE -> R.string.widget_stacks_when_mobile
            GlanceWhen.SAVER -> R.string.widget_stacks_when_saver
            GlanceWhen.OFFLINE -> R.string.widget_stacks_when_offline
            GlanceWhen.VPN -> R.string.widget_stacks_when_vpn
            GlanceWhen.AIRPLANE -> R.string.widget_stacks_when_airplane
            GlanceWhen.DND -> R.string.widget_stacks_when_dnd
            GlanceWhen.UNPLUGGED -> R.string.widget_stacks_when_unplugged
            GlanceWhen.FULL -> R.string.widget_stacks_when_full
            GlanceWhen.WIRELESS -> R.string.widget_stacks_when_wireless_charging
            GlanceWhen.HALF_BATTERY -> R.string.widget_stacks_when_half_battery
            GlanceWhen.HOT -> R.string.widget_stacks_when_hot
            GlanceWhen.BLUETOOTH -> R.string.widget_stacks_when_bluetooth
            GlanceWhen.CALL -> R.string.widget_stacks_when_call
            GlanceWhen.SILENT -> R.string.widget_stacks_when_silent
            GlanceWhen.VIBRATE -> R.string.widget_stacks_when_vibrate
            GlanceWhen.TORCH -> R.string.widget_stacks_when_torch
            GlanceWhen.DARK -> R.string.widget_stacks_when_dark
            GlanceWhen.LOW_STORAGE -> R.string.widget_stacks_when_low_storage
            GlanceWhen.SIGN_IN -> R.string.widget_stacks_when_sign_in
            GlanceWhen.ROAMING -> R.string.widget_stacks_when_roaming
            GlanceWhen.ALARM -> R.string.widget_stacks_when_alarm
            GlanceWhen.EVENT -> R.string.widget_stacks_when_event
            GlanceWhen.NOTIFICATION -> R.string.widget_stacks_when_notification
            GlanceWhen.NAVIGATION -> R.string.widget_stacks_when_navigation
            GlanceWhen.TIMER -> R.string.widget_stacks_when_timer
            GlanceWhen.PROGRESS -> R.string.widget_stacks_when_progress
            GlanceWhen.MORNING -> R.string.widget_stacks_when_morning
            GlanceWhen.AFTERNOON -> R.string.widget_stacks_when_afternoon
            GlanceWhen.EVENING -> R.string.widget_stacks_when_evening
            GlanceWhen.NIGHT -> R.string.widget_stacks_when_night
            StackRules.NEW -> R.string.widget_stacks_when_new
            else -> 0
        }
        if (fixed != 0) return strings.getString(fixed)
        val custom = GlanceWhen.parseCustom(value)
        return when {
            custom >= 0 -> strings.getString(
                R.string.widget_stacks_when_time,
                GlanceSourceDialog.clock(context, GlanceWhen.customStart(custom)),
                GlanceSourceDialog.clock(context, GlanceWhen.customEnd(custom) % (24 * 60)),
            )
            value.startsWith(StackRules.MODE) -> modeName(value.removePrefix(StackRules.MODE))
                ?.let { strings.getString(R.string.widget_stacks_when_mode, it) }
                ?: strings.getString(R.string.widget_stacks_when_some_mode)
            value.startsWith(StackRules.PLACE) -> placeName(value.removePrefix(StackRules.PLACE))
                ?.let { strings.getString(R.string.widget_stacks_when_place, it) }
            else -> null
        }
    }
}
