package de.topicelite.admin_panel.gameserver.files

import de.topicelite.admin_panel.gameserver.ssh.SshClient
import de.topicelite.admin_panel.gameserver.ssh.SshTarget
import de.topicelite.admin_panel.i18n.UiMessage
import org.apache.sshd.sftp.client.SftpClient
import org.apache.sshd.sftp.client.SftpClient.Attributes
import org.apache.sshd.sftp.client.SftpClient.OpenMode
import org.apache.sshd.sftp.common.SftpConstants
import org.apache.sshd.sftp.common.SftpException
import org.slf4j.LoggerFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.time.Duration

/**
 * Files on another host over SFTP: no shell and no tools on the server, so a Linux server and the OpenSSH server of
 * Windows work alike. Paths are SFTP paths with `/`; a Windows folder `C:/fivem` is `/C:/fivem` there ([sftpPath]),
 * and that is also how [realPath] and [locate] report it.
 *
 * Owner and mode follow the same rules as [LocalFileAccess]. On a Windows host (the resolved root starts with a
 * drive) there are no POSIX owners and modes: new files inherit the folder's ACL, [adoptPermissions] only logs a
 * warning.
 */
class SshFileAccess(
    private val ssh: SshClient,
    private val target: SshTarget,
    root: String,
    symlinks: SymlinkPolicy = SymlinkPolicy.INSIDE_ROOT,
) : GuardedFileAccess(root, symlinks) {

    private val logger = LoggerFactory.getLogger(SshFileAccess::class.java)

    override val host: FileHost get() = FileHost.Remote(target)

    override fun probe(paths: List<RelativePath>): List<Probe> = session(root) { sftp ->
        val links = Links(sftp)
        val rootReal = links.resolve(sftpPath(root))
        if (rootReal == null) {
            paths.map { Probe(null, 0, null) }
        } else {
            posix = !WINDOWS_ROOT.containsMatchIn(rootReal)
            paths.map { probe(links, rootReal, it) }
        }
    }

    /** Follows [path] segment by segment as far as it exists; a dangling symlink exists, but has no real path. */
    private fun probe(links: Links, rootReal: String, path: RelativePath): Probe {
        var current = rootReal
        var depth = 0
        for (segment in path.segments) {
            val next = "$current/$segment"
            if (links.lstat(next) == null) break
            current = next
            depth++
        }
        return Probe(rootReal, depth, links.resolve(current))
    }

    /**
     * Resolves symlinks itself, with `lstat` and `readlink` per element: what `realpath` resolves differs between
     * SFTP servers (OpenSSH resolves everything, others only normalize), and the path check in [GuardedFileAccess]
     * must not depend on it. Answers are kept for one [probe], which asks for the same folders again and again.
     */
    private inner class Links(private val sftp: SftpClient) {
        private val seen = HashMap<String, Attributes?>()

        fun lstat(path: String): Attributes? = seen.getOrPut(path) { lstatOrNull(sftp, path) }

        /** The path with every symlink resolved, `null` when an element or a link target is missing (like `realpath -e`). */
        fun resolve(path: String): String? {
            val pending = ArrayDeque(elementsOf(path))
            val resolved = mutableListOf<String>()
            var fixed = 0
            var hops = 0
            while (pending.isNotEmpty()) {
                val element = pending.removeFirst()
                when {
                    element == "." -> {}
                    element == ".." -> if (resolved.size > fixed) resolved.removeAt(resolved.lastIndex)
                    resolved.isEmpty() && DRIVE_ELEMENT.matches(element) -> {
                        resolved += element
                        fixed = 1
                    }
                    else -> {
                        val candidate = joined(resolved + element)
                        val attributes = lstat(candidate) ?: return null
                        if (!attributes.isSymbolicLink) {
                            resolved += element
                        } else {
                            if (++hops > MAX_LINKS) return null
                            val target = sftpPath(sftp.readLink(candidate))
                            if (target.startsWith("/")) {
                                resolved.clear()
                                fixed = 0
                            }
                            pending.addAll(0, elementsOf(target))
                        }
                    }
                }
            }
            return joined(resolved)
        }

        private fun elementsOf(path: String): List<String> = path.split('/').filter { it.isNotEmpty() }

        private fun joined(elements: List<String>): String = "/" + elements.joinToString("/")
    }

    override fun listAt(absolute: String): List<FileInfo> = session(absolute) { sftp ->
        if (statOrNull(sftp, absolute)?.isDirectory != true) throw FileMissingException(absolute)
        sftp.readDir(absolute).filter { it.filename != "." && it.filename != ".." }.map { entry ->
            val attributes = entry.attributes
            FileInfo(entry.filename, typeOf(attributes), attributes.size, attributes.modifyTime?.toInstant()?.epochSecond ?: 0)
        }
    }

    override fun readAt(absolute: String, maxBytes: Int): ByteArray = session(absolute) { sftp ->
        val attributes = statOrNull(sftp, absolute)
        if (attributes?.isRegularFile != true) throw FileMissingException(absolute)
        if (attributes.size > maxBytes) throw tooLarge(absolute)
        readLimited(sftp, absolute, maxBytes) ?: throw tooLarge(absolute)
    }

    /** `null` when the file grew beyond [maxBytes] while reading. */
    private fun readLimited(sftp: SftpClient, path: String, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        sftp.read(path).use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (out.size() + count > maxBytes) return null
                out.write(buffer, 0, count)
            }
        }
        return out.toByteArray()
    }

    override fun writeAt(absolute: String, content: ByteArray, mode: WriteMode, permissionsLike: String?) =
        store(absolute, mode, permissionsLike, ByteArrayInputStream(content))

    /** Streams [content] straight to the server, of any size: nothing is held in memory. */
    override fun writeFromAt(absolute: String, content: InputStream, mode: WriteMode) = store(absolute, mode, null, content)

    /**
     * [content] goes into a temporary file first and is compared there by SHA-256, before the real file is touched.
     * [content] is read only once: an existing file is then filled from the temporary file on the server.
     */
    private fun store(absolute: String, mode: WriteMode, permissionsLike: String?, content: InputStream): Unit = session(absolute) { sftp ->
        val existing = statOrNull(sftp, absolute)
        if (existing != null && !existing.isRegularFile) throw FileAccessException("$absolute is not a file.", UiMessage("files.error.not-a-file", absolute))
        if (existing != null && mode == WriteMode.CREATE) throw FileExistsException(absolute)
        if (existing == null && mode == WriteMode.REPLACE) throw FileMissingException(absolute)
        val folder = parentOf(absolute)
        makeFolders(sftp, folder)
        val temporary = "$folder/.${absolute.substringAfterLast('/')}.panel-tmp"
        val written = try {
            val sent = writeTemporary(sftp, temporary, content)
            if (existing != null) {
                // In place: the file keeps its inode, owner and mode.
                sftp.read(temporary, BUFFER).use { input ->
                    sftp.write(absolute, BUFFER, OpenMode.Write, OpenMode.Truncate).use { input.copyTo(it, BUFFER) }
                }
            } else {
                takeOverPermissions(sftp, temporary, permissionsLike, folder)
                moveNew(sftp, temporary, absolute)
            }
            sent
        } finally {
            removeQuietly(sftp, temporary)
        }
        if (sha256Of(sftp, absolute) != written) throw checksumMismatch(absolute)
    }

    /**
     * Only the panel may read the temporary file; it must arrive completely before the real file is touched.
     * Returns the SHA-256 of what was sent, which the file on the server must match.
     */
    private fun writeTemporary(sftp: SftpClient, temporary: String, content: InputStream): String {
        removeQuietly(sftp, temporary)
        val digest = MessageDigest.getInstance("SHA-256")
        sftp.write(temporary, BUFFER, OpenMode.Write, OpenMode.Create, OpenMode.Exclusive).use { out ->
            // The handle is open, nothing written yet: restrict the file before the content arrives.
            if (posix) runCatching { sftp.setStat(temporary, Attributes().perms(OWNER_ONLY)) }
            val buffer = ByteArray(BUFFER)
            while (true) {
                val count = content.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
                out.write(buffer, 0, count)
            }
        }
        val sent = hex(digest.digest())
        if (sha256Of(sftp, temporary) != sent) throw checksumMismatch(temporary)
        return sent
    }

    /** SFTP rename never replaces an existing file: a file created meanwhile wins, like `mv -n`. */
    private fun moveNew(sftp: SftpClient, temporary: String, absolute: String) {
        try {
            sftp.rename(temporary, absolute)
        } catch (e: SftpException) {
            if (lstatOrNull(sftp, absolute) != null) throw FileExistsException(absolute)
            throw e
        }
    }

    /** SHA-256 of a file on the server, read as a stream. */
    private fun sha256Of(sftp: SftpClient, path: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        sftp.read(path, BUFFER).use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return hex(digest.digest())
    }

    /**
     * A stream that keeps its own SFTP connection open until the caller closes it, for files of any size. A failure
     * while reading is an [IOException] like that of any other stream.
     */
    override fun openReadAt(absolute: String): InputStream = guarded(absolute) {
        val connection = ssh.sftpConnection(target)
        try {
            connection.perform { sftp ->
                if (statOrNull(sftp, absolute)?.isRegularFile != true) throw FileMissingException(absolute)
                ClosingStream(sftp.read(absolute, BUFFER), connection)
            }
        } catch (e: Throwable) {
            connection.close()
            throw e
        }
    }

    private class ClosingStream(input: InputStream, private val connection: Closeable) : FilterInputStream(input) {
        override fun close() {
            try {
                super.close()
            } finally {
                connection.close()
            }
        }
    }

    /** The link target exactly as stored, without the SFTP form of [sftpPath]: a copy stores it the same way again. */
    override fun readSymlinkAt(absolute: String): String = session(absolute) { sftp ->
        if (lstatOrNull(sftp, absolute)?.isSymbolicLink != true) {
            throw FileAccessException("$absolute is not a symlink.", UiMessage("files.error.not-a-symlink", absolute))
        }
        sftp.readLink(absolute)
    }

    /**
     * MINA sends the target first and the link second, the order OpenSSH reads (against the SFTP draft); the MINA server
     * in the tests does the same. On Windows the SSH user needs the right to create symlinks, a refusal says so.
     */
    override fun createSymlinkAt(absolute: String, linkTarget: String) = session(absolute) { sftp ->
        if (lstatOrNull(sftp, absolute) != null) throw FileExistsException(absolute)
        makeFolders(sftp, parentOf(absolute))
        try {
            sftp.symLink(absolute, linkTarget)
        } catch (e: SftpException) {
            if (e.isMissing()) throw e
            throw FileAccessException("Cannot create symlink $absolute: ${e.message}", UiMessage("files.error.symlink-failed", absolute, e.message.orEmpty()))
        }
    }

    /**
     * rsync over SSH needs a shell with rsync on the server: never on Windows (detected from the root, like [posix]);
     * on any other host `rsync --version` runs once over the same SSH connection, a fixed command without any value
     * from outside. SFTP alone cannot tell, a file `rsync` says nothing about the shell. Kept per target in [SshClient].
     */
    override val remoteRsync: Boolean
        get() = ssh.remoteRsync(target) {
            session(root) { sftp ->
                val rootReal = Links(sftp).resolve(sftpPath(root))
                if (rootReal != null && WINDOWS_ROOT.containsMatchIn(rootReal)) {
                    false
                } else {
                    runCatching { sftp.clientSession.executeRemoteCommand("rsync --version", RSYNC_CHECK_TIMEOUT).startsWith("rsync") }
                        .getOrDefault(false)
                }
            }
        }

    /** A new file: owner and mode of the reference file, else the owner of its folder and the folder's mode without execute. */
    private fun takeOverPermissions(sftp: SftpClient, file: String, permissionsLike: String?, folder: String) {
        if (!posix) return
        val reference = permissionsLike?.let { statOrNull(sftp, it) }?.takeIf { it.isRegularFile }
        if (reference != null) {
            copyOwner(sftp, reference, file)
            sftp.setStat(file, Attributes().perms(reference.permissions and MODE_BITS))
        } else {
            val parent = sftp.stat(folder)
            copyOwner(sftp, parent, file)
            sftp.setStat(file, Attributes().perms(parent.permissions and MODE_BITS and NO_EXECUTE))
        }
    }

    override fun deleteAt(absolute: String) = session(absolute) { sftp ->
        val attributes = lstatOrNull(sftp, absolute) ?: return@session
        deleteTree(sftp, absolute, attributes)
        if (lstatOrNull(sftp, absolute) != null) {
            throw FileAccessException("$absolute could not be deleted.", UiMessage("files.error.access-failed", absolute, "-", ""))
        }
    }

    /** Never follows a symlink: the link goes, its target stays. */
    private fun deleteTree(sftp: SftpClient, path: String, attributes: Attributes) {
        if (attributes.isDirectory && !attributes.isSymbolicLink) {
            children(sftp, path).forEach { (child, childAttributes) -> deleteTree(sftp, child, childAttributes) }
            sftp.rmdir(path)
        } else {
            sftp.remove(path)
        }
    }

    override fun createFoldersAt(absolute: String) = session(absolute) { sftp -> makeFolders(sftp, absolute) }

    /** Each new folder gets the owner and mode of the folder it is in. */
    private fun makeFolders(sftp: SftpClient, folder: String) {
        val existing = statOrNull(sftp, folder)
        if (existing != null) {
            if (!existing.isDirectory) throw FileAccessException("$folder is not a folder.", UiMessage("files.error.access-failed", folder, "-", ""))
            return
        }
        val parent = parentOf(folder)
        if (parent == folder || parent.isEmpty()) throw FileMissingException(folder)
        makeFolders(sftp, parent)
        sftp.mkdir(folder)
        if (posix) {
            val parentAttributes = sftp.stat(parent)
            copyOwner(sftp, parentAttributes, folder)
            sftp.setStat(folder, Attributes().perms(parentAttributes.permissions and MODE_BITS))
        }
    }

    override fun adoptPermissionsAt(absolute: String, ownerLike: String) = session(absolute) { sftp ->
        val attributes = lstatOrNull(sftp, absolute) ?: throw FileMissingException(absolute)
        if (attributes.isSymbolicLink) return@session
        if (!posix) {
            logger.warn("{}: no POSIX owners and modes on the Windows host, permissions of {} left as they are", target.alias, absolute)
            return@session
        }
        adoptTree(sftp, absolute, attributes, sftp.stat(ownerLike))
    }

    /** Files lose every execute bit and become readable for everybody, folders become `rwxr-xr-x` at least; symlinks stay untouched. */
    private fun adoptTree(sftp: SftpClient, path: String, attributes: Attributes, owner: Attributes) {
        if (attributes.isSymbolicLink) return
        copyOwner(sftp, owner, path)
        val mode = attributes.permissions and MODE_BITS and NO_EXECUTE
        if (attributes.isDirectory) {
            sftp.setStat(path, Attributes().perms(mode or FOLDER_MODE))
            children(sftp, path).forEach { (child, childAttributes) -> adoptTree(sftp, child, childAttributes, owner) }
        } else {
            sftp.setStat(path, Attributes().perms(mode or FILE_MODE))
        }
    }

    /** Only root may give files away; without that right the entry simply stays with the SSH user. */
    private fun copyOwner(sftp: SftpClient, from: Attributes, path: String) {
        if (from.userId < 0 || from.groupId < 0) return
        runCatching { sftp.setStat(path, Attributes().owner(from.userId, from.groupId)) }
    }

    /** Entries of a folder with their own attributes (`readdir` does not follow symlinks). */
    private fun children(sftp: SftpClient, folder: String): List<Pair<String, Attributes>> =
        sftp.readDir(folder).filter { it.filename != "." && it.filename != ".." }.map { "$folder/${it.filename}" to it.attributes }

    /** Set by [probe], which [GuardedFileAccess] runs before every operation: a Windows host has a drive in its resolved root. */
    @Volatile private var posix: Boolean = true

    private fun <T> session(path: String, action: (SftpClient) -> T): T = guarded(path) { ssh.sftp(target, action) }

    /** Turns SFTP and I/O failures into [FileAccessException]s naming [path]. */
    private fun <T> guarded(path: String, action: () -> T): T = try {
        action()
    } catch (e: SftpException) {
        throw failure(path, e)
    } catch (e: FileAccessException) {
        throw e
    } catch (e: IOException) {
        throw FileAccessException("Access to $path failed. ${e.message.orEmpty()}".trim(), UiMessage("files.error.access-failed", path, "-", e.message.orEmpty()))
    }

    private fun failure(path: String, e: SftpException): FileAccessException = when {
        e.isMissing() -> FileMissingException(path)
        e.status == SftpConstants.SSH_FX_FILE_ALREADY_EXISTS -> FileExistsException(path)
        else -> FileAccessException(
            "Access to $path failed (SFTP status ${e.status}). ${e.message.orEmpty()}".trim(),
            UiMessage("files.error.access-failed", path, e.status.toString(), e.message.orEmpty()),
        )
    }

    private fun lstatOrNull(sftp: SftpClient, path: String): Attributes? = orNullIfMissing { sftp.lstat(path) }

    private fun statOrNull(sftp: SftpClient, path: String): Attributes? = orNullIfMissing { sftp.stat(path) }

    private fun <T> orNullIfMissing(action: () -> T): T? = try {
        action()
    } catch (e: SftpException) {
        if (e.isMissing()) null else throw e
    }

    private fun removeQuietly(sftp: SftpClient, path: String) {
        if (lstatOrNull(sftp, path) != null) runCatching { sftp.remove(path) }
    }

    private fun SftpException.isMissing(): Boolean = status == SftpConstants.SSH_FX_NO_SUCH_FILE || status == SftpConstants.SSH_FX_NO_SUCH_PATH

    private fun typeOf(attributes: Attributes): FileType = when {
        attributes.isSymbolicLink -> FileType.SYMLINK
        attributes.isDirectory -> FileType.DIRECTORY
        attributes.isRegularFile -> FileType.FILE
        else -> FileType.OTHER
    }

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    private fun parentOf(path: String): String = path.substringBeforeLast('/')

    private fun tooLarge(path: String) = FileAccessException("File too large: $path", UiMessage("files.error.too-large-ssh", path))

    private fun checksumMismatch(path: String) = FileAccessException("Checksum after writing does not match: $path", UiMessage("files.error.checksum", path))

    companion object {
        private const val BUFFER = 32 * 1024
        private const val MODE_BITS = 0b111_111_111_111 // 07777
        private const val NO_EXECUTE = 0b001_001_001.inv() // clears 0111
        private const val OWNER_ONLY = 0b110_000_000 // 0600
        private const val FILE_MODE = 0b110_100_100 // 0644
        private const val FOLDER_MODE = 0b111_101_101 // 0755
        private val WINDOWS_ROOT = Regex("^/[A-Za-z]:(/|$)")
        private val DRIVE = Regex("^[A-Za-z]:(/|$)")
        private val DRIVE_ELEMENT = Regex("^[A-Za-z]:$")
        private const val MAX_LINKS = 40
        private val RSYNC_CHECK_TIMEOUT: Duration = Duration.ofSeconds(10)

        /** The SFTP form of a configured folder: `\` becomes `/`, a Windows drive gets a leading `/` (`C:/x` → `/C:/x`). */
        fun sftpPath(path: String): String {
            val slashes = path.replace('\\', '/')
            return if (DRIVE.containsMatchIn(slashes)) "/$slashes" else slashes
        }
    }
}
