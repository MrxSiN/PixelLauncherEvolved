package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.cards

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.text.format.DateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceItem
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceMoment
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOption
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOptions
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceSource
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Art

/**
 * "Good morning", "Good afternoon", "Good evening" or "Good night". Rewritten from Smartspacer's
 * `GreetingTarget` (with its name option, "Good morning, Name"): morning from 03:00, afternoon from 12:00, evening from
 * 18:00, night from 22:00.
 *
 * One callback is scheduled for the next boundary, and again after a time or zone change; there is no
 * polling. Its scene is the sky at that hour. Like Smartspacer's, the card has nothing to tap.
 */
class GreetingCard : GlanceSource("greeting", Kind.CARD, R.string.glance_card_greeting_title, R.string.glance_card_greeting_description) {

    override val options = listOf(
        GlanceOption(GlanceOptions.NAME, R.string.glance_option_greeting_name, GlanceOption.Type.TEXT),
        GlanceOptions.toggle(DATE, R.string.glance_option_greeting_date),
    ) + PERIODS.map { (name, title, words) -> GlanceOption(name, title, GlanceOption.Type.TEXT, words) }


    private val changed = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = reschedule()
    }

    private val recheck = Runnable { reschedule() }

    override fun onOptionsChanged() {
        host.changed()
    }

    override fun start() {
        val filter = IntentFilter(Intent.ACTION_TIME_CHANGED).apply { addAction(Intent.ACTION_TIMEZONE_CHANGED) }
        host.context.registerReceiver(changed, filter, Context.RECEIVER_NOT_EXPORTED)
        reschedule()
    }

    override fun stop() {
        host.main.removeCallbacks(recheck)
        runCatching { host.context.unregisterReceiver(changed) }
    }

    private fun reschedule() {
        host.main.removeCallbacks(recheck)
        val now = System.currentTimeMillis()
        val at = GlanceCardTimes.nextGreetingChange(now, TimeZone.getDefault())
        host.main.postAtTime(recheck, SystemClock.uptimeMillis() + (at - now))
        host.changed()
    }

    override fun content(): GlanceItem = greeting(Calendar.getInstance().get(Calendar.HOUR_OF_DAY) * 60)

    /** Demo: the greeting for the moment's time of day. */
    override fun preview(moment: GlanceMoment): GlanceItem = greeting(moment.minuteOfDay)

    /** The greeting of the time of day whose words are being written. */
    override fun exampleOf(name: String): GlanceItem? =
        PERIODS.indexOfFirst { it.first == name }.takeIf { it >= 0 }?.let { period -> greeting((0 until 24).first { GlanceCardTimes.greetingPeriod(it) == period } * 60) }

    private fun greeting(minute: Int): GlanceItem {
        val period = GlanceCardTimes.greetingPeriod(minute / 60)
        val (own, _, words) = PERIODS[period]
        val greeting = option(own)?.trim()?.takeIf { it.isNotEmpty() } ?: host.string(words)
        val who = option(GlanceOptions.NAME).orEmpty().trim()
        return GlanceItem(
            title = if (who.isEmpty()) greeting else host.string(R.string.glance_option_greeting_named, greeting, who),
            subtitle = if (on(DATE)) DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEMMMMd"), System.currentTimeMillis()) else null,
            icon = host.icon(R.drawable.ic_glance_greeting),
            scene = GlanceScene(Art.COOKIE, lobes = 12, icon = host.icon(PICTURES[period])),
        )
    }

    private companion object {
        const val DATE = "date"
        val PICTURES = intArrayOf(R.drawable.ic_when_morning, R.drawable.ic_when_afternoon, R.drawable.ic_when_evening, R.drawable.ic_when_night)

        /** Morning, afternoon, evening and night: the option with the person's own words, its name and ours. */
        val PERIODS = listOf(
            Triple("morning", R.string.glance_option_greeting_morning, R.string.glance_card_greeting_morning),
            Triple("afternoon", R.string.glance_option_greeting_afternoon, R.string.glance_card_greeting_afternoon),
            Triple("evening", R.string.glance_option_greeting_evening, R.string.glance_card_greeting_evening),
            Triple("night", R.string.glance_option_greeting_night, R.string.glance_card_greeting_night),
        )
    }
}
