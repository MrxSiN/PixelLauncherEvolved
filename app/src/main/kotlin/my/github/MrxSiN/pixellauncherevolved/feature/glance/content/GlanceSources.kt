package my.github.MrxSiN.pixellauncherevolved.feature.glance.content

import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.AirCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.AutomationCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.DeliveryCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.DevicesCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.FocusCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.MoonCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.RatesCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.SmartHomeCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.StepsCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.TimeLeftCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.TodoCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.TravelCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene.WaterCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.AlarmExtra
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.TorchCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.cards.CalendarCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.cards.ClockCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.cards.DateCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.cards.GreetingCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.extras.BatteryExtra
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.extras.CalendarNextExtra
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.extras.DateExtra
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.extras.TimeExtra
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.AmbientMusicCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.AppTimeCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.BirthdayCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.CommuteCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.CountdownCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.HeadphoneBatteryExtra
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.LiveActivityCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.MusicExtra
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.NewAppCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.NoteCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.NowPlayingCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.ResumeCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.SunExtra
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.WeatherCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.WorldClockExtra
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.more.NotificationCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.more.WellbeingCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.more.WellbeingTimeExtra
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.more.WidgetCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system.ChargingCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system.ChargingExtra
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system.ConnectivityCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system.StorageExtra
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system.ThermalCard

/**
 * Every At a Glance source there is, in the order they show.
 *
 * A source is made when it is first asked for: the launcher starts with the few that are switched on,
 * and only settings need them all. Each is made once, so settings and the home screen share it.
 */
object GlanceSources {

    const val KEY_PREFIX = "glance_source_"

    /** [id] is the source's own [GlanceSource.id], known without making it. */
    internal class Entry(val id: String, make: () -> GlanceSource) {
        val key = KEY_PREFIX + id
        val source: GlanceSource by lazy(make)
    }

    internal val entries = listOf(
        Entry("torch") { TorchCard() },
        Entry("alarm") { AlarmExtra() },
        Entry("calendar") { CalendarCard() },
        Entry("date") { DateCard() },
        Entry("clock") { ClockCard() },
        Entry("greeting") { GreetingCard() },
        Entry("battery") { BatteryExtra() },
        Entry("date_short") { DateExtra() },
        Entry("time") { TimeExtra() },
        Entry("calendar_next") { CalendarNextExtra() },
        Entry("wellbeing") { WellbeingCard() },
        Entry("wellbeing_time") { WellbeingTimeExtra() },
        Entry("notifications") { NotificationCard() },
        Entry("widget") { WidgetCard() },
        Entry("charging") { ChargingCard() },
        Entry("charging_speed") { ChargingExtra() },
        Entry("heat") { ThermalCard() },
        Entry("storage") { StorageExtra() },
        Entry("connectivity") { ConnectivityCard() },
        Entry("now_playing") { NowPlayingCard() },
        Entry("resume") { ResumeCard() },
        Entry("ambient_music") { AmbientMusicCard() },
        Entry("live") { LiveActivityCard() },
        Entry("weather") { WeatherCard() },
        Entry("birthdays") { BirthdayCard() },
        Entry("countdown") { CountdownCard() },
        Entry("commute") { CommuteCard() },
        Entry("new_app") { NewAppCard() },
        Entry("app_time") { AppTimeCard() },
        Entry("note") { NoteCard() },
        Entry("music") { MusicExtra() },
        Entry("sun") { SunExtra() },
        Entry("world_clock") { WorldClockExtra() },
        Entry("headphone_battery") { HeadphoneBatteryExtra() },
        Entry("smart_home") { SmartHomeCard() },
        Entry("steps") { StepsCard() },
        Entry("travel") { TravelCard() },
        Entry("delivery") { DeliveryCard() },
        Entry("todo") { TodoCard() },
        Entry("devices") { DevicesCard() },
        Entry("rates") { RatesCard() },
        Entry("automation") { AutomationCard() },
        Entry("focus") { FocusCard() },
        Entry("water") { WaterCard() },
        Entry("air") { AirCard() },
        Entry("moon") { MoonCard() },
        Entry("time_left") { TimeLeftCard() },
    )

    val all: List<GlanceSource> by lazy { entries.map { it.source } }

    /** The stored switch for [source]; absent reads off. */
    fun key(source: GlanceSource): String = KEY_PREFIX + source.id
}
