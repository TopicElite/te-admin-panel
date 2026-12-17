package de.topicelite.admin_panel.gameserver

import java.nio.file.Files
import java.nio.file.Path

/**
 * Example paths for the server form that fit how the panel runs: in Docker the game servers are mounted below
 * `/servers` and the SSH key below `/ssh`; as a JAR with the systemd unit `/home` is hidden (`ProtectHome`), the
 * key lives below `/var/lib/te-panel/keys` and the servers typically below `/srv/fivem` (`docs/installation.md`). As a
 * Windows service the panel lives in `C:/te-panel` with its data below `data`; local folders take forward slashes.
 */
data class PathPlaceholders(val resources: String, val txAdminProfile: String, val sshKey: String) {
    companion object {
        val DOCKER = PathPlaceholders("/servers/live/resources", "/servers/live/txData/default", "/ssh/id_ed25519")
        val JAR = PathPlaceholders("/srv/fivem/server/resources", "/srv/fivem/txData/default", "/var/lib/te-panel/keys/id_ed25519")
        val WINDOWS = PathPlaceholders("C:/FXServer/server-data/resources", "C:/FXServer/txData/default", "C:/te-panel/data/keys/id_ed25519")

        /** Docker marks its containers with `/.dockerenv`; otherwise the operating system decides. */
        fun current(
            dockerMarker: Path = Path.of("/.dockerenv"),
            osName: String = System.getProperty("os.name").orEmpty(),
        ): PathPlaceholders = when {
            Files.exists(dockerMarker) -> DOCKER
            osName.startsWith("Windows", ignoreCase = true) -> WINDOWS
            else -> JAR
        }
    }
}
