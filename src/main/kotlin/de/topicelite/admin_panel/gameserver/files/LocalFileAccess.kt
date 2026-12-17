package de.topicelite.admin_panel.gameserver.files

import de.topicelite.admin_panel.i18n.UiMessage
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.TRUNCATE_EXISTING
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions
import java.security.DigestOutputStream
import java.security.MessageDigest

class LocalFileAccess(
    root: String,
    symlinks: SymlinkPolicy = SymlinkPolicy.INSIDE_ROOT,
) : GuardedFileAccess(root, symlinks) {

    override val host: FileHost get() = FileHost.Local

    override fun probe(paths: List<RelativePath>): List<Probe> {
        val rootReal = realPathOrNull(Path.of(root))
        return paths.map { if (rootReal == null) Probe(null, 0, null) else probe(rootReal, it) }
    }

    private fun probe(rootReal: Path, path: RelativePath): Probe {
        var current = rootReal
        var depth = 0
        for (segment in path.segments) {
            val next = child(current, segment)
            if (!Files.exists(next, NOFOLLOW_LINKS)) break
            current = next
            depth++
        }
        return Probe(portable(rootReal), depth, realPathOrNull(current)?.let(::portable))
    }

    private fun child(parent: Path, segment: String): Path = try {
        parent.resolve(segment)
    } catch (_: InvalidPathException) {
        throw UnsafePathException("Pfad enthält unzulässige Zeichen: $segment")
    }

    override fun listAt(absolute: String): List<FileInfo> {
        val dir = Path.of(absolute)
        if (!Files.isDirectory(dir)) throw FileMissingException(absolute)
        return Files.newDirectoryStream(dir).use { entries -> entries.map(::describe) }
    }

    private fun describe(path: Path): FileInfo {
        val attributes = Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
        val type = when {
            attributes.isSymbolicLink -> FileType.SYMLINK
            attributes.isDirectory -> FileType.DIRECTORY
            attributes.isRegularFile -> FileType.FILE
            else -> FileType.OTHER
        }
        return FileInfo(path.fileName.toString(), type, attributes.size(), attributes.lastModifiedTime().toInstant().epochSecond)
    }

    override fun readAt(absolute: String, maxBytes: Int): ByteArray {
        val file = Path.of(absolute)
        if (!Files.isRegularFile(file)) throw FileMissingException(absolute)
        if (Files.size(file) > maxBytes) throw FileAccessException("File too large (max. ${maxBytes / 1024} KB): $absolute", UiMessage("files.error.too-large", absolute, (maxBytes / 1024).toString()))
        return Files.readAllBytes(file)
    }

    override fun openReadAt(absolute: String): InputStream {
        val file = Path.of(absolute)
        if (!Files.isRegularFile(file)) throw FileMissingException(absolute)
        return Files.newInputStream(file)
    }

    override fun writeAt(absolute: String, content: ByteArray, mode: WriteMode, permissionsLike: String?) =
        store(absolute, mode, permissionsLike) { it.write(content) }

    override fun writeFromAt(absolute: String, content: InputStream, mode: WriteMode) =
        store(absolute, mode, null) { content.copyTo(it) }

    /** [fill] writes the content into a temporary file; the target is compared with it by SHA-256 afterwards. */
    private fun store(absolute: String, mode: WriteMode, permissionsLike: String?, fill: (OutputStream) -> Unit) {
        val target = Path.of(absolute)
        val exists = Files.exists(target, NOFOLLOW_LINKS)
        requireWritable(absolute, target, exists, mode)
        createFolders(target.parent)
        val written = writeThroughTemporary(target, exists, fill, permissionsLike?.let { Path.of(it) })
        if (!sha256(target).contentEquals(written)) {
            throw FileAccessException("Checksum after writing does not match: $absolute", UiMessage("files.error.checksum", absolute))
        }
    }

    private fun requireWritable(absolute: String, target: Path, exists: Boolean, mode: WriteMode) {
        if (exists && !Files.isRegularFile(target, NOFOLLOW_LINKS)) throw FileAccessException("$absolute is not a file.", UiMessage("files.error.not-a-file", absolute))
        if (exists && mode == WriteMode.CREATE) throw FileExistsException(absolute)
        if (!exists && mode == WriteMode.REPLACE) throw FileMissingException(absolute)
    }

    /**
     * An existing file is overwritten in place to keep its owner, mode and inode ([FileAccess.write]); a new one is
     * moved there. Returns the SHA-256 of what [fill] wrote.
     */
    private fun writeThroughTemporary(target: Path, exists: Boolean, fill: (OutputStream) -> Unit, permissionsLike: Path?): ByteArray {
        val temporary = target.resolveSibling(".${target.fileName}.panel-tmp")
        try {
            val written = writeTemporary(temporary, fill)
            if (exists) {
                Files.newOutputStream(target, WRITE, TRUNCATE_EXISTING, NOFOLLOW_LINKS).use { Files.copy(temporary, it) }
            } else {
                takeOverPermissions(temporary, permissionsLike)
                Files.move(temporary, target)
            }
            return written
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    private fun writeTemporary(temporary: Path, fill: (OutputStream) -> Unit): ByteArray {
        Files.deleteIfExists(temporary)
        val digest = MessageDigest.getInstance("SHA-256")
        val stream = if (supportsPosix(temporary.parent)) {
            val ownerOnly = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))
            Files.createFile(temporary, ownerOnly)
            Files.newOutputStream(temporary, WRITE, NOFOLLOW_LINKS)
        } else {
            Files.newOutputStream(temporary, CREATE_NEW, WRITE)
        }
        DigestOutputStream(stream, digest).use(fill)
        return digest.digest()
    }

    private fun sha256(file: Path): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(file, NOFOLLOW_LINKS).use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest()
    }

    override fun readSymlinkAt(absolute: String): String {
        val link = Path.of(absolute)
        if (!Files.isSymbolicLink(link)) throw FileAccessException("$absolute is not a symlink.", UiMessage("files.error.not-a-symlink", absolute))
        return portable(Files.readSymbolicLink(link))
    }

    /** Windows allows symlinks only with Developer Mode or the right to create them; the failure says so. */
    override fun createSymlinkAt(absolute: String, linkTarget: String) {
        val link = Path.of(absolute)
        if (Files.exists(link, NOFOLLOW_LINKS)) throw FileExistsException(absolute)
        createFolders(link.parent)
        try {
            Files.createSymbolicLink(link, Path.of(linkTarget))
        } catch (e: Exception) {
            if (e !is IOException && e !is UnsupportedOperationException && e !is InvalidPathException) throw e
            throw FileAccessException("Cannot create symlink $absolute: ${e.message}", UiMessage("files.error.symlink-failed", absolute, e.message.orEmpty()))
        }
    }

    private fun createFolders(folder: Path) {
        if (Files.isDirectory(folder)) return
        val parent = folder.parent
        createFolders(parent)
        Files.createDirectory(folder)
        copyOwner(parent, folder)
        copyMode(parent, folder) { it }
    }

    private fun takeOverPermissions(file: Path, reference: Path?) {
        if (reference != null) {
            copyOwner(reference, file)
            copyMode(reference, file) { it }
        } else {
            copyOwner(file.parent, file)
            copyMode(file.parent, file) { mode -> mode - EXECUTE }
        }
    }

    /** Only root may give files away; without that right the file simply stays with the panel user. */
    private fun copyOwner(from: Path, to: Path) {
        if (!supportsPosix(from)) return
        runCatching {
            val source = Files.getFileAttributeView(from, PosixFileAttributeView::class.java).readAttributes()
            val view = Files.getFileAttributeView(to, PosixFileAttributeView::class.java, NOFOLLOW_LINKS)
            view.setGroup(source.group())
            view.setOwner(source.owner())
        }
    }

    private fun copyMode(from: Path, to: Path, adjust: (Set<PosixFilePermission>) -> Set<PosixFilePermission>) {
        if (!supportsPosix(from)) return
        Files.setPosixFilePermissions(to, adjust(Files.getPosixFilePermissions(from)))
    }

    private fun supportsPosix(path: Path): Boolean =
        Files.getFileStore(path).supportsFileAttributeView(PosixFileAttributeView::class.java)

    override fun deleteAt(absolute: String) {
        val target = Path.of(absolute)
        if (!Files.exists(target, NOFOLLOW_LINKS)) return
        Files.walkFileTree(target, object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult = deleted(file)

            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                if (exc != null) throw exc
                return deleted(dir)
            }

            private fun deleted(path: Path): FileVisitResult {
                Files.delete(path)
                return FileVisitResult.CONTINUE
            }
        })
    }

    override fun createFoldersAt(absolute: String) = createFolders(Path.of(absolute))

    override fun adoptPermissionsAt(absolute: String, ownerLike: String) {
        val target = Path.of(absolute)
        if (!Files.exists(target, NOFOLLOW_LINKS)) throw FileMissingException(absolute)
        val owner = Path.of(ownerLike)
        Files.walkFileTree(target, object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult = adopt(dir) { it + FOLDER_MODE }

            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult =
                if (attrs.isSymbolicLink) FileVisitResult.CONTINUE else adopt(file) { it - EXECUTE + FILE_MODE }

            private fun adopt(path: Path, mode: (Set<PosixFilePermission>) -> Set<PosixFilePermission>): FileVisitResult {
                copyOwner(owner, path)
                copyMode(path, path, mode)
                return FileVisitResult.CONTINUE
            }
        })
    }

    private fun realPathOrNull(path: Path): Path? = runCatching { path.toRealPath() }.getOrNull()

    private fun portable(path: Path): String = path.toString().replace('\\', '/')

    private companion object {
        const val BUFFER_SIZE = 64 * 1024
        val EXECUTE: Set<PosixFilePermission> = PosixFilePermissions.fromString("--x--x--x")
        val FOLDER_MODE: Set<PosixFilePermission> = PosixFilePermissions.fromString("rwxr-xr-x")
        val FILE_MODE: Set<PosixFilePermission> = PosixFilePermissions.fromString("rw-r--r--")
    }
}
