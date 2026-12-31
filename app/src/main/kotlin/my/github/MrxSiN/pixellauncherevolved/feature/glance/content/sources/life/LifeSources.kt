package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life

import android.Manifest
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.ULocale
import android.net.Uri
import android.os.Handler
import android.os.PowerManager
import android.os.SystemClock
import android.text.format.DateFormat
import java.time.LocalDate
import java.time.MonthDay
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Date
import java.util.TimeZone
import my.github.MrxSiN.pixellauncherevolved.R
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceFormats
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceItem
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceMoment
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOption
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceOptions
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceSource
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.GlanceScene.Art
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.cards.GlanceCardTimes
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.more.NotificationPick
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.more.WellbeingTally

/**
 * A source that builds its item off the main thread or on a schedule and keeps it in one
 * `@Volatile` field: [publish] tells At a Glance only when the title or subtitle changed. [worker]
 * is the shared [GlanceWorker], valid from [start] to [stop]; post to it with `this` as the token.
 */
abstract class ItemSource(id: String, kind: Kind, title: Int, description: Int) : GlanceSource(id, kind, title, description) {

    @Volatile private var item: GlanceItem? = null
    protected var worker: Handler? = null
        private set

    final override fun start() {
        worker = GlanceWorker.acquire()
        onStart()
    }

    final override fun stop() {
        onStop()
        GlanceWorker.release(this)
        worker = null
        item = null
    }

    protected abstract fun onStart()

    protected open fun onStop() {}

    override fun content(): GlanceItem? = item

    /** [force]: tell At a Glance even with the same text (a card of remote views that changed). */
    @Synchronized
    protected fun publish(next: GlanceItem?, force: Boolean = false) {
        val now = item
        // TextUtils.equals compares the text without copying it into new strings.
        if (!force && next?.scene == now?.scene && next?.live == now?.live && (next == null) == (now == null) &&
            android.text.TextUtils.equals(next?.title, now?.title) && android.text.TextUtils.equals(next?.subtitle, now?.subtitle)
        ) {
            item = next
            return
        }
        item = next
        host.changed()
    }

    /** Runs [block] on the worker, replacing a pending run of the same block. */
    protected fun runOnWorker(block: Runnable, delay: Long = 0L) {
        val handler = worker ?: return
        handler.removeCallbacks(block, this)
        handler.postDelayed(block, this, delay)
    }

    protected fun clock(wall: Long): String = DateFormat.getTimeFormat(host.context).format(Date(wall))

    protected fun launch(pkg: String): Intent? = host.context.packageManager.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/** A day-based item: rebuilt on start, on an option change, at midnight and after a time or zone change. */
abstract class DailySource(id: String, kind: Kind, title: Int, description: Int) : ItemSource(id, kind, title, description) {

    private val rebuild = Runnable { refresh() }
    private val changed = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh()
    }

    protected abstract fun build(today: LocalDate): GlanceItem?

    override fun onStart() {
        val filter = IntentFilter(Intent.ACTION_TIME_CHANGED).apply { addAction(Intent.ACTION_TIMEZONE_CHANGED) }
        host.context.registerReceiver(changed, filter, Context.RECEIVER_NOT_EXPORTED)
        refresh()
    }

    override fun onStop() {
        runCatching { host.context.unregisterReceiver(changed) }
        host.main.removeCallbacks(rebuild)
    }

    override fun onOptionsChanged() = refresh()

    private fun refresh() {
        publish(build(LocalDate.now()))
        host.main.removeCallbacks(rebuild)
        val now = System.currentTimeMillis()
        host.main.postAtTime(rebuild, SystemClock.uptimeMillis() + GlanceCardTimes.nextMidnight(now, TimeZone.getDefault()) - now + 1_000L)
    }
}

/** "Holiday in 12 days", counting down to a day the person picks; gone once the day has passed. */
class CountdownCard : DailySource("countdown", Kind.CARD, R.string.glance_life_countdown_title, R.string.glance_life_countdown_description) {

    override val options = listOf(
        GlanceOption(LABEL, R.string.glance_option_countdown_label, GlanceOption.Type.TEXT, R.string.glance_option_countdown_label_hint),
        GlanceOption(DAY, R.string.glance_option_countdown_day, GlanceOption.Type.DATE),
        GlanceOption(
            COUNT, R.string.glance_option_countdown_count, GlanceOption.Type.CHOICE, R.string.glance_option_countdown_days,
            listOf(GlanceOption.Choice(WEEKS, R.string.glance_option_countdown_weeks), GlanceOption.Choice(SLEEPS, R.string.glance_option_countdown_sleeps)),
        ),
        GlanceOptions.toggle(DATE, R.string.glance_option_countdown_date),
        GlanceOptions.toggle(YEARLY, R.string.glance_option_countdown_yearly, on = false),
    )

