package de.topicelite.admin_panel.driver.controllers.api

import de.topicelite.admin_panel.discord.DiscordId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BridgeDiscordIdsTest {

    @Test
    fun `reads the id with and without the discord prefix`() {
        assertEquals(DiscordId(123456789012345678L), BridgeDiscordIds.parse("discord:123456789012345678"))
        assertEquals(DiscordId(123456789012345678L), BridgeDiscordIds.parse("123456789012345678"))
    }

    @Test
    fun `anything else is no id`() {
        assertNull(BridgeDiscordIds.parse(""))
        assertNull(BridgeDiscordIds.parse("discord:"))
        assertNull(BridgeDiscordIds.parse("license:abc"))
        assertNull(BridgeDiscordIds.parse(" discord:1"))
    }

    @Test
    fun `zero and negative numbers are no account`() {
        assertNull(BridgeDiscordIds.parse("discord:0"))
        assertNull(BridgeDiscordIds.parse("0"))
        assertNull(BridgeDiscordIds.parse("-5"))
    }
}
