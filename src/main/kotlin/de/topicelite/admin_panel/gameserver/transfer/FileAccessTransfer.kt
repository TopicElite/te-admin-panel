package de.topicelite.admin_panel.gameserver.transfer

import de.topicelite.admin_panel.gameserver.files.FileAccess
import de.topicelite.admin_panel.gameserver.files.FileMissingException
import de.topicelite.admin_panel.gameserver.files.FileType
import de.topicelite.admin_panel.gameserver.files.RelativePath
import de.topicelite.admin_panel.i18n.UiMessage
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale

/**
 * Without rsync: the tree is read from [source] and written to [target] entry by entry, only through
 * [FileAccess]. Works between any two folders the panel reaches, on Windows as well. Same result as
 * `rsync -a` without `--delete`: files only the target has stay, every file of the source is written anew
 * (no quick check by size and time), a symlink stays a symlink, an entry of another type on the target is
 * replaced. Special files (devices, sockets) are skipped, as rsync does without root.
 */
class FileAccessTransfer(
    private val source: FileAccess,
    private val target: FileAccess,
) : TransferStrategy {

    private data class Entry(val path: String, val type: FileType, val size: Long)

    override fun copyTree(path: String, progress: TransferProgress) {
        val relative = RelativePath.parse(path)
        if (relative.isRoot) throw TransferFailedException("The root folder itself cannot be copied")
        val top = entryOf(relative)
            ?: throw TransferFailedException("Missing on the source: $path", UiMessage("files.error.missing", path))
        val entries = mutableListOf<Entry>()
        collect(top, entries)
        val meter = Meter(entries.filter { it.type == FileType.FILE }.sumOf { it.size }, progress)
        target.createFolders(relative.parent.toString())
        val onTarget = TargetTypes(target)
        try {
            entries.forEach { copy(it, onTarget, meter, progress) }
        } catch (e: IOException) {
            throw TransferFailedException("Copy failed: ${e.message}", UiMessage("files.error.copy-failed", path, e.message.orEmpty()))
        }
        meter.finish()
    }

    private fun entryOf(path: RelativePath): Entry? {
        val siblings = try {
            source.list(path.parent.toString())
        } catch (_: FileMissingException) {
            return null
        }
        return siblings.firstOrNull { it.name == path.name }?.let { Entry(path.toString(), it.type, it.size) }
    }

    /** Depth first, each folder before what it holds; a symlink to a folder is not followed. */
    private fun collect(entry: Entry, into: MutableList<Entry>) {
        into += entry
        if (entry.type != FileType.DIRECTORY) return
        source.list(entry.path).sortedBy { it.name }.forEach { child ->
            collect(Entry("${entry.path}/${child.name}", child.type, child.size), into)
        }
    }

    private fun copy(entry: Entry, onTarget: TargetTypes, meter: Meter, progress: TransferProgress) {
        val existing = onTarget.typeOf(entry.path)
        when (entry.type) {
            FileType.DIRECTORY -> {
                if (existing != null && existing != FileType.DIRECTORY) target.delete(entry.path)
                if (existing != FileType.DIRECTORY) target.createFolders(entry.path)
            }
            FileType.FILE -> {
                if (existing != null && existing != FileType.FILE) target.delete(entry.path)
                source.openRead(entry.path).use { input -> target.writeFrom(entry.path, Counted(input, meter)) }
                progress.line(entry.path)
            }
            FileType.SYMLINK -> {
                if (existing != null) target.delete(entry.path)
                target.createSymlink(entry.path, source.readSymlink(entry.path))
                progress.line(entry.path)
            }
            FileType.OTHER -> progress.line("skipping non-regular file \"${entry.path}\"")
        }
    }

    /** Types of the entries the target has, one listing per folder, taken when the folder is first asked about. */
    private class TargetTypes(private val target: FileAccess) {
        private val folders = mutableMapOf<String, Map<String, FileType>>()

        fun typeOf(path: String): FileType? {
            val relative = RelativePath.parse(path)
            val folder = relative.parent.toString()
            val types = folders.getOrPut(folder) {
                try {
                    target.list(folder).associate { it.name to it.type }
                } catch (_: FileMissingException) {
                    emptyMap()
                }
            }
            return types[relative.name]
        }
    }

    /** Percent of all bytes and the speed since the start, reported only when the percentage changes. */
    private class Meter(private val total: Long, private val progress: TransferProgress) {
        private val started = System.nanoTime()
        private var done = 0L
        private var last = -1

        fun add(bytes: Int) {
            done += bytes
            report(if (total == 0L) 0 else (done * FULL / total).toInt().coerceIn(0, FULL))
        }

        fun finish() = report(FULL)

        private fun report(percent: Int) {
            if (percent == last) return
            last = percent
            progress.percent(percent, speed())
        }

        private fun speed(): String {
            val seconds = (System.nanoTime() - started) / NANOS_PER_SECOND
            val perSecond = if (seconds <= 0.0) 0.0 else done / seconds
            return when {
                perSecond >= MEGA -> String.format(Locale.ROOT, "%.2fMB/s", perSecond / MEGA)
                perSecond >= KILO -> String.format(Locale.ROOT, "%.2fkB/s", perSecond / KILO)
                else -> String.format(Locale.ROOT, "%.0fB/s", perSecond)
            }
        }
    }

    /** Counts what is read for the [Meter]. */
    private class Counted(input: InputStream, private val meter: Meter) : FilterInputStream(input) {
        override fun read(): Int = super.read().also { if (it >= 0) meter.add(1) }

        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) meter.add(it) }
    }

    private companion object {
        const val FULL = 100
        const val NANOS_PER_SECOND = 1_000_000_000.0
        const val KILO = 1_000.0
        const val MEGA = 1_000_000.0
    }
}
