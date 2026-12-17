package de.topicelite.admin_panel.gameserver

import de.topicelite.admin_panel.gameserver.ssh.SshTarget
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The server form suggests paths of the installation kind: Docker mounts, folders the systemd unit may reach, or Windows folders. */
class PathPlaceholdersTest {
    @Test
    fun `docker and jar get their own example paths`(@TempDir dir: Path) {
        val marker = dir.resolve(".dockerenv")
        assertEquals(PathPlaceholders.JAR, PathPlaceholders.current(marker, "Linux"))
        assertEquals(PathPlaceholders.WINDOWS, PathPlaceholders.current(marker, "Windows Server 2022"))
        Files.createFile(marker)
        assertEquals(PathPlaceholders.DOCKER, PathPlaceholders.current(marker, "Windows 11"))
        assertEquals("/ssh/id_ed25519", PathPlaceholders.current(marker).sshKey)
        assertEquals("/var/lib/te-panel/keys/id_ed25519", PathPlaceholders.JAR.sshKey)
    }

    @Test
    fun `windows examples pass the checks of the server form`() {
        val windows = PathPlaceholders.WINDOWS
        listOf(windows.resources, windows.txAdminProfile).forEach { assertTrue(it.startsWith("C:/") && '\\' !in it, it) }
        assertNull(SshTarget.problem("192.0.2.5", 22, "fivem", windows.sshKey))
    }
}
