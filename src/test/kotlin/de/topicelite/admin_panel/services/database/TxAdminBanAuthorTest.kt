package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserBan
import de.topicelite.admin_panel.models.TxAdminBanEvent
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.slf4j.LoggerFactory
import kotlin.test.assertEquals
import kotlin.test.assertSame

class TxAdminBanAuthorTest {

    private val userService = mock(UserService::class.java)
    private val logger = LoggerFactory.getLogger(TxAdminBanAuthorTest::class.java)
    private val admin = User(username = "admin", discordIdLong = 1)
    private val bot = User(username = "bot", discordIdLong = 2)

    private fun event(author: String?, reason: String?) = TxAdminBanEvent(
        author = author, reason = reason, actionId = "A1", expiration = null, durationInput = null,
        durationTranslated = null, targetNetId = null, targetIds = null, targetHwids = null,
        targetName = null, kickMessage = null,
    )

    @Test
    fun `a known txAdmin admin is the author and the reason stays as it is`() {
        `when`(userService.getUserByTxAdminUserName("Admin")).thenReturn(admin)

        val result = userService.txAdminAuthorship(event("Admin", "Cheating"), "Ban", logger)

        assertSame(admin, result.author)
        assertEquals("Cheating", result.reason)
        verify(userService, never()).checkAndGetSelfUser()
    }

    @Test
    fun `an unknown admin falls back to the bot and is named in the reason`() {
        `when`(userService.getUserByTxAdminUserName("Ghost")).thenReturn(null)
        `when`(userService.checkAndGetSelfUser()).thenReturn(bot)

        val result = userService.txAdminAuthorship(event("Ghost", null), "TempBan", logger)

        assertSame(bot, result.author)
        assertEquals("N/A\n\nTxAdmin Author: Ghost", result.reason)
    }

    @Test
    fun `the detection is the first line of the reason`() {
        assertEquals("Invisible Explosion Detected", BanMassRevokeService.detectionOf(UserBan(reason = " Invisible Explosion Detected\n\nDurchgeführt vom AntiCheat")))
        assertEquals("—", BanMassRevokeService.detectionOf(UserBan(reason = null)))
        assertEquals(120, BanMassRevokeService.detectionOf(UserBan(reason = "x".repeat(200))).length)
    }
}
