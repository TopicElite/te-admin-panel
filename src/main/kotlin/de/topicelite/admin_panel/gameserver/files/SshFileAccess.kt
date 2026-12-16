package de.topicelite.admin_panel.gameserver.files

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.gameserver.ssh.ProcessResult
import de.topicelite.admin_panel.gameserver.ssh.RemoteScript
import de.topicelite.admin_panel.gameserver.ssh.SshClient
import de.topicelite.admin_panel.gameserver.ssh.SshTarget
import java.time.Duration

/** Files on another host over SSH. Needs bash and the GNU coreutils there. */
class SshFileAccess(
    private val ssh: SshClient,
    private val target: SshTarget,
    root: String,
    symlinks: SymlinkPolicy = SymlinkPolicy.INSIDE_ROOT,
) : GuardedFileAccess(root, symlinks) {

    override val host: FileHost get() = FileHost.Remote(target)

    override fun probe(paths: List<RelativePath>): List<Probe> {
        val arguments = listOf(root, paths.size.toString()) + paths.map { it.toString() }
        val fields = fields(run(RemoteScript.PROBE, arguments, root))
        val rootReal = fields.firstOrNull().orEmpty()
        if (rootReal.isEmpty()) return paths.map { Probe(null, 0, null) }
        val answers = fields.drop(1).chunked(2)
        if (answers.size != paths.size || answers.any { it.size != 2 }) throw FileAccessException("Incomplete answer from \"${target.alias}\".", UiMessage("files.error.incomplete", target.alias))
        return answers.map { (depth, real) -> Probe(rootReal, depth.toInt(), real) }
    }

    override fun listAt(absolute: String): List<FileInfo> =
        fields(run(RemoteScript.LIST, listOf(absolute), absolute)).chunked(4).map { (name, type, size, modified) ->
            FileInfo(name, typeOf(type), size.toLongOrNull() ?: 0, modified.substringBefore('.').toLongOrNull() ?: 0)
        }

    override fun readAt(absolute: String, maxBytes: Int): ByteArray =
        run(RemoteScript.READ, listOf(absolute, maxBytes.toString()), absolute).stdout

    override fun writeAt(absolute: String, content: ByteArray, mode: WriteMode, permissionsLike: String?) {
        run(RemoteScript.WRITE, listOf(absolute, FileAccess.sha256(content), mode.name, permissionsLike.orEmpty()), absolute, content)
    }

    override fun deleteAt(absolute: String) {
        run(RemoteScript.DELETE, listOf(absolute), absolute, timeout = LONG_TIMEOUT)
    }

    override fun createFoldersAt(absolute: String) {
        run(RemoteScript.FOLDERS, listOf(absolute), absolute)
    }

    override fun adoptPermissionsAt(absolute: String, ownerLike: String) {
        run(RemoteScript.ADOPT, listOf(absolute, ownerLike), absolute, timeout = LONG_TIMEOUT)
    }

    private fun run(
        script: RemoteScript,
        arguments: List<String>,
        path: String,
        content: ByteArray = ByteArray(0),
        timeout: Duration = SHORT_TIMEOUT,
    ): ProcessResult {
        val result = ssh.run(target, script, arguments, content, timeout)
        when (result.exitCode) {
            EXIT_OK -> return result
            EXIT_MISSING -> throw FileMissingException(path)
            EXIT_TOO_LARGE -> throw FileAccessException("File too large: $path", UiMessage("files.error.too-large-ssh", path))
            EXIT_EXISTS -> throw FileExistsException(path)
            EXIT_NOT_A_FILE -> throw FileAccessException("$path is not a file.", UiMessage("files.error.not-a-file", path))
            EXIT_CHECKSUM -> throw FileAccessException("Checksum after writing does not match: $path", UiMessage("files.error.checksum", path))
            else -> throw FileAccessException(
                "Access to $path failed (exit=${result.exitCode}). ${result.stderr.trim()}".trim(),
                UiMessage("files.error.access-failed", path, result.exitCode.toString(), result.stderr.trim()),
            )
        }
    }

    private fun fields(result: ProcessResult): List<String> =
        result.stdout.toString(Charsets.UTF_8).split('\u0000').dropLast(1)

    private fun typeOf(findType: String): FileType = when (findType) {
        "f" -> FileType.FILE
        "d" -> FileType.DIRECTORY
        "l" -> FileType.SYMLINK
        else -> FileType.OTHER
    }

    private companion object {
        val SHORT_TIMEOUT: Duration = Duration.ofSeconds(30)
        val LONG_TIMEOUT: Duration = Duration.ofMinutes(5)

        // Exit codes of the scripts in `src/main/resources/ssh/`; change them only together.
        const val EXIT_OK = 0
        const val EXIT_MISSING = 44
        const val EXIT_TOO_LARGE = 45
        const val EXIT_EXISTS = 46
        const val EXIT_NOT_A_FILE = 47
        const val EXIT_CHECKSUM = 48
    }
}
