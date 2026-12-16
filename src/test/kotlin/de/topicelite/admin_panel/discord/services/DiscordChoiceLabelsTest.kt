package de.topicelite.admin_panel.discord.services

import kotlin.test.Test
import kotlin.test.assertEquals

/** Channels and categories are named the same way in every select, a category never looks like a channel. */
class DiscordChoiceLabelsTest {

    @Test
    fun `channels with and without a category`() {
        assertEquals("#tickets · Support", DiscordChoiceLabels.textChannel("tickets", "Support"))
        assertEquals("#general", DiscordChoiceLabels.textChannel("general", null))
        assertEquals("🔊 Waiting room · Support", DiscordChoiceLabels.voiceChannel("Waiting room", "Support"))
    }

    @Test
    fun `categories carry the folder mark`() {
        assertEquals("📁 Text channels", DiscordChoiceLabels.category("Text channels"))
    }
}
