package my.github.MrxSiN.pixellauncherevolved.feature.backup

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Base64
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater

import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceChoices
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceRule
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.GlanceWhen

/** Whether an At a Glance option, by source id and name, is a plain choice that may travel in a preset. */
typealias Shareable = (sourceId: String, option: String) -> Boolean

/**
 * A named set of some [sections] of the settings, to switch back to or to share.
 *
 * [values] holds the chosen sections and defaults everywhere else; only the chosen ones are ever
 * written or applied. It never carries a Mode id, or anything typed or picked on one phone that
 * means nothing, or says too much, on another: At a Glance texts, dates, apps and widgets.
 */
data class Preset(
    val name: String,
    val note: String,
    val sections: Set<BackupSection>,
    val values: SettingsSnapshot,
) {

    /**
     * The settings to merge [sections] from, over [current]: what a preset never carries (each
     * Mode's drawer, At a Glance's personal options) stays as [current] has it.
     */
    fun over(current: SettingsSnapshot, shareable: Shareable): SettingsSnapshot {
        val own = current.glance.options.only { id, option -> !shareable(id, option) }
        val theirs = values.glance.options.only(shareable)
        val options = (own.keys + theirs.keys).associateWith { own[it].orEmpty() + theirs[it].orEmpty() }
        return values.copy(
            drawerOrganization = values.drawerOrganization.copy(modes = current.drawerOrganization.modes),
            glance = values.glance.copy(options = options),
        )
    }

    companion object {
        const val MAX_NAME = 40
        const val MAX_NOTE = 140

        /** A preset of [sections] as [current] has them. */
        fun of(
            current: SettingsSnapshot,
            name: String,
            note: String,
            sections: Set<BackupSection>,
            shareable: Shareable,
        ): Preset {
            val chosen = BackupSection.merge(SettingsSnapshot.DEFAULTS, current, sections)
            return Preset(
                clean(name, MAX_NAME),
                clean(note, MAX_NOTE),
                sections,
                chosen.copy(
                    drawerOrganization = chosen.drawerOrganization.copy(modes = emptyMap()),
                    glance = GlanceChoices(chosen.glance.on, chosen.glance.whens.portable(), chosen.glance.order, chosen.glance.options.only(shareable)),
                ),
            )
        }

        /** Typed text as it is kept: control characters to spaces, trimmed, at most [max] code points. */
        fun clean(text: CharSequence, max: Int): String {
            val cleaned = buildString(text.length) { for (c in text) append(if (Character.isISOControl(c)) ' ' else c) }.trim()
            return if (cleaned.codePointCount(0, cleaned.length) <= max) cleaned
            else cleaned.substring(0, cleaned.offsetByCodePoints(0, max)).trimEnd()
        }

        /** "When to show" without Modes and places, which are this phone's own, as a widget stack's rule is. */
        private fun Map<String, String>.portable(): Map<String, String> = mapNotNull { (id, stored) ->
            val rule = GlanceRule.parse(stored)
            val kept = if (rule.modes.isEmpty() && rule.places.isEmpty()) stored
            else GlanceRule(rule.values.filterNot(GlanceWhen::isScoped), rule.all).format()
            kept?.let { id to it }
        }.toMap()

        private fun Map<String, Map<String, String>>.only(keep: Shareable): Map<String, Map<String, String>> =
            mapValues { (id, named) -> named.filterKeys { keep(id, it) } }.filterValues { it.isNotEmpty() }
    }
}

/**
 * A preset as text that survives a chat message: `PLE1:` then base64url of the deflated file.
 *
 * What comes back in is untrusted, so both the code and what it inflates to are capped.
 */
object PresetCode {

    const val PREFIX = "PLE1:"

    /** Longest code read; a preset naming every app of a full phone is far below it. */
    const val MAX_CHARS = 256 * 1024

    /** Largest file, message or inflated code taken in. */
    const val MAX_BYTES = 1024 * 1024

    private val MARK = Regex("PLE(\\d{1,4}):")

    fun isIn(text: String): Boolean = MARK.containsMatchIn(text)

    fun encode(file: String): String {
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        val out = ByteArrayOutputStream()
        try {
            deflater.setInput(file.toByteArray())
            deflater.finish()
            val buffer = ByteArray(BUFFER)
            while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
        } finally {
            deflater.end()
        }
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray())
    }

    /**
     * The file inside the first code in [message]. Line breaks in the code are passed over, and words
     * after it do no harm: the compressed stream says where it ends.
     *
     * @throws BackupException when there is no code, it is broken or too big, or a newer kind.
     */
    fun decode(message: String): String {
        if (message.length > MAX_BYTES) refuse()
        val found = MARK.find(message) ?: refuse()
        if (found.groupValues[1] != "1") throw BackupException(BackupException.Reason.NEWER_VERSION)

        val code = StringBuilder()
        var at = found.range.last + 1
        while (at < message.length && code.length < MAX_CHARS) {
            val c = message[at++]
            if (c.isWhitespace()) continue
            if (!(c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '-' || c == '_')) break
            code.append(c)
        }
        // A lone character past a group of four decodes to nothing and is refused by the decoder.
        if (code.length % 4 == 1) code.setLength(code.length - 1)
        val bytes = try {
            Base64.getUrlDecoder().decode(code.toString())
        } catch (error: IllegalArgumentException) {
            refuse(error)
        }
        return inflate(bytes)
    }

    private fun inflate(bytes: ByteArray): String {
        val inflater = Inflater()
        val out = ByteArrayOutputStream()
        try {
            inflater.setInput(bytes)
            val buffer = ByteArray(BUFFER)
            while (!inflater.finished()) {
                val read = inflater.inflate(buffer)
                // Nothing more to give and not finished: the code was cut short.
                if (read == 0 || out.size() + read > MAX_BYTES) refuse()
                out.write(buffer, 0, read)
            }
        } catch (error: DataFormatException) {
            refuse(error)
        } finally {
            inflater.end()
        }
        return out.toString("UTF-8")
    }

    private fun refuse(cause: Throwable? = null): Nothing =
        throw BackupException(BackupException.Reason.NOT_A_BACKUP, cause)

    private const val BUFFER = 8 * 1024
}

/** Reads whatever a person hands over: a backup file, a preset file, or a message with a preset code. */
object BackupInput {

    /** @throws BackupException when [text] is none of them. */
    fun parse(text: String): BackupFile {
        if (text.trimStart().startsWith("{") || !PresetCode.isIn(text)) return SettingsBackupFormat.open(text)
        return SettingsBackupFormat.open(PresetCode.decode(text)).also {
            if (it.preset == null) throw BackupException(BackupException.Reason.NOT_A_BACKUP)
        }
    }

    /** [stream] as text, refused once it is past [PresetCode.MAX_BYTES]. */
    fun read(stream: InputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            if (out.size() + read > PresetCode.MAX_BYTES) throw BackupException(BackupException.Reason.NOT_A_BACKUP)
            out.write(buffer, 0, read)
        }
        return out.toString("UTF-8")
    }
}