    override fun build(today: LocalDate): GlanceItem? {
        val day = LifeLogic.date(option(DAY))?.let { if (on(YEARLY)) today.plusDays(LifeLogic.daysToBirthday(today, MonthDay.from(it))) else it } ?: return null
        return build(today, day)
    }

    override fun example(): GlanceItem? = LocalDate.now().let { build(it) ?: build(it, it.plusDays(12)) }

    private fun build(today: LocalDate, day: LocalDate): GlanceItem? {
        val days = LifeLogic.daysUntil(today, day)
        if (days < 0) return null
        val label = option(LABEL)?.trim()?.takeIf { it.isNotEmpty() } ?: host.string(R.string.glance_option_countdown_label_hint)
        val title = when (days) {
            0L -> host.string(R.string.glance_life_countdown_today, label)
            1L -> host.string(R.string.glance_life_countdown_tomorrow, label)
            else -> when (option(COUNT)) {
                WEEKS -> host.string(R.string.glance_life_countdown_in, label, weeks(days))
                SLEEPS -> host.resources?.getQuantityString(R.plurals.glance_life_countdown_sleeps, days.toInt(), label, days.toInt())
                else -> host.resources?.getQuantityString(R.plurals.glance_life_countdown_days, days.toInt(), label, days.toInt())
            } ?: return null
        }
        val date = DateFormat.getLongDateFormat(host.context).format(Date(day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()))
        return GlanceItem(
            title = title, subtitle = date.takeIf { on(DATE) }, icon = host.icon(R.drawable.ic_glance_card_calendar),
            scene = GlanceScene(Art.FLIP, glyph = days.toString()),
        )
    }

    /** "3 weeks, 2 days", in the phone's language. */
    private fun weeks(days: Long): String {
        val parts = listOf(Measure(days / 7, MeasureUnit.WEEK), Measure(days % 7, MeasureUnit.DAY)).filter { it.number.toLong() > 0 }
        return MeasureFormat.getInstance(ULocale.getDefault(), MeasureFormat.FormatWidth.WIDE).formatMeasures(*parts.toTypedArray())
    }

    private companion object {
        const val LABEL = "label"
        const val DAY = "day"
        const val COUNT = "count"
        const val WEEKS = "weeks"
        const val SLEEPS = "sleeps"
        const val DATE = "date"
        const val YEARLY = "yearly"
    }
}

/** A short note the person types, shown until they clear it (or Hide after hides it). */
class NoteCard : ItemSource("note", Kind.CARD, R.string.glance_life_note_title, R.string.glance_life_note_description) {

    override val options = listOf(
        GlanceOption(TEXT, R.string.glance_option_note_text, GlanceOption.Type.TEXT, R.string.glance_option_note_text_hint),
        GlanceOption(DETAIL, R.string.glance_option_note_detail, GlanceOption.Type.TEXT),
        GlanceOptions.toggle(HAND, R.string.glance_option_note_hand),
    )

    override fun onStart() = onOptionsChanged()

    override fun onOptionsChanged() = publish(note()?.let(::item))

    override fun example(): GlanceItem? = item(note() ?: host.string(R.string.glance_option_note_text_hint))

    private fun note() = option(TEXT)?.trim()?.takeIf { it.isNotEmpty() }

    private fun item(text: String) = GlanceItem(
        title = text, subtitle = option(DETAIL)?.trim()?.takeIf { it.isNotEmpty() }, icon = host.icon(R.drawable.ic_glance_note),
        scene = GlanceScene(Art.COOKIE, lobes = 6, icon = host.icon(R.drawable.ic_glance_note), hand = on(HAND)),
    )

    private companion object {
        const val TEXT = "text"
        const val DETAIL = "detail"
        const val HAND = "hand"
    }
}

/** Another city's time beside the date ("London 10:42"), driven by `ACTION_TIME_TICK`. */
class WorldClockExtra : ItemSource("world_clock", Kind.EXTRA, R.string.glance_life_world_title, R.string.glance_life_world_description) {

