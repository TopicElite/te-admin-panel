package de.topicelite.admin_panel.gameserver.transfer

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.gameserver.files.FileAccessException
import de.topicelite.admin_panel.gameserver.files.FileHost
import de.topicelite.admin_panel.gameserver.ssh.ProcessRunner
import de.topicelite.admin_panel.gameserver.ssh.SshClient
import org.springframework.stereotype.Component
import java.io.IOException
import java.time.Duration

class TransferFailedException(message: String, ui: UiMessage? = null) : FileAccessException(message, ui)

/** One side of a copy. [absolutePath] must come from a checked `FileAccess`. */
data class RsyncPath(val host: FileHost, val absolutePath: String)

/** Receives what a transfer reports while it runs. */
interface TransferProgress {
    /** A transferred file or a message of rsync or ssh. */
    fun line(text: String) {}

    fun percent(percent: Int, speed: String) {}

    companion object {
        val SILENT: TransferProgress = object : TransferProgress {}
    }
}

/** The only place that starts rsync. */
@Component
class Rsync(
    private val ssh: SshClient,
    private val processes: ProcessRunner,
) {
    /**
     * rsync can be started on the panel host and understands its paths: never on Windows, where a path `C:/…`
     * would be the host `C`. Asked once; installing rsync later needs a restart of the panel.
     */
    val availableLocally: Boolean by lazy {
        !System.getProperty("os.name").orEmpty().startsWith("Windows") &&
            runCatching { processes.run(listOf("rsync", "--version"), ByteArray(0), VERSION_TIMEOUT).exitCode == 0 }.getOrDefault(false)
    }

    /** Copies [source] itself, file or folder, into [targetFolder]. rsync reaches only one host over SSH. */
    fun copyInto(source: RsyncPath, targetFolder: RsyncPath, progress: TransferProgress) {
        val command = command(source, targetFolder)
        val exitCode = try {
            processes.stream(command) { report(it, progress) }
        } catch (e: IOException) {
            throw TransferFailedException("rsync cannot be started: ${e.message}", UiMessage("files.error.no-rsync", e.message.orEmpty()))
        }
        if (exitCode != 0) throw TransferFailedException("rsync exit=$exitCode")
    }

    fun command(source: RsyncPath, targetFolder: RsyncPath): List<String> {
        val remotes = listOf(source.host, targetFolder.host).filterIsInstance<FileHost.Remote>()
        require(remotes.size < 2) { "rsync cannot copy between two remote hosts" }
        val overSsh = remotes.singleOrNull()?.let { listOf("-z", "-e", ssh.rsyncShell(it.ssh)) }.orEmpty()
        return listOf("rsync") + OPTIONS + overSsh + operand(source) + "${operand(targetFolder)}/"
    }

    private fun operand(path: RsyncPath): String = when (val host = path.host) {
        FileHost.Local -> path.absolutePath
        is FileHost.Remote -> ssh.rsyncPath(host.ssh, path.absolutePath)
    }

    private fun report(line: String, progress: TransferProgress) {
        val overall = OVERALL_PROGRESS.find(line)
        when {
            overall != null -> progress.percent(overall.groupValues[1].toInt().coerceIn(0, 100), overall.groupValues[2])
            line.isNotBlank() -> progress.line(line)
        }
    }

    internal companion object {
        val VERSION_TIMEOUT: Duration = Duration.ofSeconds(10)

        /**
         * `--checksum`: by default rsync skips a file whose size and time (to the second) match, although its content
         * differs, e.g. one changed digit written in the same second. `--no-inc-recursive` counts all files first;
         * otherwise the percentage of `progress2` jumps back.
         */
        val OPTIONS = listOf("-a", "--checksum", "--protect-args", "--timeout=300", "--info=name1,progress2", "--no-inc-recursive")

        /**
         * `  1,234,567  45%   12.34MB/s    0:00:12 (xfr#3, to-chk=10/50)`; rsync 3.2 also writes the unit as
         * `780B`, `1.23kB` or `4.5MiB`. Such a line is progress, never a log line.
         */
        val OVERALL_PROGRESS = Regex("""^\s*[\d.,]+\s?(?:[KMGTPkmgtp]i?)?B?\s+(\d{1,3})%\s+(\S+/s)""")
    }
}
