package de.topicelite.admin_panel.gameserver.files

import de.topicelite.admin_panel.gameserver.ssh.SshTarget
import de.topicelite.admin_panel.i18n.UiMessage
import java.io.InputStream
import java.security.MessageDigest

/**
 * A file or connection problem. [message] is English for the log; [ui] is the same in the reader's language for a
 * page ([userMessage]). Exceptions without [ui] show their message as it is.
 */
open class FileAccessException(message: String, val ui: UiMessage? = null) : RuntimeException(message) {
    /** The text for a page: [ui], else the plain message. */
    val userMessage: UiMessage get() = ui ?: UiMessage("server.check.error", message ?: javaClass.simpleName)
}

class FileMissingException(path: String) :
    FileAccessException("File or folder missing: $path", UiMessage("files.error.missing", path))

class FileExistsException(path: String) :
    FileAccessException("$path already exists.", UiMessage("files.error.exists", path))

enum class FileType { FILE, DIRECTORY, SYMLINK, OTHER }

data class FileInfo(val name: String, val type: FileType, val size: Long, val modifiedEpochSec: Long)

enum class WriteMode { CREATE, REPLACE, UPSERT }

/** What symlinks below the root may do. */
enum class SymlinkPolicy {
    /** A symlink may point anywhere inside the root (resources folders use this). */
    INSIDE_ROOT,

    /** No symlink anywhere on the path. */
    FORBIDDEN,
}

/** Result of [FileAccess.check]: paths that do not exist, and paths leaving the root through a symlink. */
data class PathCheck(val missing: List<String>, val outside: List<String>)

/** Where the files of a [FileAccess] are. */
sealed interface FileHost {
    data object Local : FileHost

    data class Remote(val ssh: SshTarget) : FileHost
}

/**
 * Files below one root folder of a server, on this host or on another one. Every path is relative to
 * the root and checked in [GuardedFileAccess] before an implementation sees it.
 */
interface FileAccess {
    val host: FileHost

    fun list(path: String = ""): List<FileInfo>

    fun read(path: String, maxBytes: Int = DEFAULT_MAX_BYTES): ByteArray

    /**
     * Opens a file for reading, for copies of any size; the caller closes the stream. An implementation
     * without streams falls back to [read] up to [STREAM_FALLBACK_MAX_BYTES].
     */
    fun openRead(path: String): InputStream

    /**
     * Writes [content] completely or not at all: an existing file keeps its owner, mode and inode, a
     * new one takes both from [permissionsLike] or its folder. Missing folders are created.
     */
    fun write(path: String, content: ByteArray, mode: WriteMode = WriteMode.UPSERT, permissionsLike: String? = null)

    /** [write] for content of any size, read from [content] until its end; the caller closes it. */
    fun writeFrom(path: String, content: InputStream, mode: WriteMode = WriteMode.UPSERT)

    /** Where the symlink [path] points, exactly as stored in the link (relative or absolute). */
    fun readSymlink(path: String): String

    /**
     * Creates the symlink [path] pointing to [linkTarget], which is stored as given and not checked: a link
     * that leaves the root stays unusable, every later access through it is refused. Missing folders are
     * created; [path] must not exist. Refused below a root with [SymlinkPolicy.FORBIDDEN].
     */
    fun createSymlink(path: String, linkTarget: String)

    fun exists(path: String): Boolean

    /** The entry itself exists; a symlink as last element is not followed and may be dangling. */
    fun isPresent(path: String): Boolean

    /** Absolute path with every symlink resolved. */
    fun realPath(path: String): String

    /** Absolute path of the entry itself: folders resolved, a symlink as last element not followed. */
    fun locate(path: String): String

    /** Deletes a file, a symlink (not its target) or a whole folder. Never the root. */
    fun delete(path: String)

    /** Creates the folder and its missing parents, each with the owner and mode of the folder it is in. */
    fun createFolders(path: String)

    /**
     * Gives [path] and everything below it the owner of the root and plain modes: no file is executable,
     * everybody may read. Without the right to give files away the owner stays. Never follows a symlink.
     */
    fun adoptPermissions(path: String)

    /** Checks many paths at once, over SSH in a single call. */
    fun check(paths: List<String>): PathCheck

    /**
     * Remote only: rsync on the panel host can reach this folder over SSH, because the host runs a shell
     * with rsync. An access without that (SFTP only, Windows) answers `false`, transfers then copy through
     * [openRead]/[writeFrom]. The panel host's own rsync is checked by the transfer itself.
     */
    val remoteRsync: Boolean get() = true

    companion object {
        const val DEFAULT_MAX_BYTES = 8 * 1024 * 1024

        /** Largest file an implementation without streams copies (held in memory once). */
        const val STREAM_FALLBACK_MAX_BYTES = 512 * 1024 * 1024

        fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