    override val options = listOf(
        GlanceOption(CITY, R.string.glance_option_world_city, GlanceOption.Type.TEXT, R.string.glance_option_world_city_hint),
        GlanceFormats.time(),
        GlanceOptions.toggle(NAMED, R.string.glance_option_world_named),
        GlanceOption(CALLED, R.string.glance_option_world_called, GlanceOption.Type.TEXT, R.string.glance_option_world_called_hint),
    )

    @Volatile private var zone: ZoneId? = null

    private val tick = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh()
    }

    override fun onStart() {
        val filter = IntentFilter(Intent.ACTION_TIME_TICK).apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        host.context.registerReceiver(tick, filter, Context.RECEIVER_NOT_EXPORTED)
        onOptionsChanged()
    }

    override fun onStop() {
        runCatching { host.context.unregisterReceiver(tick) }
    }

    override fun onOptionsChanged() {
        zone = LifeLogic.zone(option(CITY))?.let(ZoneId::of)
        refresh()
    }

    private fun refresh() {
        val z = zone ?: return publish(null)
        publish(item(z, ZonedDateTime.now(z)))
    }

    /** Demo: the city's time when it is the moment's time of day here. */
    override fun preview(moment: GlanceMoment): GlanceItem? =
        zone?.let { z -> item(z, java.time.Instant.ofEpochMilli(moment.millis()).atZone(z)) }

    override fun example(): GlanceItem? = (LifeLogic.zone(option(CITY))?.let(ZoneId::of) ?: ZoneId.of(EXAMPLE_ZONE)).let { item(it, ZonedDateTime.now(it)) }

    private fun item(z: ZoneId, time: ZonedDateTime): GlanceItem {
        val format = if (DateFormat.is24HourFormat(host.context)) "%02d:%02d" else "%d:%02d"
        val hour = if (DateFormat.is24HourFormat(host.context)) time.hour else (time.hour + 11) % 12 + 1
        val said = GlanceFormats.write(option(GlanceFormats.FORMAT), time.toInstant().toEpochMilli(), z.id) ?: String.format(format, hour, time.minute)
        val name = option(CALLED)?.trim()?.takeIf { it.isNotEmpty() } ?: LifeLogic.city(z.id)
        return GlanceItem(
            title = if (on(NAMED)) "$name $said" else said,
            icon = host.icon(R.drawable.ic_glance_world),
        )
    }

    private companion object {
        const val CITY = "city"
        const val EXAMPLE_ZONE = "Europe/London"
        const val NAMED = "named"
        const val CALLED = "called"
    }
}

/**
 * "Directions to Work": a tap opens directions to a place the person types, in whichever maps app
 * answers a Google Maps directions link, which shows the live travel time. Pair it with When to show
 * (a custom time) for a commute. Nothing is looked up here: the place goes only to the maps app.
 */
class CommuteCard : ItemSource("commute", Kind.CARD, R.string.glance_life_commute_title, R.string.glance_life_commute_description) {

    override val options = listOf(
        GlanceOption(PLACE, R.string.glance_option_commute_place, GlanceOption.Type.TEXT, R.string.glance_option_commute_place_hint),
        GlanceOption(LABEL, R.string.glance_option_commute_label, GlanceOption.Type.TEXT, R.string.glance_option_commute_label_hint),
        GlanceOption(
            MODE, R.string.glance_option_commute_mode, GlanceOption.Type.CHOICE, R.string.glance_option_commute_driving,
            listOf(
                GlanceOption.Choice("transit", R.string.glance_option_commute_transit),
                GlanceOption.Choice("walking", R.string.glance_option_commute_walking),
                GlanceOption.Choice("bicycling", R.string.glance_option_commute_bicycling),
            ),
        ),
        GlanceOptions.toggle(ADDRESS, R.string.glance_option_commute_address),
    )

    override fun onStart() = onOptionsChanged()

    override fun onOptionsChanged() = publish(place()?.let(::item))

    override fun example(): GlanceItem? = item(place() ?: host.string(R.string.studio_sample_office))

    private fun place() = option(PLACE)?.trim()?.takeIf { it.isNotEmpty() }

