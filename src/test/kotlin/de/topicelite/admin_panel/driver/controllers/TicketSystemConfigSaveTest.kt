package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.entities.TicketSystemConfig
import de.topicelite.admin_panel.discord.services.PanelMessageResult
import de.topicelite.admin_panel.discord.services.TicketCategoryService
import de.topicelite.admin_panel.discord.services.TicketConfigAuditTrail
import de.topicelite.admin_panel.discord.services.TicketSystemConfigService
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.PanelMessageSource
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.mockito.ArgumentMatchers.anyList
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockingDetails
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.security.core.Authentication
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Saving the system form of the ticket configuration stores, logs and at most updates — it never sends. */
class TicketSystemConfigSaveTest {

    private val login: DiscordOAuth2Service = mock(DiscordOAuth2Service::class.java)
    private val service: TicketSystemConfigService = mock(TicketSystemConfigService::class.java)
    private val categories: TicketCategoryService = mock(TicketCategoryService::class.java)
    private val audit: TicketConfigAuditTrail = mock(TicketConfigAuditTrail::class.java)
    private val authentication: Authentication = mock(Authentication::class.java)
    private val admin = WebUser(user = User(username = "Lead", discordIdLong = 100L), administratorGranted = true)

    private val controller = TicketSystemConfigController(
        login, service, categories, mock(FiveMApiService::class.java), PanelMessages(PanelMessageSource()), audit,
    )

    private fun save(channelId: Long?, title: String, existing: TicketSystemConfig?): Pair<TicketSystemConfig, RedirectAttributesModelMap> {
        `when`(login.getWebUser(authentication)).thenReturn(admin)
        `when`(service.getConfig()).thenReturn(existing)
        `when`(categories.getAllSorted()).thenReturn(emptyList())
        `when`(service.refreshPanelMessage(anyList())).thenReturn(PanelMessageResult.NO_MESSAGE)
        val redirect = RedirectAttributesModelMap()
        controller.saveConfig(channelId, 0L, title, "", "", "", "", null, authentication, redirect)
        // Read the saved entity from the recorded calls (a matcher would pass null into a Kotlin parameter).
        val saved = mockingDetails(service).invocations.single { it.method.name == "saveConfig" }.arguments[0] as TicketSystemConfig
        return saved to redirect
    }

    @Test
    fun `the first save stores the channel and sends nothing`() {
        val (stored, redirect) = save(channelId = 111L, title = "Tickets", existing = null)

        assertEquals(111L, stored.ticketChannelId)
        assertEquals(0L, stored.ticketMessageId)
        verify(service, never()).sendOrUpdateMessage(anyList())
        verify(service).refreshPanelMessage(anyList())
        assertTrue(redirect.flashAttributes["success"].toString().isNotBlank())
    }

    @Test
    fun `channel and title can be cleared again`() {
        val existing = TicketSystemConfig(ticketChannelId = 111L, ticketMessageId = 0L, embedTitle = "Tickets", embedDescription = "")
        val (stored, _) = save(channelId = null, title = "", existing = existing)

        assertEquals(0L, stored.ticketChannelId)
        assertEquals("", stored.embedTitle)
        verify(service, never()).sendOrUpdateMessage(anyList())
    }

    @Test
    fun `a new channel forgets the old message instead of posting a new one`() {
        val existing = TicketSystemConfig(ticketChannelId = 111L, ticketMessageId = 222L, embedTitle = "Tickets", embedDescription = "")
        val (stored, _) = save(channelId = 333L, title = "Tickets", existing = existing)

        assertEquals(333L, stored.ticketChannelId)
        assertEquals(0L, stored.ticketMessageId)
        verify(service, never()).sendOrUpdateMessage(anyList())
    }
}
