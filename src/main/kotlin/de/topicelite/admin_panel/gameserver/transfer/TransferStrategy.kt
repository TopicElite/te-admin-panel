package de.topicelite.admin_panel.gameserver.transfer

import de.topicelite.admin_panel.gameserver.files.FileAccess
import de.topicelite.admin_panel.gameserver.files.RelativePath
import java.nio.file.Files
import java.nio.file.Path

/** The way files take from one root folder to another: rsync ([DirectTransfer]) or Java ([FileAccessTransfer]). Chosen by [TransferStrategies]. */
interface TransferStrategy {
    /**
     * Brings the file or folder [path] to the same path on the target: missing folders are created, existing
     * files overwritten, files that only the target has stay. A symlink is copied as a symlink.
     */
    fun copyTree(path: String, progress: TransferProgress = TransferProgress.SILENT)
}

/** Both folders on the panel host, or one of them on another host: a single rsync. */
class DirectTransfer(
    private val rsync: Rsync,
    private val source: FileAccess,
    private val target: FileAccess,
) : TransferStrategy {

    override fun copyTree(path: String, progress: TransferProgress) {
        val parent = RelativePath.parse(path).parent.toString()
        val from = RsyncPath(source.host, source.locate(path))
        target.createFolders(parent)
        rsync.copyInto(from, RsyncPath(target.host, target.realPath(parent)), progress)
    }
}

/**
 * Both folders on other hosts, which need not know each other: everything passes through a temporary folder
 * of the panel. Each path is pulled completely before the target is touched.
 */
class RelayTransfer(
    private val stagingRoot: Path,
    private val toStaging: (staging: Path) -> TransferStrategy,
    private val fromStaging: (staging: Path) -> TransferStrategy,
) : TransferStrategy {

    override fun copyTree(path: String, progress: TransferProgress) {
        Files.createDirectories(stagingRoot)
        val staging = Files.createTempDirectory(stagingRoot, "relay-")
        try {
            toStaging(staging).copyTree(path, HalfOfProgress(progress, offset = 0))
            fromStaging(staging).copyTree(path, HalfOfProgress(progress, offset = 50))
        } finally {
            staging.toFile().deleteRecursively()
        }
    }

    private class HalfOfProgress(private val whole: TransferProgress, private val offset: Int) : TransferProgress {
        override fun line(text: String) = whole.line(text)
        override fun percent(percent: Int, speed: String) = whole.percent(offset + percent / 2, speed)
    }
}
