package de.topicelite.admin_panel.gameserver

import de.topicelite.admin_panel.driver.controllers.GameDataServerController
import de.topicelite.admin_panel.driver.handler.GameDataServerInterceptor
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.mock.web.MockHttpSession
import org.springframework.web.method.HandlerMethod
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Game data pages read from the server the user picked; everything else stays on the main server. */
class GameDataServersTest {

    private val live = GameServer(key = "live", name = "Live", kind = GameServerKind.LIVE, primaryServer = true, id = 1,
        databaseHost = "db-live", databaseName = "game", databaseUser = "panel")
    private val second = GameServer(key = "second", name = "Live 2", kind = GameServerKind.LIVE, id = 2,
        databaseHost = "db-2", databaseName = "game", databaseUser = "panel")
    private val noDatabase = GameServer(key = "files", name = "Files only", id = 3)

    private val servers: GameServerService = mock(GameServerService::class.java).also {
        `when`(it.primary()).thenReturn(live)
        `when`(it.all()).thenReturn(listOf(live, second, noDatabase))
        listOf(live, second, noDatabase).forEach { s -> `when`(it.find(ServerKey(s.key))).thenReturn(s) }
    }
    private val primary = PrimaryServer(servers)
    private val gameDataServers = GameDataServers(servers, primary)
    private val interceptor = GameDataServerInterceptor(primary, gameDataServers)

    @GameDataPage
    class DataPage { fun show() = Unit }

    class OtherPage { fun show() = Unit }

    @AfterEach
    fun clear() = primary.clearView()

    private fun handler(bean: Any) = HandlerMethod(bean, bean.javaClass.getMethod("show"))

    private fun run(session: MockHttpSession, bean: Any, during: () -> Unit) {
        val request = MockHttpServletRequest().apply { setSession(session) }
        val response = MockHttpServletResponse()
        val handler = handler(bean)
        interceptor.preHandle(request, response, handler)
        during()
        interceptor.afterCompletion(request, response, handler, null)
    }

    @Test
    fun `only servers with a game database can be picked`() {
        assertEquals(listOf("live", "second"), gameDataServers.selectable().map { it.key })
        val session = MockHttpSession()
        assertFalse(gameDataServers.pick(session, ServerKey("files")))
        assertNull(session.getAttribute(GameDataServers.SESSION_ATTRIBUTE))
        assertTrue(gameDataServers.pick(session, ServerKey("second")))
        assertEquals("second", session.getAttribute(GameDataServers.SESSION_ATTRIBUTE))
    }

    @Test
    fun `picking the main server forgets the pick`() {
        val session = MockHttpSession()
        gameDataServers.pick(session, ServerKey("second"))
        assertTrue(gameDataServers.pick(session, ServerKey("live")))
        assertNull(session.getAttribute(GameDataServers.SESSION_ATTRIBUTE))
    }

    @Test
    fun `a game data page follows the pick, during the request only`() {
        val session = MockHttpSession()
        gameDataServers.pick(session, ServerKey("second"))
        run(session, DataPage()) {
            assertEquals("second", primary.get()?.key)
            assertEquals("live", primary.main()?.key, "main() stays the main server")
            assertTrue(gameDataServers.viewingOther())
            assertEquals(listOf(false, true), gameDataServers.choices().map { it.selected })
        }
        assertEquals("live", primary.get()?.key)
        assertFalse(gameDataServers.viewingOther())
    }

    @Test
    fun `other pages stay on the main server`() {
        val session = MockHttpSession()
        gameDataServers.pick(session, ServerKey("second"))
        run(session, OtherPage()) { assertEquals("live", primary.get()?.key) }
    }

    @Test
    fun `without a pick a game data page reads from the main server`() {
        run(MockHttpSession(), DataPage()) {
            assertEquals("live", primary.get()?.key)
            assertFalse(gameDataServers.viewingOther())
            assertEquals(listOf(true, false), gameDataServers.choices().map { it.selected })
        }
    }

    @Test
    fun `a pick that no longer fits falls back to the main server`() {
        val session = MockHttpSession().apply { setAttribute(GameDataServers.SESSION_ATTRIBUTE, "gone") }
        run(session, DataPage()) { assertEquals("live", primary.get()?.key) }
        assertNull(session.getAttribute(GameDataServers.SESSION_ATTRIBUTE))
    }

    @Test
    fun `the picker only goes back to a game data page`() {
        assertEquals("/fivem/vehicles", GameDataServerController.backTarget("/fivem/vehicles"))
        assertEquals("/fivem/stash?name=a", GameDataServerController.backTarget("/fivem/stash?name=a"))
        // An absolute address keeps only its path: the browser stays on this host
        assertEquals("/fivem/x", GameDataServerController.backTarget("https://evil.example/fivem/x"))
        assertEquals("/", GameDataServerController.backTarget("/\\evil.example/fivem/x"))
        assertEquals("/", GameDataServerController.backTarget("/settings"))
        assertEquals("/", GameDataServerController.backTarget(null))
    }

    @Test
    fun `back to the main server stays on the detail page, without one-off banners`() {
        assertEquals("/fivem/vehicle/AB%20123", GameDataServers.pageOf("/fivem/vehicle/AB%20123", "", null))
        assertEquals("/fivem/character/char1:abc", GameDataServers.pageOf("/panel/fivem/character/char1:abc", "/panel",
            "successChangeCharacterName&message=ok"))
        assertEquals("/fivem/stash/view?name=police&owner=", GameDataServers.pageOf("/fivem/stash/view", null,
            "name=police&owner=&successRemoveItem"))
        assertEquals("/fivem/character/c/phone?tab=chats&chat=3", GameDataServers.pageOf("/fivem/character/c/phone", "",
            "tab=chats&chat=3"))
        assertNull(GameDataServers.pageOf(null, "", null))
        assertEquals("/fivem/stash/view?name=a", GameDataServerController.backTarget(GameDataServers.pageOf("/fivem/stash/view", "", "name=a")))
    }
}
