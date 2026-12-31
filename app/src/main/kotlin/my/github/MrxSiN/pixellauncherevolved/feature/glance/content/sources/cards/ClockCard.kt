package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.cards

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.AlarmClock
import android.text.format.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceFormats
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceItem
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceMoment
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOption
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOptions
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceSource
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Art

/**
 * The current time as a card; tapping shows the clock app's alarms. Rewritten from Smartspacer's
 * `TimeTarget`, which asks its broadcast provider for the same minute tick.
 *
 * `ACTION_TIME_TICK` is a system broadcast that arrives once a minute; the receiver is registered
 * only while the card is switched on, and each tick just says the content changed. The time is
 * formatted when At a Glance asks, in the 12 or 24 hour style the user chose.
 */
class ClockCard : GlanceSource("clock", Kind.CARD, R.string.glance_card_clock_title, R.string.glance_card_clock_description) {

    override val options = listOf(
        GlanceFormats.time(),
        GlanceOption(
            FACE, R.string.glance_option_clock_face, GlanceOption.Type.CHOICE, R.string.glance_option_clock_sun,
            listOf(
                GlanceOption.Choice("8", R.string.glance_option_clock_flower),
                GlanceOption.Choice("4", R.string.glance_option_clock_clover),
                GlanceOption.Choice("0", R.string.glance_option_clock_round),
            ),
        ),
        GlanceOptions.toggle(DATE, R.string.glance_option_clock_date),
        GlanceOptions.toggle(ALARM, R.string.glance_option_clock_alarm),
    )

    override fun onOptionsChanged() = host.changed()

    private val open by lazy { Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

    /** Read as the time ticks, not as At a Glance asks: it is a Binder call. */
    @Volatile private var alarm = 0L

    private fun readAlarm() {
        alarm = if (on(ALARM)) host.context.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime ?: 0L else 0L
    }

    private val ticked = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            readAlarm()
            host.changed()
        }
    }

    override fun start() {
        val filter = IntentFilter(Intent.ACTION_TIME_TICK).apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED)
        }
        readAlarm()
        host.context.registerReceiver(ticked, filter, Context.RECEIVER_NOT_EXPORTED)
    }

    override fun stop() {
        runCatching { host.context.unregisterReceiver(ticked) }
    }

    override fun content(): GlanceItem = item(Date())

    /** Demo: the time the moment names. */
    override fun preview(moment: GlanceMoment): GlanceItem = item(Date(moment.millis()))

    private fun item(at: Date): GlanceItem = GlanceItem(
        title = GlanceFormats.clock(host.context, option(GlanceFormats.FORMAT), at.time),
        subtitle = listOfNotNull(
            if (on(DATE)) DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEMMMd"), at) else null,
            alarm.takeIf { it - at.time in 1..DAY }?.let { host.string(R.string.glance_card_clock_alarm, DateFormat.getTimeFormat(host.context).format(Date(it))) },
        ).joinToString(" · ").ifEmpty { null },
        icon = host.icon(R.drawable.ic_glance_card_clock),
        tapIntent = open,
        scene = GlanceScene(
            Art.CLOCK, mood = Calendar.getInstance().run { time = at; get(Calendar.HOUR_OF_DAY) * 60 + get(Calendar.MINUTE) },
            lobes = option(FACE)?.toIntOrNull() ?: 12,
        ),
    )

    private companion object {
        const val FACE = "face"
        const val DATE = "date"
        const val ALARM = "alarm"
        const val DAY = 24L * 60 * 60 * 1000
    }
}
