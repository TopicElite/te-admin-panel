package de.topicelite.admin_panel.gameserver.transfer

import de.topicelite.admin_panel.gameserver.files.FileAccess
import de.topicelite.admin_panel.gameserver.files.FileHost
import de.topicelite.admin_panel.gameserver.files.LocalFileAccess
import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.setup.SetupService
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.nio.file.Path

/** Picks the [TransferStrategy] between two folders, wherever they are. */
@Component
class TransferStrategies(
    private val rsync: Rsync,
    @Value("\${${SetupService.DATA_DIR_PROPERTY}:data}") dataDir: String,
) {
    private val stagingRoot: Path = Path.of(dataDir).toAbsolutePath().normalize().resolve("transfer")

    fun between(source: FileAccess, target: FileAccess): TransferStrategy {
        overlap(source, target)?.let { throw TransferFailedException(StoredText.of(OVERLAP_KEY, it)) }
        if (source.host is FileHost.Local || target.host is FileHost.Local) return direct(source, target)
        return RelayTransfer(
            stagingRoot,
            toStaging = { direct(source, LocalFileAccess(it.toString())) },
            fromStaging = { direct(LocalFileAccess(it.toString()), target) },
        )
    }

    /**
     * One rsync when the panel host has it and every remote side offers it ([FileAccess.remoteRsync]),
     * otherwise [FileAccessTransfer]. Backup and rollback ask here, too, so they take the same way.
     */
    private fun direct(source: FileAccess, target: FileAccess): TransferStrategy {
        val rsyncOnBothSides = rsync.availableLocally && listOf(source, target).all { it.host is FileHost.Local || it.remoteRsync }
        return if (rsyncOnBothSides) DirectTransfer(rsync, source, target) else FileAccessTransfer(source, target)
    }

    /**
     * The folder both sides share, or `null`: source and target are the same folder or one lies inside the other.
     * Deleting on the target before copying would delete the source as well. Reaches a remote host only when
     * both sides are on the same one.
     */
    fun overlap(source: FileAccess, target: FileAccess): String? {
        if (!isSameHost(source.host, target.host)) return null
        val from = source.realPath("") + "/"
        val to = target.realPath("") + "/"
        return if (from.startsWith(to) || to.startsWith(from)) to.removeSuffix("/") else null
    }

    /** Shared host keys mean the same machine, whatever name it is reached by. */
    private fun isSameHost(one: FileHost, other: FileHost): Boolean = when (one) {
        FileHost.Local -> other is FileHost.Local
        is FileHost.Remote -> other is FileHost.Remote && one.ssh.hostKeys.any { it in other.ssh.hostKeys }
    }

    companion object {
        /** [StoredText] key of the refusal: the deploy log shows it in the reader's language. */
        const val OVERLAP_KEY = "js.deploy.log.overlap"
    }
}
