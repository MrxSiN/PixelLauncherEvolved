package my.github.MrxSiN.pixellauncherevolved.feature.glance.content

import android.content.Context
import android.icu.text.DisplayContext
import android.icu.text.SimpleDateFormat
import android.icu.util.TimeZone
import java.util.Date
import java.util.Locale
import my.github.MrxSiN.pixellauncherevolved.R

/** How the person wants dates and times written ([GlanceOption.Type.PATTERN]). */
internal object GlanceFormats {

    const val FORMAT = "format"

    fun time(name: String = FORMAT) = GlanceOption(
        name, R.string.glance_option_time_format, GlanceOption.Type.PATTERN, R.string.glance_option_format_phone,
        listOf("HH:mm", "h:mm a", "h:mm", "HH.mm", "H'h'mm").map { GlanceOption.Choice(it) },
    )

    fun date() = GlanceOption(
        FORMAT, R.string.glance_option_date_format, GlanceOption.Type.PATTERN, R.string.glance_option_format_phone,
        listOf("EEEE, d MMMM", "EEE d MMM", "d MMMM yyyy", "dd/MM/yyyy", "MM/dd/yyyy", "yyyy-MM-dd").map { GlanceOption.Choice(it) },
    )

    /** [at] written as [pattern], in the phone's language; null when that is not a pattern, or writes nothing. */
    fun write(pattern: String?, at: Long, zone: String? = null): String? {
        if (pattern.isNullOrBlank() || pattern.length > MAX_LENGTH) return null
        return runCatching {
            SimpleDateFormat(pattern, Locale.getDefault()).apply {
                setContext(DisplayContext.CAPITALIZATION_FOR_BEGINNING_OF_SENTENCE)
                if (zone != null) timeZone = TimeZone.getTimeZone(zone)
            }.format(Date(at))
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /** [at]'s time of day as [pattern], or as the phone writes it. */
    fun clock(context: Context, pattern: String?, at: Long): String =
        write(pattern, at) ?: android.text.format.DateFormat.getTimeFormat(context).format(Date(at))

    private const val MAX_LENGTH = 40
}
