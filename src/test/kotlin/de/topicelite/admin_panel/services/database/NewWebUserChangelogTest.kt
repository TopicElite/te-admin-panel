package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.services.DiscordUserService
import de.topicelite.admin_panel.entities.Changelog
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.repositories.ChangelogRepository
import de.topicelite.admin_panel.repositories.SecurityWhitelistRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.apitoken.ApiTokenService
import de.topicelite.admin_panel.services.grafana.GrafanaAccessService
import de.topicelite.admin_panel.services.login.SessionKillService
import de.topicelite.admin_panel.services.settings.MemberAuditTrail
import de.topicelite.admin_panel.services.support.SupportActivityService
import de.topicelite.admin_panel.sso.SsoTeamMembers
import org.mockito.Mockito.mock
import java.lang.reflect.Proxy
import java.util.Optional
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A new panel account starts behind the newest changelog entry: the first login of a fresh installation (whose
 * release notes were added at the start) and of a new team member shows no "new changes" popup. Entries added
 * after the account was created are still new for it.
 */
class NewWebUserChangelogTest {

    private var newest: Long? = null
    private val saved = mutableListOf<WebUser>()

    private val webUsers = fake<WebUserRepository> { method, args ->
        when (method) {
            "findByUser" -> Optional.empty<WebUser>()
            "save" -> (args[0] as WebUser).also { it.id = it.id ?: (saved.size + 1).toLong(); saved += it }
            else -> error("unexpected $method")
        }
    }

    private val changelogs = fake<ChangelogRepository> { method, _ ->
        when (method) {
            "findTopByOrderByIdDesc" -> newest?.let { Changelog(title = "Release", id = it) }
            else -> error("unexpected $method")
        }
    }

    private val service = WebUserService(
        webUsers,
        mock(DiscordUserService::class.java),
        mock(UserService::class.java),
        mock(SupportActivityService::class.java),
        mock(SecurityWhitelistRepository::class.java),
        mock(SessionKillService::class.java),
        mock(ApiTokenService::class.java),
        mock(GrafanaAccessService::class.java),
        mock(DiscordBindingService::class.java),
        mock(SsoTeamMembers::class.java),
        mock(MemberAuditTrail::class.java),
        changelogs,
    )

    // Discord id 0 is no account id: the permission check skips the Discord lookup and returns the account as saved.
    private fun firstLogin(): WebUser = service.checkAndGetWebUserByUser(User(username = "owner", discordIdLong = 0L))

    @Test
    fun `a new account has already seen every existing entry`() {
        newest = 7
        assertEquals(7, firstLogin().lastSeenChangelogId)
    }

    @Test
    fun `without any entry the account starts at zero, so the first later entry is new`() {
        newest = null
        assertEquals(0, firstLogin().lastSeenChangelogId)
    }

    private inline fun <reified T : Any> fake(crossinline answer: (String, Array<Any?>) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            when (method.name) {
                "toString" -> "fake ${T::class.simpleName}"
                "hashCode" -> 0
                "equals" -> false
                else -> answer(method.name, args ?: emptyArray())
            }
        } as T
}
