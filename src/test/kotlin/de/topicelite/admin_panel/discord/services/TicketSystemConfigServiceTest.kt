package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.entities.TicketSystemConfig
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.repositories.TicketSystemConfigRepository
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel
import net.dv8tion.jda.api.exceptions.ErrorResponseException
import net.dv8tion.jda.api.requests.ErrorResponse
import net.dv8tion.jda.api.requests.restaction.MessageEditAction
import net.dv8tion.jda.api.utils.messages.MessageEditData
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Saving the ticket configuration or a category never posts a new ticket message: only the explicit button
 * ([TicketSystemConfigService.sendOrUpdateMessage]) does.
 */
class TicketSystemConfigServiceTest {

    private val repository: TicketSystemConfigRepository = mock(TicketSystemConfigRepository::class.java)
    private val gateway: DiscordGateway = mock(DiscordGateway::class.java)
    private val service = TicketSystemConfigService(repository, gateway)

    private fun config(channelId: Long, messageId: Long) =
        TicketSystemConfig(ticketChannelId = channelId, ticketMessageId = messageId, embedTitle = "Tickets", embedDescription = "")

    private fun stored(config: TicketSystemConfig?) {
        `when`(repository.findAll()).thenReturn(listOfNotNull(config))
        `when`(gateway.sendsToDiscord()).thenReturn(true)
    }

    @Test
    fun `refresh without a stored message sends nothing and does not touch Discord`() {
        stored(config(channelId = 111L, messageId = 0L))

        assertEquals(PanelMessageResult.NO_MESSAGE, service.refreshPanelMessage(emptyList()))
        verify(gateway, never()).requireGuild()
    }

    @Test
    fun `refresh without a channel or configuration has no message`() {
        stored(config(channelId = 0L, messageId = 0L))
        assertEquals(PanelMessageResult.NO_CHANNEL, service.refreshPanelMessage(emptyList()))

        stored(null)
        assertEquals(PanelMessageResult.NO_CHANNEL, service.refreshPanelMessage(emptyList()))
        verify(gateway, never()).requireGuild()
    }

    @Test
    fun `an instance that does not send leaves Discord alone`() {
        `when`(repository.findAll()).thenReturn(listOf(config(111L, 222L)))
        `when`(gateway.sendsToDiscord()).thenReturn(false)

        assertEquals(PanelMessageResult.NOT_SENDING, service.refreshPanelMessage(emptyList()))
        assertEquals(PanelMessageResult.NOT_SENDING, service.sendOrUpdateMessage(emptyList()).result)
        verify(gateway, never()).requireGuild()
    }

    @Test
    fun `the send button without a channel sends nothing`() {
        stored(config(channelId = 0L, messageId = 0L))

        assertEquals(PanelMessageResult.NO_CHANNEL, service.sendOrUpdateMessage(emptyList()).result)
        verify(gateway, never()).requireGuild()
    }

    @Test
    fun `refresh never throws when Discord is unreachable`() {
        stored(config(111L, 222L))
        `when`(gateway.requireGuild()).thenThrow(IllegalStateException("not connected"))

        assertEquals(PanelMessageResult.FAILED, service.refreshPanelMessage(emptyList()))
    }

    @Test
    fun `a message deleted in Discord is forgotten on refresh, not sent anew`() {
        val config = config(111L, 222L)
        stored(config)
        val guild = mock(Guild::class.java)
        val channel = mock(TextChannel::class.java)
        val edit = mock(MessageEditAction::class.java)
        val gone = mock(ErrorResponseException::class.java)
        `when`(gone.errorResponse).thenReturn(ErrorResponse.UNKNOWN_MESSAGE)
        `when`(gateway.requireGuild()).thenReturn(guild)
        `when`(guild.getTextChannelById(111L)).thenReturn(channel)
        `when`(channel.editMessageById(anyLong(), any(MessageEditData::class.java))).thenReturn(edit)
        `when`(edit.complete()).thenThrow(gone)
        // saveConfig returns the saved entity; a bare mock would return null into a non-null Kotlin return.
        `when`(repository.save(any(TicketSystemConfig::class.java))).thenAnswer { it.arguments[0] }

        assertEquals(PanelMessageResult.MESSAGE_GONE, service.refreshPanelMessage(emptyList()))
        assertEquals(0L, config.ticketMessageId)
        verify(channel, never()).sendMessage(any(String::class.java))
    }

    @Test
    fun `every result has its own text key`() {
        assertEquals("discord-admin.ticket.message.no-message", PanelMessageResult.NO_MESSAGE.messageKey)
        assertEquals("discord-admin.ticket.message.message-gone", PanelMessageResult.MESSAGE_GONE.messageKey)
    }
}
