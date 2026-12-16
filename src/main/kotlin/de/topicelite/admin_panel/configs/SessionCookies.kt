package de.topicelite.admin_panel.configs

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.settings.SettingCategory
import de.topicelite.admin_panel.settings.SettingKey
import de.topicelite.admin_panel.settings.SettingType
import de.topicelite.admin_panel.settings.SettingsService
import jakarta.servlet.ServletContext
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Value
import org.springframework.session.web.http.CookieSerializer
import org.springframework.session.web.http.DefaultCookieSerializer
import org.springframework.stereotype.Component
import org.springframework.web.context.ServletContextAware
import java.security.SecureRandom
import java.util.HexFormat

/**
 * Name of the session cookie of this installation.
 *
 * Browsers keep cookies per host name, not per port. With Spring Session's fixed default `SESSION`, two panels
 * under one host name (`localhost:8090` and `localhost:8093`, or two installations behind one domain) overwrite
 * each other's cookie and sign each other out on every click. So each installation picks its own name once,
 * `TE_SESSION_` and 8 random hex digits, and keeps it in `panel_setting` ([NAME]). Per panel database, not per
 * port or address: inside Docker every panel listens on 8080 and `panel.base-url` may still be empty, while two
 * instances that share one database share their sessions as well and therefore have to share the name.
 *
 * Set by hand, in this order: `server.servlet.session.cookie.name` (`SERVER_SERVLET_SESSION_COOKIE_NAME`), then
 * `panel.session-cookie` (`PANEL_SESSION_COOKIE`, the panel's own short name for it).
 */
object SessionCookieName {
    /** Spring Session's default, the name of every installation before this one. */
    const val LEGACY = "SESSION"
    private const val PREFIX = "TE_SESSION_"
    private val TOKEN = Regex("[A-Za-z0-9_-]{1,64}")
    private val random = SecureRandom()

    /**
     * The generated name. Deliberately **not** in the settings register: no form field, nobody needs to change
     * it on the settings page. The category is required by [SettingKey] but has no effect outside the register.
     */
    val NAME = SettingKey(
        key = "session.cookie-name",
        type = SettingType.Text,
        default = null,
        category = SettingCategory.OPERATIONS,
        validate = { if (TOKEN.matches(it)) null else UiMessage("setting.rule.cookie-name") },
    )

    /** Actor of the one audit line the generation writes. */
    const val ACTOR = "panel (session cookie)"

    fun generate(): String = PREFIX + HexFormat.of().formatHex(ByteArray(4).also(random::nextBytes))

    /** The stored name; on the first call of a new installation a generated one, stored for all later starts. */
    fun ensure(settings: SettingsService): String {
        settings.find(NAME)?.let { return it }
        val name = generate()
        settings.update(NAME, name, ACTOR)
        // Another instance on the same database may have been faster: its name is the one that stays
        return settings.find(NAME) ?: name
    }
}

/**
 * The session cookie with the name of [SessionCookieName]. Replaces the serializer `@EnableJdbcHttpSession` would
 * build and keeps everything else it takes from the servlet container (`server.servlet.session.cookie.*`: path,
 * domain, max-age; secure, HttpOnly and SameSite=Lax are Spring Session's defaults either way).
 *
 * Built on the first request, not at start: the name lives in the panel database, which Liquibase may still be
 * creating while the filters are set up.
 *
 * **Migration:** a browser that comes without the new cookie but with the old `SESSION` one is still recognised
 * through it, so an update does not sign anybody out. The panel never writes `SESSION` again; the next login sets the
 * new name, and the old cookie runs out by itself (max-age). A `SESSION` cookie of another panel on the same host
 * names a session this database does not know: it is ignored like any expired cookie.
 */
@Component
class PanelSessionCookieSerializer(
    private val settings: ObjectProvider<SettingsService>,
    @Value("\${panel.session-cookie:}") private val configuredName: String = "",
) : CookieSerializer, ServletContextAware {

    private val log = LoggerFactory.getLogger(PanelSessionCookieSerializer::class.java)

    private class Cookies(val name: String, val current: DefaultCookieSerializer, val legacy: DefaultCookieSerializer?)

    private var servletContext: ServletContext? = null

    @Volatile private var cookies: Cookies? = null

    override fun setServletContext(servletContext: ServletContext) {
        this.servletContext = servletContext
    }

    override fun readCookieValues(request: HttpServletRequest): List<String> {
        val cookies = cookies()
        val values = cookies.current.readCookieValues(request)
        if (values.isNotEmpty() || cookies.legacy == null) return values
        return cookies.legacy.readCookieValues(request)
    }

    override fun writeCookieValue(cookieValue: CookieSerializer.CookieValue) = cookies().current.writeCookieValue(cookieValue)

    /** The name the panel writes. */
    fun name(): String = cookies().name

    private fun cookies(): Cookies = cookies ?: synchronized(this) { cookies ?: build()?.also { cookies = it } ?: fallback() }

    private fun build(): Cookies? {
        val config = runCatching { servletContext?.sessionCookieConfig }.getOrNull()
        val name = config?.name?.takeIf { it.isNotBlank() }
            ?: configuredName.trim().takeIf { it.isNotEmpty() }
            ?: runCatching { SessionCookieName.ensure(settings.getObject()) }
                .onFailure { log.warn("Session cookie name not readable from the panel database, using {} for now: {}", SessionCookieName.LEGACY, it.message) }
                .getOrNull()
            ?: return null
        val legacy = if (name == SessionCookieName.LEGACY) null else serializer(SessionCookieName.LEGACY)
        log.info("Session cookie: {}", name)
        return Cookies(name, serializer(name), legacy)
    }

    /** Without the database (not reachable yet) the old name for this request; the next one tries again. */
    private fun fallback(): Cookies = Cookies(SessionCookieName.LEGACY, serializer(SessionCookieName.LEGACY), null)

    /** The same mapping `@EnableJdbcHttpSession` applies to its own serializer. */
    private fun serializer(name: String): DefaultCookieSerializer = DefaultCookieSerializer().apply {
        setCookieName(name)
        val config = runCatching { servletContext?.sessionCookieConfig }.getOrNull() ?: return@apply
        config.domain?.let { setDomainName(it) }
        config.path?.let { setCookiePath(it) }
        if (config.maxAge != -1) setCookieMaxAge(config.maxAge)
    }
}
