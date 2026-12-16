package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.driver.handler.GlobalExceptionHandler
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.services.database.UserBanService
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.UserTempBanService
import de.topicelite.admin_panel.services.database.UserWarnService
import de.topicelite.admin_panel.services.database.UserWhitelistService
import de.topicelite.admin_panel.services.fivem.FiveMApiService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.security.authentication.TestingAuthenticationToken
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.multipart.MultipartFile
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Hand-made requests that leave out a field the form always sends (blackbox run 15.12.2026, P-001, P-004): the route
 * answers like for an empty field — the rights check first, then its error banner — or with 400, never with a 500.
 */
class MissingParametersTest {
    private val login: DiscordOAuth2Service = mock(DiscordOAuth2Service::class.java)
    private val authentication = TestingAuthenticationToken("user", "password")

    private val nobody = WebUser(user = User(username = "Nobody"))
    private val revoker = WebUser(
        user = User(username = "Revoker"),
        permissions = WebUserPermissions(
            canRevokeWarn = true, canRevokeTempBan = true, canRevokeBan = true, canRevokeWhitelist = true, canKickFiveMPlayer = true,
        ),
    )

    private val mvc: MockMvc = MockMvcBuilders.standaloneSetup(
        UserSanctionController(
            mock(UserService::class.java), mock(UserWarnService::class.java), mock(UserTempBanService::class.java),
            mock(UserBanService::class.java), mock(UserWhitelistService::class.java), login,
            mock(FiveMApiService::class.java), mock(NotificationService::class.java),
        ),
        UploadRoute(),
    ).setControllerAdvice(GlobalExceptionHandler()).build()

    private fun loggedInAs(webUser: WebUser) {
        `when`(login.getWebUser(authentication as Authentication)).thenReturn(webUser)
    }

    private fun perform(request: MockHttpServletRequestBuilder) =
        mvc.perform(request.principal(authentication).locale(Locale.ENGLISH)).andReturn()

    private val revokes = mapOf(
        "/user/1/warn/5/revoke" to "RevokeWarn",
        "/user/1/tempban/5/revoke?dependent=false" to "RevokeTempBan",
        "/user/1/ban/5/revoke?dependent=false" to "RevokeBan",
        "/user/1/whitelist/5/revoke" to "RevokeWhitelist",
    )

    @Test
    fun `a revoke without a reason is refused by the rights check first`() {
        loggedInAs(nobody)
        revokes.forEach { (path, action) ->
            val result = perform(post(path))
            assertEquals("redirect:/user/1/view?noPermissionFor$action", result.modelAndView?.viewName, path)
        }
    }

    @Test
    fun `a revoke without a reason shows the error banner, not a 500`() {
        loggedInAs(revoker)
        revokes.forEach { (path, action) ->
            val result = perform(post(path))
            assertEquals("redirect:/user/1/view?error$action", result.modelAndView?.viewName, path)
        }
    }

    @Test
    fun `a kick without a reason is sent like an empty reason`() {
        loggedInAs(revoker)
        val result = perform(post("/user/1/fivem/player/kick"))
        assertEquals("redirect:/user/1/view?errorKickFiveMPlayer", result.modelAndView?.viewName)
    }

    @Test
    fun `an upload route reached without a multipart body answers 400`() {
        val result = perform(get("/upload-test"))
        assertEquals(400, result.response.status)
        assertEquals(GlobalExceptionHandler.NO_FILE_SENT, result.response.errorMessage)
    }

    @Controller
    class UploadRoute {
        @GetMapping("/upload-test")
        fun upload(@RequestParam("file") file: MultipartFile): String = "redirect:/import?size=${file.size}"
    }
}