    private fun item(place: String): GlanceItem {
        val label = option(LABEL)?.trim()?.takeIf { it.isNotEmpty() }
        val mode = option(MODE) ?: "driving"
        val uri = Uri.parse("https://www.google.com/maps/dir/").buildUpon()
            .appendQueryParameter("api", "1")
            .appendQueryParameter("destination", place)
            .appendQueryParameter("travelmode", mode)
            .build()
        return GlanceItem(
            title = host.string(R.string.glance_life_commute_to, label ?: place),
            subtitle = if (label != null && on(ADDRESS)) place else host.string(R.string.glance_life_commute_tap),
            scene = GlanceScene(Art.COOKIE, lobes = 8),
            icon = host.icon(R.drawable.ic_glance_directions),
            tapIntent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private companion object {
        const val PLACE = "place"
        const val LABEL = "label"
        const val MODE = "mode"
        const val ADDRESS = "address"
    }
}

/**
 * "New: Threads", for a while after an app is installed; a tap opens it. Read on the shared worker
 * (`getInstalledPackages` is a large Binder call) on start and on each package change, and again
 * when the newest one's time is up.
 */
class NewAppCard : ItemSource("new_app", Kind.CARD, R.string.glance_life_new_app_title, R.string.glance_life_new_app_description) {

    override val options = listOf(
        GlanceOption(
            HOURS, R.string.glance_option_new_app_hours, GlanceOption.Type.CHOICE, R.string.glance_option_new_app_24,
            listOf(GlanceOption.Choice("6", R.string.glance_option_new_app_6), GlanceOption.Choice("72", R.string.glance_option_new_app_72)),
            R.plurals.glance_unit_hours, number = 24,
        ),
        GlanceOptions.toggle(WHEN, R.string.glance_option_new_app_when),
    )

    override val showsFor: Boolean get() = true

    @Volatile private var hours = DEFAULT_HOURS
    private val read = Runnable { scan() }
    private val packages = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = runOnWorker(read)
    }

    override fun onStart() {
        hours = GlanceOptions.number(option(HOURS), DEFAULT_HOURS)
        val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        host.context.registerReceiver(packages, filter, Context.RECEIVER_NOT_EXPORTED)
        runOnWorker(read)
    }

    override fun onStop() {
        runCatching { host.context.unregisterReceiver(packages) }
    }

    override fun onOptionsChanged() {
        hours = GlanceOptions.number(option(HOURS), DEFAULT_HOURS)
        runOnWorker(read)
    }

    /** Worker thread. */
    private fun scan() {
        val pm = host.context.packageManager
        val now = System.currentTimeMillis()
        val since = now - hours * HOUR
        val own = host.context.packageName
        val newest = runCatching { pm.getInstalledPackages(0) }.getOrElse { host.logger.warn("Installed apps could not be listed", it); return }
            .filter { it.firstInstallTime >= since && it.firstInstallTime == it.lastUpdateTime && it.packageName != own }
            .sortedByDescending { it.firstInstallTime }
            .firstOrNull { pm.getLaunchIntentForPackage(it.packageName) != null }
        if (newest == null) return publish(null)
        publish(item(newest))
        runOnWorker(read, newest.firstInstallTime + hours * HOUR - now + 1_000L)
    }

    /** This module's own app, as if just installed. */
    override fun example(): GlanceItem? = item(host.context.packageManager.getPackageInfo(host.modulePackage, 0))

    private fun item(newest: android.content.pm.PackageInfo): GlanceItem {
        val pm = host.context.packageManager
        val info = newest.applicationInfo
        return GlanceItem(
                title = host.string(R.string.glance_life_new_app_name, info?.loadLabel(pm) ?: newest.packageName),
                subtitle = if (!on(WHEN)) null else host.string(
                    R.string.glance_life_new_app_when,
                    if (android.text.format.DateUtils.isToday(newest.firstInstallTime)) clock(newest.firstInstallTime)
                    else DateFormat.getMediumDateFormat(host.context).format(Date(newest.firstInstallTime)),
                ),
                icon = info?.icon?.takeIf { it != 0 }?.let { Icon.createWithResource(newest.packageName, it) },
                tintIcon = false,
                scene = GlanceScene(Art.COOKIE, lobes = 12, coloured = true),
                tapIntent = launch(newest.packageName),
            )
    }

    private companion object {
        const val HOURS = "hours"
        const val WHEN = "when"
        const val DEFAULT_HOURS = 24
        const val HOUR = 3_600_000L
    }
}

/**
 * "Instagram: 1h 10m today" once an app the person picked passes the time they set. Today's time is
 * added up from `UsageStatsManager` events as the screen-time card does ([WellbeingTally]), on the
 * shared worker: on screen on, on unlock and every [REFRESH_MILLIS] while the screen is on.
 */
class AppTimeCard : ItemSource("app_time", Kind.CARD, R.string.glance_life_app_time_title, R.string.glance_life_app_time_description) {

