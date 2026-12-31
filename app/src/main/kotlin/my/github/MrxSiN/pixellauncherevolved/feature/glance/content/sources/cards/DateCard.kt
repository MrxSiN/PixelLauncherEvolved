package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.cards

import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.icu.text.DateFormat
import android.icu.text.DateFormatSymbols
import android.icu.text.DisplayContext
import android.os.SystemClock
import android.provider.CalendarContract
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceFormats
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceItem
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOptions
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceSource
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Art
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Pill
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Strip

/**
 * Today's date, such as "Fri, Nov 13", in the user's language; tapping opens the calendar at today.
 * Rewritten from Smartspacer's `DateTarget` (without its custom pattern option): the same ICU
 * skeleton `EEEMMMd`, capitalised for the start of a sentence.
 *
 * One callback is scheduled for the next midnight; time, zone and language changes re-read the
 * format. There is no polling.
 */
class DateCard : GlanceSource("date", Kind.CARD, R.string.glance_card_date_title, R.string.glance_card_date_description) {

    override val options = listOf(
        GlanceFormats.date(),
        GlanceOptions.toggle(WEEK, R.string.glance_option_date_week),
        GlanceOptions.toggle(WEEK_NUMBER, R.string.glance_option_date_week_number),
        GlanceOptions.toggle(YEAR_DAY, R.string.glance_option_date_year_day, on = false),
    )

    @Volatile private var item: GlanceItem? = null

    override fun onOptionsChanged() = reschedule()

    private val changed = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            reschedule()
        }
    }

    private val recheck = Runnable { reschedule() }

    override fun start() {
        val filter = IntentFilter(Intent.ACTION_TIME_CHANGED).apply {
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_LOCALE_CHANGED)
        }
        host.context.registerReceiver(changed, filter, Context.RECEIVER_NOT_EXPORTED)
        reschedule()
    }

    override fun stop() {
        host.main.removeCallbacks(recheck)
        runCatching { host.context.unregisterReceiver(changed) }
        item = null
    }

    private fun reschedule() {
        host.main.removeCallbacks(recheck)
        val now = System.currentTimeMillis()
        item = build(now)
        host.main.postAtTime(recheck, SystemClock.uptimeMillis() + (GlanceCardTimes.nextMidnight(now, TimeZone.getDefault()) - now))
        host.changed()
    }

    override fun content(): GlanceItem? = item

    override fun example(): GlanceItem? = build(System.currentTimeMillis())

    private fun build(now: Long): GlanceItem {
        val locale = Locale.getDefault()
        val today = Calendar.getInstance(locale).apply { timeInMillis = now }
        val day = today.get(Calendar.DAY_OF_WEEK) - 1
        val first = today.firstDayOfWeek - 1
        val letters = DateFormatSymbols.getInstance(locale).getWeekdays(DateFormatSymbols.STANDALONE, DateFormatSymbols.NARROW)
        val month = GlanceFormats.write("LLL", now).orEmpty().replace(' ', '\u00A0').uppercase(locale)
        val said = GlanceFormats.write(option(GlanceFormats.FORMAT), now)
            ?: DateFormat.getInstanceForSkeleton(SKELETON).apply { setContext(DisplayContext.CAPITALIZATION_FOR_BEGINNING_OF_SENTENCE) }.format(Date(now))
        return GlanceItem(
            title = said,
            subtitle = listOfNotNull(
                if (on(WEEK_NUMBER)) host.string(R.string.glance_card_date_week, today.get(Calendar.WEEK_OF_YEAR)) else null,
                if (on(YEAR_DAY)) host.string(R.string.glance_card_date_day, today.get(Calendar.DAY_OF_YEAR), today.getActualMaximum(Calendar.DAY_OF_YEAR)) else null,
            ).joinToString(" · ").ifEmpty { null },
            icon = host.icon(R.drawable.ic_glance_card_date),
            tapIntent = Intent(Intent.ACTION_VIEW, ContentUris.appendId(CalendarContract.CONTENT_URI.buildUpon().appendPath("time"), now).build()).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED,
            ),
            scene = GlanceScene(
                Art.LEAF, if (on(WEEK)) Strip.WEEK else Strip.NONE, glyph = "$month ${today.get(Calendar.DAY_OF_MONTH)}",
                pills = (0 until 7).map { Pill(letters[(first + it) % 7 + 1]) }, mood = (day - first + 7) % 7,
            ),
        )
    }

    private companion object {
        const val SKELETON = "EEEEMMMMd"
        const val WEEK = "week"
        const val WEEK_NUMBER = "week_number"
        const val YEAR_DAY = "year_day"
    }
}
