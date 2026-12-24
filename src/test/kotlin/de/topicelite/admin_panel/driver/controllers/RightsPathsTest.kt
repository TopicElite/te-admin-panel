package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.configs.DeployConfig
import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.services.EmbedBuilderService
import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.discord.services.SentEmbedService
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.driver.controllers.api.DeployApiController
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.i18n.PanelMessageSource
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.SystemTexts
import de.topicelite.admin_panel.onboarding.SetupGuide
import de.topicelite.admin_panel.services.database.ChangelogEntryService
import de.topicelite.admin_panel.services.database.DeployRequestService
import de.topicelite.admin_panel.services.deploy.DeployRoutes
import de.topicelite.admin_panel.services.deploy.DeployTransferService
import de.topicelite.admin_panel.services.deploy.DeployTransferSseService
import de.topicelite.admin_panel.services.fivem.InventoryWorkflowService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.services.plane.PlaneDeploySyncService
import de.topicelite.admin_panel.services.plane.PlaneIssueSearchService
import de.topicelite.admin_panel.services.roadmap.RoadmapService
import de.topicelite.admin_panel.services.settings.QuickLinkService
import de.topicelite.admin_panel.services.update.UpdateCheckService
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.context.ApplicationEventPublisher
import org.springframework.security.authentication.TestingAuthenticationToken
import org.springframework.security.core.Authentication
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Rights paths that must answer correctly: a page without the right
 * of its data redirects like every other page, the deploy progress stream refuses with 403 before it opens, the
 * file browser without a server answers 400.
 */
class RightsPathsTest {
    private val login: DiscordOAuth2Service = mock(DiscordOAuth2Service::class.java)
    private val authentication = TestingAuthenticationToken("user", "password")
    private val sse: DeployTransferSseService = mock(DeployTransferSseService::class.java)
    private val routes: DeployRoutes = mock(DeployRoutes::class.java)
    private val messages = PanelMessages(PanelMessageSource())

    private val nobody = WebUser(user = User(username = "Nobody"))

    /** A "partial rights" user: player pages and deploy requests, but not managing them. */
    private val partial = WebUser(
        user = User(username = "Partial"),
        permissions = WebUserPermissions(canViewUser = true, canCreateDeployRequest = true),
    )
    private val manager = WebUser(
        user = User(username = "Manager"),
        permissions = WebUserPermissions(canViewUser = true, canCreateDeployRequest = true, canManageDeployRequests = true),
    )

    private val mvc: MockMvc = MockMvcBuilders.standaloneSetup(
        DashboardController(
            login, mock(QuickLinkService::class.java), mock(SetupGuide::class.java), mock(UpdateCheckService::class.java),
            mock(de.topicelite.admin_panel.services.update.ResourceUpdateNotices::class.java),
            de.topicelite.admin_panel.services.fivem.BridgeRefusals(), mock(de.topicelite.admin_panel.gameserver.GameServerService::class.java),
            mock(de.topicelite.admin_panel.modules.ModuleService::class.java),
            de.topicelite.admin_panel.services.update.PanelInstallation("", "", ""),
            mock(de.topicelite.admin_panel.services.update.PanelSelfUpdateService::class.java),
        ),
        DeployController(
            login, mock(DeployRequestService::class.java), mock(DeployTransferService::class.java), sse,
            mock(NotificationService::class.java), mock(InventoryWorkflowService::class.java),
            mock(ApplicationEventPublisher::class.java), mock(PlaneDeploySyncService::class.java), mock(PlaneConfig::class.java),
            mock(ChangelogEntryService::class.java), routes, mock(DeployConfig::class.java), messages,
        ),
        DeployApiController(
            login, mock(DeployRequestService::class.java), mock(DeployTransferService::class.java), routes,
            mock(EmbedBuilderService::class.java), mock(SentEmbedService::class.java), mock(DiscordBindingService::class.java),
            mock(DiscordTemplateService::class.java), mock(PlaneIssueSearchService::class.java),
            mock(PlaneDeploySyncService::class.java), mock(RoadmapService::class.java), mock(ChangelogEntryService::class.java),
            messages, mock(SystemTexts::class.java),
        ),
    ).build()

    private fun loggedInAs(webUser: WebUser) {
        `when`(login.getWebUser(authentication as Authentication)).thenReturn(webUser)
    }

    private fun perform(request: MockHttpServletRequestBuilder) =
        mvc.perform(request.principal(authentication).locale(Locale.ENGLISH)).andReturn()

    @Test
    fun `the id pages of the dashboard redirect without the right of their data (CR-004 to CR-007)`() {
        loggedInAs(nobody)
        listOf("/dashboard/multipleids", "/dashboard/sharedids").forEach {
            assertEquals(NO_PERMISSION, perform(get(it)).modelAndView!!.viewName, it)
        }
    }

    @Test
    fun `the id pages of the dashboard open with the right`() {
        loggedInAs(partial)
        assertEquals("dashboard/multiple_ids", perform(get("/dashboard/multipleids")).modelAndView!!.viewName)
        assertEquals("dashboard/shared_ids", perform(get("/dashboard/sharedids")).modelAndView!!.viewName)
    }

    @Test
    fun `the deploy progress stream refuses without the right before it opens (CR-002)`() {
        listOf(nobody, partial).forEach { user ->
            loggedInAs(user)
            val result = perform(get("/deploy/7/progress"))
            assertEquals(403, result.response.status, user.user.username)
            assertTrue(!result.request.isAsyncStarted, "no stream for ${user.user.username}")
        }
        verify(sse, never()).subscribe(anyLong(), anyBoolean())
    }

    @Test
    fun `the deploy progress stream opens for managers`() {
        loggedInAs(manager)
        `when`(sse.subscribe(7L, false)).thenReturn(SseEmitter())
        val result = perform(get("/deploy/7/progress"))
        assertEquals(200, result.response.status)
        assertTrue(result.request.isAsyncStarted)
        verify(sse).subscribe(7L, false)
    }

    @Test
    fun `the file browser without a server answers 400 with the reason (CR-001)`() {
        loggedInAs(partial)
        listOf("/api/deploy/browse", "/api/deploy/browse?server=", "/api/deploy/browse?server=not%20a%20key").forEach {
            val response = perform(get(it)).response
            assertEquals(400, response.status, it)
            assertContains(response.contentAsString, "\"error\"", message = it)
        }
    }

    @Test
    fun `the file browser keeps 503 for a server without file access and 403 without the right`() {
        loggedInAs(partial)
        `when`(routes.find(ServerKey("workshop"))).thenReturn(null)
        assertEquals(503, perform(get("/api/deploy/browse?server=workshop")).response.status)

        loggedInAs(nobody)
        assertEquals(403, perform(get("/api/deploy/browse")).response.status)
    }
}