    override val permission: String = Manifest.permission.PACKAGE_USAGE_STATS

    override val options = listOf(
        GlanceOption(APPS, R.string.glance_option_app_time_apps, GlanceOption.Type.APPS, R.string.glance_option_app_time_apps_none),
        GlanceOption(
            LIMIT, R.string.glance_option_app_time_limit, GlanceOption.Type.CHOICE, R.string.glance_option_app_time_60,
            listOf(GlanceOption.Choice("30", R.string.glance_option_app_time_30), GlanceOption.Choice("120", R.string.glance_option_app_time_120)),
            R.plurals.glance_unit_minutes, number = 60,
        ),
        GlanceOptions.toggle(OVER, R.string.glance_option_app_time_over),
    )

    @Volatile private var apps: Set<String> = emptySet()
    @Volatile private var limit = DEFAULT_LIMIT
    private var screenOn = false

    private val read = Runnable {
        scan()
        if (screenOn) runOnWorker(tick, REFRESH_MILLIS)
    }
    private val tick: Runnable = Runnable { if (screenOn) read.run() }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val on = intent.action != Intent.ACTION_SCREEN_OFF
            worker?.post {
                screenOn = on
                if (on) runOnWorker(read) else worker?.removeCallbacks(tick, this@AppTimeCard)
            }
        }
    }

    override fun onStart() {
        readOptions()
        val filter = IntentFilter(Intent.ACTION_SCREEN_ON).apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        host.context.registerReceiver(screen, filter, Context.RECEIVER_NOT_EXPORTED)
        worker?.post {
            screenOn = host.context.getSystemService(PowerManager::class.java)?.isInteractive == true
            runOnWorker(read)
        }
    }

    override fun onStop() {
        runCatching { host.context.unregisterReceiver(screen) }
    }

    override fun onOptionsChanged() {
        readOptions()
        runOnWorker(read)
    }

    private fun readOptions() {
        apps = NotificationPick.apps(option(APPS))
        limit = GlanceOptions.number(option(LIMIT), DEFAULT_LIMIT)
    }

    /** Worker thread. */
    private fun scan() {
        val watched = apps
        if (watched.isEmpty()) return publish(null)
        val now = System.currentTimeMillis()
        val tally = WellbeingTally(UsageEvents.Event.ACTIVITY_RESUMED, UsageEvents.Event.ACTIVITY_PAUSED) { it !in watched }
        runCatching {
            val events = host.context.getSystemService(UsageStatsManager::class.java).queryEvents(GlanceCardTimes.startOfDay(now, TimeZone.getDefault()), now)
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                tally.add(event.eventType, event.packageName, event.timeStamp)
            }
        }.onFailure { host.logger.warn("App time could not be read", it) }
        tally.finish(now)
        val top = tally.top(1).firstOrNull() ?: return publish(null)
        val millis = tally.millisOf(top)
        if (millis < limit * 60_000L) return publish(null)
        publish(item(label(top) ?: top, millis, limit).copy(tapIntent = launch(top)))
    }

    private fun label(pkg: String): CharSequence? = host.context.packageManager.let { pm -> runCatching { pm.getApplicationInfo(pkg, 0).loadLabel(pm) }.getOrNull() }

    override fun example(): GlanceItem? {
        val limit = GlanceOptions.number(option(LIMIT), DEFAULT_LIMIT)
        return item(NotificationPick.apps(option(APPS)).firstOrNull()?.let(::label) ?: host.string(R.string.studio_sample_videos), (limit + 12) * 60_000L, limit)
    }

    private fun item(label: CharSequence, millis: Long, limit: Int): GlanceItem {
        val h = WellbeingTally.hours(millis)
        val m = WellbeingTally.minutes(millis)
        val time = if (h > 0) host.string(R.string.glance_more_wellbeing_hm, h, m) else host.string(R.string.glance_more_wellbeing_m, m)
        return GlanceItem(
            title = host.string(R.string.glance_life_app_time_used, label, time),
            subtitle = if (on(OVER)) host.resources?.getQuantityString(R.plurals.glance_life_app_time_over, limit, limit) else null,
            scene = GlanceScene(Art.SAND, progress = 1f),
            icon = host.icon(R.drawable.ic_glance_hourglass),
        )
    }

    private companion object {
        const val APPS = "apps"
        const val LIMIT = "limit"
        const val OVER = "over"
        const val DEFAULT_LIMIT = 60
        const val REFRESH_MILLIS = 5 * 60_000L
    }
}
