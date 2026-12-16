package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.anyDiscordId
import de.topicelite.admin_panel.discord.services.RoleService
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserWhitelist
import de.topicelite.admin_panel.repositories.UserWhitelistRepository
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.time.LocalDateTime
import kotlin.test.assertNull
import kotlin.test.assertSame

class UserWhitelistServiceTest {

    private val repository = mock(UserWhitelistRepository::class.java)
    private val roleService = mock(RoleService::class.java)
    private val service = UserWhitelistService(repository, roleService, mock(UserService::class.java))
    private val player = User(discordIdLong = 1)

    private fun entry(revoked: Boolean, day: Int) =
        UserWhitelist(affectedUser = player, timeStamp = LocalDateTime.of(2026, 12, day, 12, 0), revoked = revoked, id = day.toLong())

    @Test
    fun `the active whitelist is the newest one not revoked`() {
        val active = entry(revoked = false, day = 2)
        `when`(repository.findByAffectedUserOrderByTimeStampDesc(player))
            .thenReturn(mutableListOf(entry(revoked = true, day = 3), active, entry(revoked = false, day = 1)))

        assertSame(active, service.findActive(player))
    }

    @Test
    fun `a revoked whitelist is not active`() {
        `when`(repository.findByAffectedUserOrderByTimeStampDesc(player)).thenReturn(mutableListOf(entry(revoked = true, day = 1)))

        assertNull(service.findActive(player))
    }

    @Test
    fun `granting twice keeps the existing whitelist and does not touch Discord`() {
        val active = entry(revoked = false, day = 1)
        `when`(repository.findByAffectedUserOrderByTimeStampDesc(player)).thenReturn(mutableListOf(active))

        assertSame(active, service.addWhitelistToAffectedUser(player, User(discordIdLong = 2)))
        verify(roleService, never()).addWhitelistRoleToUser(anyDiscordId())
    }

    @Test
    fun `nothing is recorded when the bound role cannot be given`() {
        `when`(repository.findByAffectedUserOrderByTimeStampDesc(player)).thenReturn(mutableListOf())
        `when`(roleService.addWhitelistRoleToUser(DiscordId(1))).thenReturn(false)

        assertNull(service.addWhitelistToAffectedUser(player, User(discordIdLong = 2)))
        verify(repository, never()).save(org.mockito.ArgumentMatchers.any())
    }
}
