package de.topicelite.admin_panel.gameserver

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals

/** The server form suggests paths of the installation kind: Docker mounts, or folders the systemd unit may reach. */
class PathPlaceholdersTest {
    @Test
    fun `docker and jar get their own example paths`(@TempDir dir: Path) {
        val marker = dir.resolve(".dockerenv")
        assertEquals(PathPlaceholders.JAR, PathPlaceholders.current(marker))
        Files.createFile(marker)
        assertEquals("/ssh/id_ed25519", PathPlaceholders.current(marker).sshKey)
        assertEquals("/var/lib/te-panel/keys/id_ed25519", PathPlaceholders.JAR.sshKey)
    }
}
