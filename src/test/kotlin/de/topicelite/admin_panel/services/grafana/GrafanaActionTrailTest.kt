package de.topicelite.admin_panel.services.grafana

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.entities.GrafanaActionLog
import de.topicelite.admin_panel.enums.GrafanaActionType
import de.topicelite.admin_panel.repositories.GrafanaActionLogRepository
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import kotlin.test.Test
import kotlin.test.assertEquals

/** The protocol keeps its column as a number: the member's Discord id, or 0 for an action without a member. */
class GrafanaActionTrailTest {

    private val repository = mock(GrafanaActionLogRepository::class.java)
    private val trail = GrafanaActionTrail(repository, "team.grafana")

    @Test
    fun `Aktion eines Mitglieds speichert seine Discord-ID`() {
        trail.write(DiscordId(42), GrafanaActionType.DISABLE, "", null)
        assertEquals(42L, saved().discordIdLong)
    }

    @Test
    fun `Aktion ohne Mitglied speichert 0 wie bisher`() {
        trail.write(null, GrafanaActionType.GROUP_CREATE, "", null, logGroupId = 7)
        val log = saved()
        assertEquals(GrafanaActionTrail.NO_MEMBER, log.discordIdLong)
        assertEquals(7L, log.logGroupId)
    }

    private fun saved(): GrafanaActionLog {
        val captor = ArgumentCaptor.forClass(GrafanaActionLog::class.java)
        verify(repository).save(captor.capture())
        return captor.value
    }
}
