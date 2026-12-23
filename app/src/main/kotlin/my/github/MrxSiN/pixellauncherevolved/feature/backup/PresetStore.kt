package my.github.MrxSiN.pixellauncherevolved.feature.backup

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The presets a person keeps: one file each in [directory], newest first. A file that cannot be
 * read is passed over, never deleted. Every call reads or writes the disk, so none is made from the
 * main thread.
 */
class PresetStore(private val directory: File) {

    class Kept(val id: String, val preset: Preset)

    fun list(): List<Kept> = directory.listFiles().orEmpty()
        .filter { it.name.endsWith(SUFFIX) }
        .sortedByDescending { it.name }
        .mapNotNull { file ->
            runCatching {
                file.inputStream().use { SettingsBackupFormat.open(BackupInput.read(it)).preset }
                    ?.let { Kept(file.name.removeSuffix(SUFFIX), it) }
            }.getOrNull()
        }
        .take(MAX)

    /** Keeps [preset]; false when there are [MAX] already or it could not be written. */
    fun add(preset: Preset, now: Long = System.currentTimeMillis()): Boolean {
        if (list().size >= MAX) return false
        // Zero padded so names sort by time; counted up when two land in one millisecond.
        var stamp = now
        while (file(id(stamp)).exists()) stamp++
        return put(id(stamp), preset)
    }

    /** Writes [preset] under [id]: a new name for one, or one brought back after a delete. */
    fun put(id: String, preset: Preset): Boolean = writeWhole(file(id), SettingsBackupFormat.writePreset(preset))

    fun delete(id: String): Boolean = file(id).delete()

    private fun id(stamp: Long) = "%015d".format(java.util.Locale.ROOT, stamp)

    private fun file(id: String) = File(directory, id + SUFFIX)

    companion object {
        const val MAX = 50
        private const val SUFFIX = ".json"
    }
}

/** The setup from just before the last restore, preset or reset, as a full backup in [file]. */
class UndoFile(private val file: File) {

    val exists: Boolean get() = file.isFile

    fun save(snapshot: SettingsSnapshot): Boolean = writeWhole(file, SettingsBackupFormat.write(snapshot))

    /** Null when there is none, or it cannot be read. */
    fun read(): SettingsSnapshot? = runCatching {
        file.inputStream().use { SettingsBackupFormat.read(BackupInput.read(it)) }
    }.getOrNull()

    fun clear() {
        file.delete()
    }
}

/** Writes [text] beside [file] and moves it over, so a file is never left half written. */
private fun writeWhole(file: File, text: String): Boolean = runCatching {
    file.parentFile?.mkdirs()
    val partial = File(file.path + ".part")
    partial.writeText(text)
    Files.move(partial.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}.isSuccess
