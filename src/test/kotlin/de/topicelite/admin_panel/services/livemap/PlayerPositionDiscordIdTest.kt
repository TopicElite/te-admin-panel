package de.topicelite.admin_panel.services.livemap

import de.topicelite.admin_panel.models.PlayerPosition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlayerPositionDiscordIdTest {

    private fun pos(discordId: String?) = PlayerPosition(playerId = 1L, discordId = discordId, worldX = 0.0, worldY = 0.0, heading = null)

    @Test
    fun `prefix is cut off`() {
        assertEquals(123L, pos("discord:123").discordIdLong())
        assertEquals(123L, pos("123").discordIdLong())
    }

    @Test
    fun `missing or unreadable IDs give null`() {
        assertNull(pos(null).discordIdLong())
        assertNull(pos("discord:").discordIdLong())
        assertNull(pos("license:abc").discordIdLong())
    }
}
