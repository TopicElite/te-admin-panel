package de.topicelite.admin_panel.gameserver

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.gameserver.ssh.SshTarget
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.fivem.BridgeOrigin
import de.topicelite.admin_panel.setup.SetupService
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.net.URI
import java.nio.file.Path

/** Checks a filled-in [GameServer]; every message (`server.problem.*`) goes to the person editing it. */
@Component
class GameServerValidator(@Value("\${${SetupService.DATA_DIR_PROPERTY}:data}") dataDir: String) {

    private val panelData: Path = Path.of(dataDir).toAbsolutePath().normalize()

    fun problems(server: GameServer, others: List<GameServer>): List<UiMessage> =
        nameProblems(server, others) + fileProblems(server) + urlProblems(server) + databaseProblems(server) +
            allowedSourceProblems(server) + listOfNotNull(UiMessage("server.problem.too-long").takeIf { tooLong(server) })

    private fun nameProblems(server: GameServer, others: List<GameServer>): List<UiMessage> = buildList {
        if (server.name.isBlank() || server.name.length > MAX_NAME) add(UiMessage("server.problem.name-length", MAX_NAME))
        if (others.any { it.name.equals(server.name, ignoreCase = true) }) add(UiMessage("server.problem.name-taken", server.name))
    }

    private fun urlProblems(server: GameServer): List<UiMessage> =
        listOf("server.problem.txadmin-url" to server.txAdminUrl, "server.problem.fxserver-url" to server.fxServerUrl, "server.problem.bridge-url" to server.bridgeUrl)
            .filter { (_, url) -> url != null && !isHttpUrl(url) }
            .map { (key, _) -> UiMessage(key) }

    /** Allowed senders of the bridge: addresses or networks, none wider than a /16 (IPv4) or /48 (IPv6). */
    private fun allowedSourceProblems(server: GameServer): List<UiMessage> = buildList {
        if (server.bridgeAllowedSources.orEmpty().length > BridgeOrigin.MAX_LENGTH) add(UiMessage("server.problem.bridge-sources.length", BridgeOrigin.MAX_LENGTH))
        BridgeOrigin.entries(server.bridgeAllowedSources).forEach { entry ->
            when (BridgeOrigin.problem(entry)) {
                BridgeOrigin.EntryProblem.NOT_AN_ADDRESS -> add(UiMessage("server.problem.bridge-sources.invalid", entry))
                BridgeOrigin.EntryProblem.TOO_WIDE ->
                    add(UiMessage("server.problem.bridge-sources.too-wide", entry, BridgeOrigin.MIN_IPV4_PREFIX, BridgeOrigin.MIN_IPV6_PREFIX))
                null -> Unit
            }
        }
    }

    private fun databaseProblems(server: GameServer): List<UiMessage> = buildList {
        if (server.databasePort !in PORTS) add(UiMessage("server.problem.database-port"))
        // Both become part of a JDBC URL, where extra characters would add driver options.
        if (server.databaseHost?.let(SshTarget::isHost) == false) add(UiMessage("server.problem.database-host"))
        if (server.databaseName?.let(DATABASE_NAME::matches) == false) add(UiMessage("server.problem.database-name"))
        if (server.gameDbTimeZone?.let { it in SystemTime.zoneIds } == false) add(UiMessage("server.problem.database-time-zone"))
    }

    private fun fileProblems(server: GameServer): List<UiMessage> = buildList {
        if (server.fileAccess == FileAccessType.SSH) {
            SshTarget.problem(server.sshHost.orEmpty(), server.sshPort, server.sshUser.orEmpty(), server.sshKeyPath.orEmpty())?.let(::add)
        } else if (server.sshPort !in PORTS) {
            add(UiMessage("server.problem.ssh-port"))
        }
        if (server.fileAccess != FileAccessType.NONE && server.resourcesPath == null && server.dataPath == null) {
            add(UiMessage("server.problem.no-folder"))
        }
        listOf(
            "server.field.resources" to server.resourcesPath, "server.field.data" to server.dataPath, "server.field.txadmin-profile" to server.txAdminProfilePath,
        ).forEach { (label, path) ->
            if (path != null) folderProblem(path, server.fileAccess)?.let { add(UiMessage("server.problem.folder", UiMessage(label), it)) }
        }
    }

    private fun folderProblem(path: String, access: FileAccessType): UiMessage? {
        // Over SFTP a Windows folder may also be written as `/C:/…`.
        val withoutSlash = if (access == FileAccessType.SSH) path.removePrefix("/") else path
        val windows = WINDOWS_DRIVE.containsMatchIn(withoutSlash)
        val segments = (if (windows) withoutSlash.replaceFirst(WINDOWS_DRIVE, "") else path).split('/').filter { it.isNotEmpty() }
        return when {
            path.any { it.isISOControl() } -> UiMessage("server.problem.folder.characters")
            !path.startsWith("/") && !windows -> UiMessage("server.problem.folder.absolute")
            segments.any { it == "." || it == ".." } -> UiMessage("server.problem.folder.dots")
            segments.size < MIN_DEPTH -> UiMessage("server.problem.folder.depth", MIN_DEPTH)
            !windows && segments.first() in SYSTEM_FOLDERS -> UiMessage("server.problem.folder.system")
            windows && segments.first().lowercase() in WINDOWS_SYSTEM_FOLDERS -> UiMessage("server.problem.folder.system")
            access == FileAccessType.LOCAL && overlapsPanelData(path) -> UiMessage("server.problem.folder.panel-data")
            else -> null
        }
    }

    /** The panel data folder holds setup codes and recovery requests: reaching it would turn admins into owners. */
    private fun overlapsPanelData(path: String): Boolean {
        val folder = runCatching { Path.of(path).toAbsolutePath().normalize() }.getOrNull() ?: return true
        return folder.startsWith(panelData) || panelData.startsWith(folder)
    }

    private fun isHttpUrl(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        return uri.scheme in setOf("http", "https") && !uri.host.isNullOrBlank() && uri.userInfo == null
    }

    private fun tooLong(server: GameServer): Boolean =
        listOf(
            server.sshHost, server.sshKeyPath, server.resourcesPath, server.dataPath, server.txAdminProfilePath, server.txAdminUrl, server.fxServerUrl,
            server.databaseHost, server.bridgeUrl,
        ).any { it.orEmpty().length > MAX_TEXT } ||
            listOf(server.txAdminUser, server.databaseName, server.databaseUser).any { it.orEmpty().length > MAX_IDENTIFIER }

    private companion object {
        const val MAX_NAME = 60
        const val MAX_TEXT = 255
        const val MAX_IDENTIFIER = 64
        const val MIN_DEPTH = 2
        val PORTS = 1..65535
        val DATABASE_NAME = Regex("^[A-Za-z0-9_-]+$")
        val WINDOWS_DRIVE = Regex("^[A-Za-z]:(?=/)")
        val SYSTEM_FOLDERS = setOf("etc", "proc", "sys", "dev", "boot")
        val WINDOWS_SYSTEM_FOLDERS = setOf("windows", "program files", "program files (x86)", "programdata")
    }
}
