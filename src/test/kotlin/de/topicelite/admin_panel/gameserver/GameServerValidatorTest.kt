package de.topicelite.admin_panel.gameserver

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GameServerValidatorTest {

    private val dataDir = Path.of("build", "validator-data").toAbsolutePath()
    private val validator = GameServerValidator(dataDir.toString())

    private fun ssh(change: GameServer.() -> Unit = {}) = GameServer(
        key = "test", name = "Test", fileAccess = FileAccessType.SSH, sshHost = "192.0.2.5", sshUser = "deploy",
        sshKeyPath = "/ssh/id_ed25519", resourcesPath = "/home/fivem/server/resources",
    ).apply(change)

    private fun problems(server: GameServer, others: List<GameServer> = emptyList()) = validator.problems(server, others)

    @Test
    fun `complete servers pass`() {
        assertEquals(emptyList(), problems(ssh()))
        assertEquals(emptyList(), problems(GameServer(name = "Nur txAdmin", txAdminUrl = "http://127.0.0.1:40120")))
        assertEquals(emptyList(), problems(GameServer(name = "Windows", fileAccess = FileAccessType.LOCAL, resourcesPath = "D:/fivem/resources")))
    }

    @Test
    fun `allowed bridge senders are addresses or networks, none too wide`() {
        assertEquals(emptyList(), problems(ssh { bridgeAllowedSources = "172.21.0.1, 10.8.0.0/24, fd00::1" }))
        listOf("*", "example.com", "0.0.0.0/0", "10.0.0.0/8", "::/0", "1.2.3.4/33").forEach { entry ->
            assertTrue(problems(ssh { bridgeAllowedSources = "172.21.0.1, $entry" }).isNotEmpty(), entry)
        }
        assertTrue(problems(ssh { bridgeAllowedSources = List(40) { "172.21.0.$it" }.joinToString(", ") }).isNotEmpty(), "too long")
    }

    @Test
    fun `names are required and unique`() {
        assertTrue(problems(ssh { name = "" }).isNotEmpty())
        assertTrue(problems(ssh { name = "x".repeat(61) }).isNotEmpty())
        assertTrue(problems(ssh(), listOf(GameServer(name = "TEST"))).isNotEmpty())
    }

    @Test
    fun `ssh needs host user key and a folder`() {
        assertTrue(problems(ssh { sshHost = null }).isNotEmpty())
        assertTrue(problems(ssh { sshHost = "-oProxyCommand=x" }).isNotEmpty())
        assertTrue(problems(ssh { sshUser = null }).isNotEmpty())
        assertTrue(problems(ssh { sshKeyPath = "id_ed25519" }).isNotEmpty())
        assertTrue(problems(ssh { sshPort = 0 }).isNotEmpty())
        assertTrue(problems(ssh { resourcesPath = null }).isNotEmpty())
    }

    @Test
    fun `folders must be absolute, deep enough and no system folders`() {
        listOf("resources", "/", "/home", "/home/../etc", "/etc/fivem", "/proc/1", "C:/", "C:/Windows/x", "/c:/program files/x", "/a/b\u0000").forEach { path ->
            assertTrue(problems(ssh { resourcesPath = path }).isNotEmpty(), path)
            assertTrue(problems(ssh { dataPath = path }).isNotEmpty(), path)
        }
        assertTrue(problems(GameServer(name = "x", fileAccess = FileAccessType.LOCAL, resourcesPath = "C:/")).isNotEmpty())
    }

    @Test
    fun `Windows folders are fine over SFTP, written with or without a leading slash`() {
        listOf("C:/fivem/resources", "/D:/fivem/txData").forEach { path ->
            assertEquals(emptyList(), problems(ssh { resourcesPath = path }), path)
        }
    }

    @Test
    fun `local folders never overlap the panel data folder`() {
        fun local(path: Path) = GameServer(
            name = "x", fileAccess = FileAccessType.LOCAL, resourcesPath = path.toString().replace('\\', '/'),
        )
        assertTrue(problems(local(dataDir)).isNotEmpty())
        assertTrue(problems(local(dataDir.resolve("ssh"))).isNotEmpty())
        assertTrue(problems(local(dataDir.parent)).isNotEmpty())
        assertEquals(emptyList(), problems(local(dataDir.resolveSibling("server"))))
    }

    @Test
    fun `addresses are plain http urls`() {
        listOf("ftp://x", "127.0.0.1:40120", "http://", "http://user:pw@host", "javascript:alert(1)").forEach { url ->
            assertTrue(problems(ssh { txAdminUrl = url }).isNotEmpty(), url)
            assertTrue(problems(ssh { fxServerUrl = url }).isNotEmpty(), url)
            assertTrue(problems(ssh { bridgeUrl = url }).isNotEmpty(), url)
        }
    }

    @Test
    fun `database values cannot add driver options to the jdbc url`() {
        assertEquals(emptyList(), problems(ssh { databaseHost = "db.local"; databaseName = "es_extended" }))
        assertTrue(problems(ssh { databaseHost = "db/?autoDeserialize=true" }).isNotEmpty())
        assertTrue(problems(ssh { databaseName = "x?allowLoadLocalInfile=true" }).isNotEmpty())
        assertTrue(problems(ssh { databasePort = 70_000 }).isNotEmpty())
    }

    @Test
    fun `data folder defaults to the parent of resources`() {
        assertEquals("/home/fivem/server", ssh().effectiveDataPath)
        assertEquals("/srv/data", ssh { dataPath = "/srv/data" }.effectiveDataPath)
        assertEquals(null, ssh { resourcesPath = "/home/fivem/scripts" }.effectiveDataPath)
    }

    @Test
    fun `txAdmin profile defaults to default next to the data folder inside txData`() {
        val txData = ssh { resourcesPath = "/home/fivem/txData/Server_ABC.base/resources" }
        assertEquals("/home/fivem/txData/default", txData.effectiveTxAdminProfilePath)
        assertEquals(null, ssh().effectiveTxAdminProfilePath, "no txData folder, nothing to derive")
        assertEquals("/srv/tx/main", ssh { txAdminProfilePath = "/srv/tx/main" }.effectiveTxAdminProfilePath)
        assertTrue(problems(ssh { txAdminProfilePath = "relative/path" }).isNotEmpty())
    }

    @Test
    fun `keys are derived from names`() {
        assertEquals("mein-server-1", GameServerService.slug("Mein Server #1"))
        assertEquals("gruener-baer", GameServerService.slug("Grüner Bär"))
        assertEquals("server", GameServerService.slug("♥"))
        assertTrue(GameServerService.slug("x".repeat(80)).length <= 32)
    }
}
