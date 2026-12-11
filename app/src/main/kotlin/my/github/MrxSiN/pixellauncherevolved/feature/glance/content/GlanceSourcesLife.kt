package my.github.MrxSiN.pixellauncherevolved.feature.glance.content

import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.AmbientMusicCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.AppTimeCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.BirthdayCard
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.ClipboardCard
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

/** Group E: music, what is going on, the day ahead and the people and places around it. Every one is off until switched on. */
object GlanceSourcesLife {
    val all: List<GlanceSource> = listOf(
        NowPlayingCard(), ResumeCard(), AmbientMusicCard(), LiveActivityCard(), WeatherCard(), BirthdayCard(), CountdownCard(),
        CommuteCard(), NewAppCard(), AppTimeCard(), NoteCard(), ClipboardCard(),
        MusicExtra(), SunExtra(), WorldClockExtra(), HeadphoneBatteryExtra(),
    )
}
