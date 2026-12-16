package de.topicelite.admin_panel.teamlog

import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TeamActionsTest {

    private val at = LocalDateTime.of(2026, 12, 16, 12, 0)

    private fun entity(report: TeamActionReport, webUser: Long? = 7) =
        TeamActions.toEntity(report, at, at.plusSeconds(1), serverId = 3, serverName = "Main", webUserIdOf = { webUser })

    @Test
    fun `a full report becomes an entry with actor, target and details`() {
        val action = entity(
            TeamActionReport(
                event = "ic_admin_menu_action", level = "INFO", category = "menu", resource = "te_staff",
                actor = mapOf("serverId" to 4, "discordId" to "discord:123456789012345678", "characterId" to "char1:abc", "name" to "Admin"),
                target = mapOf("serverId" to 9, "discordId" to "223456789012345678", "characterId" to "char2:def", "name" to "Player"),
                data = mapOf("menuAction" to "revive", "reason" to "test"),
            ),
        )
        assertEquals("menu", action.category)
        assertEquals("ic_admin_menu_action", action.event)
        assertEquals("info", action.level)
        assertEquals("te_staff", action.resource)
        assertEquals(123456789012345678L, action.actorDiscordId)
        assertEquals(4, action.actorServerId)
        assertEquals("char1:abc", action.actorCharacterId)
        assertEquals(7L, action.webUserId)
        assertEquals(223456789012345678L, action.targetDiscordId)
        assertEquals("char2:def", action.targetCharacterId)
        assertEquals(3L, action.serverId)
        assertEquals("Main", action.serverName)
        assertEquals(at, action.occurredAt)
        assertTrue(action.details!!.contains("\"menuAction\":\"revive\""))
    }

    @Test
    fun `what Lua sends as empty tables or unknown values is no error`() {
        val action = entity(TeamActionReport(event = " ", level = "loud", category = "Menü!", actor = emptyList<Any>(), target = "x", data = emptyList<Any>()))
        assertEquals("unknown", action.event)
        assertEquals("info", action.level)
        assertEquals(TeamActions.DEFAULT_CATEGORY, action.category)
        assertNull(action.actorDiscordId)
        assertNull(action.webUserId)
        assertNull(action.targetName)
        assertNull(action.details)
    }

    @Test
    fun `invalid discord ids are dropped, no web user is looked up for them`() {
        var asked = false
        val action = TeamActions.toEntity(
            TeamActionReport(event = "e", actor = mapOf("discordId" to "0", "serverId" to -1)),
            at, at, null, null,
        ) { asked = true; 1L }
        assertNull(action.actorDiscordId)
        assertNull(action.actorServerId)
        assertNull(action.webUserId)
        assertTrue(!asked)
    }

    @Test
    fun `details above the limit keep only their size`() {
        val big = mapOf("text" to "x".repeat(TeamActions.MAX_DETAILS + 10))
        val details = TeamActions.details(big)!!
        assertTrue(details.startsWith("{\"truncated\":true,\"size\":"))
    }

    @Test
    fun `long texts are cut to the columns`() {
        val action = entity(TeamActionReport(event = "e".repeat(100), resource = "r".repeat(100), actor = mapOf("name" to "n".repeat(300))))
        assertEquals(64, action.event.length)
        assertEquals(64, action.resource!!.length)
        assertEquals(128, action.actorName!!.length)
    }
}
