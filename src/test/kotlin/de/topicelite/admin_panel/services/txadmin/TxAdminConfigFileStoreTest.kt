package de.topicelite.admin_panel.services.txadmin

import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.gameserver.FileAccessType
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerConnections
import de.topicelite.admin_panel.gameserver.GameServerFiles
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.ssh.KnownHostsStore
import de.topicelite.admin_panel.gameserver.ssh.ProcessRunner
import de.topicelite.admin_panel.gameserver.ssh.SshClient
import de.topicelite.admin_panel.settings.SecretCipher
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TxAdminConfigFileStoreTest {

    @TempDir lateinit var data: Path
    private lateinit var store: TxAdminConfigFileStore
    private lateinit var server: GameServer

    @BeforeTest
    fun setUp() {
        val connections = GameServerConnections(SecretCipher.fromBase64(Base64.getEncoder().encodeToString(ByteArray(32))))
        store = TxAdminConfigFileStore(GameServerFiles(connections, SshClient(KnownHostsStore("build/test-data"), ProcessRunner())))
        server = GameServer(key = "test", name = "Test", fileAccess = FileAccessType.LOCAL, dataPath = data.toString())
        Files.writeString(data.resolve("server.cfg"), "endpoint_add_tcp \"0.0.0.0:30120\"\n")
    }

    @Test
    fun `lists server cfg first and only config files`() {
        assertEquals(listOf("server.cfg"), store.list(server).map { it.path })
        store.create(server, "configs/b.cfg", "b".toByteArray())
        store.create(server, "configs/a.cfg", "a".toByteArray())
        Files.writeString(data.resolve("configs/Notes.txt"), "x")
        Files.createDirectories(data.resolve("configs/sub.cfg"))
        assertEquals(listOf("server.cfg", "configs/a.cfg", "configs/b.cfg"), store.list(server).map { it.path })
    }

    @Test
    fun `reads writes and creates`() {
        assertNull(store.read(server, "configs/a.cfg"))
        assertFailsWith<TxAdminConfigFileStore.StoreException> { store.write(server, "configs/a.cfg", ByteArray(1)) }
        store.create(server, "configs/a.cfg", "1".toByteArray())
        assertFailsWith<TxAdminConfigFileStore.StoreException> { store.create(server, "configs/a.cfg", "2".toByteArray()) }
        store.write(server, "configs/a.cfg", "3".toByteArray())
        assertEquals("3", store.read(server, "configs/a.cfg")!!.toString(Charsets.UTF_8))
    }

    @Test
    fun `only the two allowed forms of a path`() {
        listOf("../server.cfg", "configs/../server.cfg", "configs/A.cfg", "configs/sub/a.cfg", "configs/.cfg", "resources/x.lua", "/etc/passwd", "").forEach { path ->
            assertFailsWith<TxAdminConfigFileStore.StoreException>(path) { store.read(server, path) }
            assertFailsWith<TxAdminConfigFileStore.StoreException>(path) { store.create(server, path, ByteArray(1)) }
        }
        assertFailsWith<TxAdminConfigFileStore.StoreException> {
            store.write(server, "server.cfg", ByteArray(TxAdminConfigFileStore.MAX_BYTES + 1))
        }
    }

    @Test
    fun `server without file access is not available`() {
        assertTrue(store.available(server))
        val without = GameServer(key = "x", name = "X", dataPath = data.toString())
        assertFalse(store.available(without))
        assertFailsWith<TxAdminConfigFileStore.StoreException> { store.list(without) }
        val unconfirmed = GameServer(
            key = "s", name = "S", fileAccess = FileAccessType.SSH, sshHost = "h", sshUser = "u", sshKeyPath = "/k", dataPath = "/srv/data",
        )
        assertFalse(store.available(unconfirmed), "no confirmed host key")
    }

    @Test
    fun `rights depend on the kind of the server`() {
        val testOnly = WebUserPermissions(canControlTxAdminTest = true, canManageTxAdminResourcesTest = true, canUseTxAdminConsoleTest = true)
        val test = TxAdminRights.of(testOnly, GameServerKind.TEST)
        assertTrue(test.control && test.viewResources && test.manageResources && test.viewConsole && test.useConsole)
        assertFalse(test.schedule || test.viewLogs || test.manageConfigs)
        assertFalse(TxAdminRights.of(testOnly, GameServerKind.LIVE).any)

        val all = WebUserPermissions().apply { grantAll() }
        assertFalse(TxAdminRights.of(all, GameServerKind.LIVE).manageResources)
        assertTrue(TxAdminRights.of(all, GameServerKind.LIVE).manageConfigs)
        assertFalse(TxAdminRights.anyKind(WebUserPermissions()))
    }
}
