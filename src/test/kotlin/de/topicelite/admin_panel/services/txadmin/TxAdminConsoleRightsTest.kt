package de.topicelite.admin_panel.services.txadmin

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.sun.net.httpserver.HttpServer
import de.topicelite.admin_panel.entities.TxAdminActionLog
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.enums.TxAdminActionType
import de.topicelite.admin_panel.gameschema.GameCharacterRepository
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerConnections
import de.topicelite.admin_panel.gameserver.TxAdminConnection
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.repositories.TxAdminActionLogRepository
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * txAdmin drops a console command of an account without `console.write` without a reply: the panel reads the
 * account's rights from the login reply and refuses the command itself (scenario fresh install 3, ERR-002).
 */
class TxAdminConsoleRightsTest {

    private val mapper = jacksonObjectMapper()
    private val logins = AtomicInteger()
    private var permissions: List<String>? = listOf("control.server", "console.view")
    private val txAdmin: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/auth/password") { ex ->
            logins.incrementAndGet()
            val body = buildMap<String, Any?> {
                put("name", "te-panel")
                put("isMaster", false)
                put("isTempPassword", false)
                put("csrfToken", "csrf")
                permissions?.let { put("permissions", it) }
            }
            val bytes = mapper.writeValueAsBytes(body)
            ex.responseHeaders.add("Set-Cookie", "tx:sess=abc; Path=/; HttpOnly")
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        start()
    }
    private val url = "http://127.0.0.1:${txAdmin.address.port}"

    @AfterTest
    fun stop() = txAdmin.stop(0)

    private fun rights(json: String) = TxAdminClient.AccountRights.of(mapper.readTree(json))

    @Test
    fun `rights follow txAdmin's own check`() {
        assertEquals(false, rights("""{"permissions":["console.view"]}""").allows("console.write"))
        assertEquals(true, rights("""{"permissions":["console.view","console.write"]}""").allows("console.write"))
        assertEquals(true, rights("""{"permissions":["all_permissions"]}""").allows("console.write"))
        assertEquals(true, rights("""{"isMaster":true,"permissions":[]}""").allows("console.write"))
        assertNull(rights("""{"csrfToken":"x"}""").allows("console.write"), "no list = unknown, not refused")
    }

    @Test
    fun `client reads the rights from the login and logs in anew when asked`() {
        val client = TxAdminClient(TxAdminConnection("live", "Live", url, "te-panel", "pw"))
        assertEquals(false, client.allows("console.write"))
        assertEquals(false, client.allows("console.write"))
        assertEquals(1, logins.get(), "the session is reused")
        permissions = listOf("console.write")
        assertEquals(true, client.allows("console.write", fresh = true))
        assertEquals(2, logins.get())
    }

    @Test
    fun `console command without console write is refused, not sent and logged as failed`() {
        val server = GameServer(key = "live", name = "Live", kind = GameServerKind.LIVE, id = 7)
        val connections = mock(GameServerConnections::class.java)
        `when`(connections.txAdmin(server)).thenReturn(TxAdminConnection("live", "Live", url, "te-panel", "pw"))
        val log = mock(TxAdminActionLogRepository::class.java)
        val service = TxAdminService(connections, log, mock(FiveMUserRepository::class.java), mock(GameCharacterRepository::class.java))

        val result = service.consoleCommand(server, "say hi", null)

        assertFalse(result.success)
        assertEquals("txadmin.console.no-permission", result.ui?.key)
        assertEquals(2, logins.get(), "a refusal is checked once more with a fresh login")
        val entry = ArgumentCaptor.forClass(TxAdminActionLog::class.java)
        verify(log).save(entry.capture())
        assertEquals(TxAdminActionType.CONSOLE_COMMAND, entry.value.action)
        assertEquals("say hi", entry.value.target)
        assertFalse(entry.value.success)
        assertEquals(false, service.consoleWritable(server))
        service.shutdown()
    }

    @Test
    fun `unknown rights do not lock the console`() {
        permissions = null
        val server = GameServer(key = "test", name = "Test", kind = GameServerKind.TEST, id = 8)
        val connections = mock(GameServerConnections::class.java)
        `when`(connections.txAdmin(server)).thenReturn(TxAdminConnection("test", "Test", url, "te-panel", "pw"))
        val service = TxAdminService(connections, mock(TxAdminActionLogRepository::class.java),
            mock(FiveMUserRepository::class.java), mock(GameCharacterRepository::class.java))
        assertNull(service.consoleWritable(server))
        assertTrue(logins.get() == 1)
        service.shutdown()
    }
}
