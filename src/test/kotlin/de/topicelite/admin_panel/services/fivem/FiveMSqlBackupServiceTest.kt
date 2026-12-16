package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.configs.PanelDataDir
import de.topicelite.admin_panel.utils.SafePath
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.mock
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FiveMSqlBackupServiceTest {

    @TempDir
    lateinit var root: Path

    private fun service(): Pair<FiveMSqlBackupService, PanelDataDir> {
        val dataDir = PanelDataDir(root.toString())
        return FiveMSqlBackupService(mock(FiveMMySQLService::class.java), dataDir) to dataDir
    }

    @Test
    fun `backups land in the backup folder, with a counter for the same name`() {
        val (service, dataDir) = service()
        val first = service.write(emptyList(), "char1_abc_backup", listOf("Test"))
        val second = service.write(emptyList(), "char1_abc_backup", listOf("Test"))
        assertEquals(dataDir.charBackups.resolve("char1_abc_backup.sql"), first)
        assertEquals(dataDir.charBackups.resolve("char1_abc_backup_2.sql"), second)
        assertTrue(Files.isRegularFile(second))
    }

    @Test
    fun `a base name that leaves the backup folder is refused`() {
        val (service, _) = service()
        listOf("../escape", "../../outside/x", "/tmp/abs").forEach { name ->
            assertThrows<SafePath.OutsideBaseException>(name) { service.write(emptyList(), name, emptyList()) }
        }
        assertFalse(Files.exists(root.resolve("escape.sql")))
    }

    @Test
    fun `header lines cannot start a new SQL line`() {
        val (service, _) = service()
        val file = service.write(emptyList(), "header", listOf("Name: a\nDROP TABLE users; --\rx"))
        val lines = Files.readAllLines(file)
        assertTrue(lines.none { it.startsWith("DROP") }, lines.joinToString("\n"))
    }

    @Test
    fun `file names from free text keep only safe characters`() {
        val (service, _) = service()
        assertEquals("______etc_passwd", service.sanitizeFileName("../../etc/passwd"))
        assertEquals("unbekannt", service.sanitizeFileName(""))
    }
}
