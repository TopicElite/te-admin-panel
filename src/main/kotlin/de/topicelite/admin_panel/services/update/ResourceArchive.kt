package de.topicelite.admin_panel.services.update

import de.topicelite.admin_panel.gameserver.files.RelativePath
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.deploy.DeployPaths
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipFile

/** One file of a resource archive, [path] relative to the resource folder, with its SHA-256. */
data class ArchiveFile(val path: String, val size: Long, val sha256: String)

/**
 * A release archive of one resource, checked before anything of it is written: exactly one top folder named like the
 * resource, every path relative and without `..`, only plain files and folders (no links, no devices), names through
 * the deploy deny list, the unpacked size below a limit (counted while reading, not taken from the headers).
 * [files] are relative to the resource folder; [open] reads one of them.
 */
class ResourceArchive private constructor(private val zip: Path, val resource: String, val files: Map<String, ArchiveFile>) {

    fun open(path: String): InputStream {
        val file = ZipFile(zip.toFile())
        val entry = file.getEntry("$resource/$path") ?: run {
            file.close()
            throw IllegalArgumentException("$path is not in the archive")
        }
        val stream = file.getInputStream(entry)
        return object : InputStream() {
            override fun read(): Int = stream.read()
            override fun read(b: ByteArray, off: Int, len: Int): Int = stream.read(b, off, len)
            override fun close() {
                stream.close()
                file.close()
            }
        }
    }

    fun bytes(path: String, maxBytes: Int = MANIFEST_MAX_BYTES): ByteArray = open(path).use { it.readNBytes(maxBytes) }

    /** The manifest as text, empty without one. */
    val manifest: String get() = if (MANIFEST in files) bytes(MANIFEST).toString(Charsets.UTF_8) else ""

    companion object {
        const val MANIFEST = "fxmanifest.lua"
        private const val MANIFEST_MAX_BYTES = 1024 * 1024
        private const val MAX_ENTRIES = 20_000

        private const val S_IFMT = 0xF000
        private const val S_IFREG = 0x8000
        private const val S_IFDIR = 0x4000
        private const val UNIX = 3

        /** Reads and checks [zip]; [UpdateException] for the first problem. */
        fun read(zip: Path, resource: String, maxUnpackedBytes: Long): ResourceArchive {
            fun refuse(reason: String, detail: String): Nothing =
                throw UpdateException("Archive of $resource refused: $reason ($detail)", UiMessage("updates.error.archive", resource, detail))

            UnixModes.of(zip).forEach { (name, mode) ->
                val type = mode and S_IFMT
                if (type != 0 && type != S_IFREG && type != S_IFDIR) refuse("not a plain file", name)
            }
            val files = LinkedHashMap<String, ArchiveFile>()
            var total = 0L
            ZipFile(zip.toFile()).use { file ->
                val entries = file.entries().toList()
                if (entries.size > MAX_ENTRIES) refuse("too many entries", entries.size.toString())
                for (entry in entries) {
                    val name = entry.name
                    if (name.startsWith("/") || name.contains('\\') || DeployPaths.problemMessage(name) != null) refuse("bad name", name)
                    val relative = runCatching { RelativePath.parse(name) }.getOrElse { refuse("bad name", name) }
                    if (relative.segments.first() != resource) refuse("not below $resource/", name)
                    val inner = relative.segments.drop(1).joinToString("/")
                    if (entry.isDirectory || inner.isEmpty()) continue
                    val digest = MessageDigest.getInstance("SHA-256")
                    var size = 0L
                    file.getInputStream(entry).use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            size += read
                            total += read
                            if (total > maxUnpackedBytes) refuse("larger than the limit unpacked", "${maxUnpackedBytes / (1024 * 1024)} MB")
                            digest.update(buffer, 0, read)
                        }
                    }
                    if (files.putIfAbsent(inner, ArchiveFile(inner, size, digest.digest().joinToString("") { "%02x".format(it) })) != null) {
                        refuse("duplicate entry", name)
                    }
                }
            }
            if (MANIFEST !in files) refuse("no $MANIFEST", resource)
            return ResourceArchive(zip, resource, files)
        }
    }

    /**
     * The Unix file type of each entry from the central directory, which `java.util.zip` does not expose: high half of
     * the external attributes when the entry was made on Unix (version made by, upper byte 3). Zip64 archives are refused,
     * no release archive needs one.
     */
    private object UnixModes {
        private const val EOCD = 0x06054b50
        private const val CENTRAL = 0x02014b50
        private const val EOCD_MIN = 22
        private const val MAX_COMMENT = 0xFFFF

        fun of(zip: Path): List<Pair<String, Int>> = RandomAccessFile(zip.toFile(), "r").use { file ->
            val length = file.length()
            val tail = minOf(length, (EOCD_MIN + MAX_COMMENT).toLong()).toInt()
            val buffer = ByteArray(tail)
            file.seek(length - tail)
            file.readFully(buffer)
            val end = ByteBuffer.wrap(buffer).order(ByteOrder.LITTLE_ENDIAN)
            val at = (tail - EOCD_MIN downTo 0).firstOrNull { end.getInt(it) == EOCD } ?: throw refuse(zip, "no end of central directory")
            val count = end.getShort(at + 10).toInt() and 0xFFFF
            val size = end.getInt(at + 12).toLong() and 0xFFFFFFFFL
            val offset = end.getInt(at + 16).toLong() and 0xFFFFFFFFL
            if (count == 0xFFFF || offset == 0xFFFFFFFFL || offset + size > length) throw refuse(zip, "zip64 or broken directory")
            val directory = ByteArray(size.toInt())
            file.seek(offset)
            file.readFully(directory)
            val dir = ByteBuffer.wrap(directory).order(ByteOrder.LITTLE_ENDIAN)
            var pos = 0
            val out = ArrayList<Pair<String, Int>>(count)
            repeat(count) {
                if (pos + 46 > directory.size || dir.getInt(pos) != CENTRAL) throw refuse(zip, "broken central directory")
                val madeBy = (dir.getShort(pos + 4).toInt() and 0xFFFF) shr 8
                val nameLength = dir.getShort(pos + 28).toInt() and 0xFFFF
                val extraLength = dir.getShort(pos + 30).toInt() and 0xFFFF
                val commentLength = dir.getShort(pos + 32).toInt() and 0xFFFF
                val external = dir.getInt(pos + 38)
                if (pos + 46 + nameLength > directory.size) throw refuse(zip, "broken central directory")
                val name = String(directory, pos + 46, nameLength, Charsets.UTF_8)
                out += name to if (madeBy == UNIX) (external ushr 16) and 0xFFFF else 0
                pos += 46 + nameLength + extraLength + commentLength
            }
            out
        }

        private fun refuse(zip: Path, why: String) =
            UpdateException("Archive ${zip.fileName} unreadable: $why", UiMessage("updates.error.archive", zip.fileName.toString(), why))
    }
}
