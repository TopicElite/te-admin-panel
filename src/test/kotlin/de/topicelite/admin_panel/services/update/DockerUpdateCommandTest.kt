package de.topicelite.admin_panel.services.update

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DockerUpdateCommandTest {

    @Test
    fun `bundled database is dumped inside its container without a password in the command`() {
        val c = DockerUpdateCommand.of("1.3.1", "jdbc:mariadb://mariadb:3306/admin_panel", "panel")!!
        assertTrue(c.bundledDatabase)
        val lines = c.shell.lines()
        assertEquals(3, lines.size)
        assertTrue(lines[0].startsWith("docker compose exec -T mariadb sh -c 'exec mariadb-dump"))
        assertTrue(lines[0].contains("\$MARIADB_PASSWORD"))
        assertEquals("sed -i 's/^PANEL_VERSION=.*/PANEL_VERSION=1.3.1/' .env", lines[1])
        assertEquals("docker compose pull && docker compose up -d", lines[2])
        assertTrue(c.powerShell.contains("docker compose cp mariadb:/tmp/panel-backup-1.3.1.sql.gz"))
        assertTrue(c.powerShell.contains("'PANEL_VERSION=1.3.1'"))
    }

    @Test
    fun `external databases get the dump tool of their dialect`() {
        val maria = DockerUpdateCommand.of("1.3.1", "jdbc:mariadb://db.example:3307/te_panel?useSsl=true", "te")!!
        assertFalse(maria.bundledDatabase)
        assertEquals(
            "mariadb-dump --single-transaction -h db.example -P 3307 -u te -p --result-file=panel-backup-1.3.1.sql te_panel",
            maria.shell.lines()[0],
        )
        val mysql = DockerUpdateCommand.of("1.3.1", "jdbc:mysql://host.docker.internal:3306/te_panel", "te")!!
        assertTrue(mysql.shell.lines()[0].startsWith("mysqldump --single-transaction -h host.docker.internal"))
        val pg = DockerUpdateCommand.of("1.3.1", "jdbc:postgresql://pg/te_panel", "te")!!
        assertEquals("pg_dump -h pg -U te -f panel-backup-1.3.1.sql te_panel", pg.shell.lines()[0])
        assertEquals(pg.shell.lines()[0], pg.powerShell.lines()[0])
    }

    @Test
    fun `unknown database leaves only version and restart, odd names become placeholders`() {
        val unknown = DockerUpdateCommand.of("1.3.1", "jdbc:h2:mem:x", "sa")!!
        assertEquals(2, unknown.shell.lines().size)
        val odd = DockerUpdateCommand.of("1.3.1", "jdbc:mysql://db/te_panel", "a b;rm")!!
        assertTrue(odd.shell.lines()[0].contains("-u <user>"))
    }

    @Test
    fun `a version that does not fit a shell line gives no command`() {
        assertNull(DockerUpdateCommand.of("1.3.1'; rm -rf /", "jdbc:mariadb://mariadb/x", "panel"))
    }

    @Test
    fun `only the image install offers commands`() {
        assertNull(PanelInstallation("", "jdbc:mariadb://mariadb/x", "panel").dockerCommands("1.3.1"))
        assertTrue(PanelInstallation("docker", "jdbc:mariadb://mariadb/x", "panel").dockerCommands("1.3.1")!!.bundledDatabase)
    }
}
