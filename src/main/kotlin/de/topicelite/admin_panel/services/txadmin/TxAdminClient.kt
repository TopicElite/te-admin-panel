package de.topicelite.admin_panel.services.txadmin

import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.gameserver.TxAdminConnection
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.utils.connectionManagerWithConnectTimeout
import org.apache.hc.client5.http.config.RequestConfig
import org.apache.hc.client5.http.impl.classic.HttpClients
import org.apache.hc.core5.util.Timeout
import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory
import org.springframework.web.client.RestClient

/**
 * HTTP session with **one** txAdmin (8.1.1): login, CSRF token, automatic re-login. The web API is internal
 * and undocumented.
 *
 * Not a Spring bean: [TxAdminService] holds exactly one instance per server so that control, restart
 * schedule and Socket.io share **one** session.
 */
class TxAdminClient(
    val connection: TxAdminConnection,
) {
    private val logger = LoggerFactory.getLogger(TxAdminClient::class.java)
    private val mapper = jacksonObjectMapper()

    private val restClient = RestClient.builder()
        .requestFactory(
            HttpComponentsClientHttpRequestFactory(
                HttpClients.custom()
                    .setConnectionManager(connectionManagerWithConnectTimeout(CONNECT_TIMEOUT))
                    .setDefaultRequestConfig(
                        RequestConfig.custom()
                            .setResponseTimeout(RESPONSE_TIMEOUT)
                            // Legacy pages do not redirect on an expired session but return a logout page;
                            // following redirects would only hide that.
                            .setRedirectsEnabled(false)
                            .build()
                    )
                    // Cookies are managed by hand (Session.cookie). With the built-in cookie store the client sends the OLD
                    // session cookie on re-login; txAdmin then stores the new session under that ID and sends no Set-Cookie
                    // (sessSet in sessionMws.ts), so the panel would loop on login after every txAdmin restart.
                    .disableCookieManagement()
                    // No automatic retries: on a 429 ("Too many attempts") the default client waits for Retry-After,
                    // up to 15 minutes, blocking the calling request meanwhile.
                    .disableAutomaticRetries()
                    .build()
            )
        )
        .build()

    /**
     * Result of a control action. [message] is the text for the action log (`tx_admin_action_log`, German or
     * txAdmin's own text), [ui] the same text for the page in the request's language (`null` = show [message]
     * as is, e.g. txAdmin's own reply). The controller uses [text].
     */
    data class ActionResult(
        val success: Boolean,
        val message: String,
        @get:JsonIgnore val ui: UiMessage? = null,
    ) {
        /** [message] is txAdmin's own reply (its language, not the panel's) — shown set apart, never glued to a panel text. */
        @get:JsonIgnore
        val isTxAdminReply: Boolean
            get() = ui?.key == REPLY_KEY

        companion object {
            const val REPLY_KEY = "txadmin.client.reply"
        }
    }

    private data class Session(val cookie: String, val csrfToken: String, val rights: AccountRights)

    /**
     * Rights of the panel's txAdmin account, as txAdmin names them in its login reply (`permissions`,
     * `isMaster`). [permissions] `null` = txAdmin did not name them (older version): then nothing is known.
     */
    data class AccountRights(val master: Boolean, val permissions: Set<String>?) {
        /** `true`/`false` like txAdmin's own check (master or `all_permissions` may everything), `null` = unknown. */
        fun allows(permission: String): Boolean? = when {
            master -> true
            permissions == null -> null
            else -> ALL_PERMISSIONS in permissions || permission in permissions
        }

        companion object {
            const val ALL_PERMISSIONS = "all_permissions"

            fun of(json: JsonNode): AccountRights {
                val list = json.path("permissions")
                return AccountRights(
                    master = json.path("isMaster").asBoolean(false),
                    permissions = if (list.isArray) list.mapNotNull { it.asText(null) }.toSet() else null,
                )
            }
        }
    }

    /** Logged in once until txAdmin drops the session, then logs in again. */
    @Volatile
    private var session: Session? = null

    val configured: Boolean
        get() = connection.isConfigured

    val baseUrl: String
        get() = connection.url

    private val notConfiguredMessage: String
        get() = "txAdmin access for ${connection.serverName} is not set up."

    private val notConfigured: UiMessage
        get() = UiMessage("txadmin.client.not-configured", connection.serverName)

    /** Session cookie for the Socket.io connection, which checks only the cookie. */
    fun sessionCookie(): String = login().cookie

    fun invalidate() {
        session = null
    }

    /**
     * May the panel's account do [permission] (e.g. `console.write`)? Read from the login reply; [fresh]
     * logs in anew first, so a right changed in txAdmin since the last login counts. `null` = txAdmin
     * did not say. Throws when txAdmin cannot be reached.
     */
    fun allows(permission: String, fresh: Boolean = false): Boolean? {
        if (fresh) invalidate()
        return login().rights.allows(permission)
    }

    /**
     * POST to an API route that answers with a toast (`{type, msg}`). [body] may hold booleans besides
     * strings (`setNextSkip`).
     */
    fun postAction(path: String, body: Map<String, Any>): ActionResult {
        if (!connection.isConfigured) return ActionResult(false, notConfiguredMessage, notConfigured)
        return try {
            toActionResult(withRelogin({ postJson(path, body, it) }, ::loggedOut))
        } catch (e: TxAdminException) {
            logger.warn("txAdmin {} POST {} failed: {}", connection.serverKey, path, e.message)
            ActionResult(false, e.message.orEmpty(), e.ui)
        } catch (e: Exception) {
            logger.warn("txAdmin {} POST {} failed: {}", connection.serverKey, path, e.message)
            ActionResult(false, "${connection.serverName} nicht erreichbar: ${e.message}",
                UiMessage("txadmin.client.unreachable", connection.serverName, e.message ?: ""))
        }
    }

    /** GET on an API route (`apiAuthMw`, JSON). Throws on connection errors. */
    fun getApi(path: String): JsonNode {
        if (!connection.isConfigured) throw TxAdminException(notConfigured, notConfiguredMessage)
        return withRelogin({ getJson(path, it) }, ::loggedOut)
    }

    /**
     * GET on a legacy page (`webAuthMw`, HTML). On an expired session txAdmin does not redirect but returns a
     * small "User logged out" page, which is how it is detected.
     */
    fun getLegacyPage(path: String): String {
        if (!connection.isConfigured) throw TxAdminException(notConfigured, notConfiguredMessage)
        return withRelogin({ getText(path, it) }) { it.contains("logoutNotice") }
    }

    /** Session expired: txAdmin answers with `logout=true` instead of 401. */
    private fun loggedOut(json: JsonNode): Boolean = json.path("logout").asBoolean(false)

    /** Once with the current session; if txAdmin dropped it, once more with a fresh login. */
    private fun <T> withRelogin(fetch: (Session) -> T, loggedOut: (T) -> Boolean): T {
        val first = fetch(login())
        if (!loggedOut(first)) return first
        invalidate()
        return fetch(login())
    }

    private fun postJson(path: String, body: Map<String, Any>, s: Session): JsonNode {
        val response = restClient.post()
            .uri("$baseUrl$path")
            .headers { h -> authHeaders(h, s); h.contentType = MediaType.APPLICATION_JSON }
            .body(body)
            .retrieve()
            .body(String::class.java) ?: throw TxAdminException(UiMessage("txadmin.client.empty-reply"), "Empty reply from txAdmin.")
        return mapper.readTree(response)
    }

    private fun getJson(path: String, s: Session): JsonNode =
        mapper.readTree(getText(path, s))

    private fun getText(path: String, s: Session): String =
        restClient.get()
            .uri("$baseUrl$path")
            .headers { h -> authHeaders(h, s) }
            .retrieve()
            .body(String::class.java) ?: throw TxAdminException(UiMessage("txadmin.client.empty-reply"), "Empty reply from txAdmin.")

    private fun authHeaders(h: HttpHeaders, s: Session) {
        h.set(HttpHeaders.COOKIE, s.cookie)
        h.set("x-txadmin-csrftoken", s.csrfToken)
    }

    private fun toActionResult(json: JsonNode): ActionResult {
        if (json.path("logout").asBoolean(false)) {
            val reason = json.path("reason").asText("")
            return ActionResult(false, "txAdmin hat die Anmeldung abgelehnt ($reason).", UiMessage("txadmin.client.rejected", reason))
        }
        // txAdmin answers {type: success|warning|error, msg: "..."}; older routes {error}
        val type = json.path("type").asText("")
        val error = json.path("error").asText("")
        val msg = json.path("msg").asText("").ifBlank { error }
        val success = type != "error" && (type.isNotBlank() || error.isBlank())
        if (msg.isBlank()) return ActionResult(success, "txAdmin hat die Aktion ausgeführt.", UiMessage("txadmin.client.done"))
        val reply = stripHtml(msg)
        return ActionResult(success, reply, UiMessage(ActionResult.REPLY_KEY, reply))
    }

    @Synchronized
    private fun login(): Session {
        session?.let { return it }

        val response = restClient.post()
            .uri("$baseUrl/auth/password")
            .contentType(MediaType.APPLICATION_JSON)
            .body(mapOf("username" to connection.user, "password" to connection.password))
            .exchange { _, res ->
                val text = res.body.bufferedReader().readText()
                val cookies = res.headers[HttpHeaders.SET_COOKIE].orEmpty()
                text to cookies
            }

        val (text, cookies) = response
        return sessionFrom(mapper.readTree(text), cookies).also { session = it }
    }

    private fun sessionFrom(json: JsonNode, cookies: List<String>): Session {
        val error = json.path("error").asText("")
        if (error.isNotBlank()) {
            throw TxAdminException(UiMessage("txadmin.client.login-refused", error), "txAdmin refused the login: $error")
        }
        val csrf = json.path("csrfToken").asText("")
        if (csrf.isBlank()) {
            throw TxAdminException(UiMessage("txadmin.client.no-csrf"), "txAdmin returned no CSRF token, the login is incomplete.")
        }
        // Freshly created txAdmin passwords are marked temporary; every further action fails
        // until the account has reset its password once in the browser.
        if (json.path("isTempPassword").asBoolean(false)) {
            throw TxAdminException(
                UiMessage("txadmin.client.temp-password"),
                "The txAdmin password is still marked as temporary. Log into txAdmin once and set a final password.",
            )
        }

        val cookie = cookies.joinToString("; ") { it.substringBefore(';') }
        if (cookie.isBlank()) throw TxAdminException(UiMessage("txadmin.client.no-cookie"), "txAdmin returned no session cookie.")

        return Session(cookie, csrf, AccountRights.of(json))
    }

    /** txAdmin sometimes returns messages with HTML (`<br>`), unusable for a flash message. */
    private fun stripHtml(value: String): String =
        value.replace(HTML_TAG, " ").replace(WHITESPACE, " ").trim()

    private companion object {
        val CONNECT_TIMEOUT: Timeout = Timeout.ofSeconds(5)
        val RESPONSE_TIMEOUT: Timeout = Timeout.ofSeconds(15)
        val HTML_TAG = Regex("<[^>]*>")
        val WHITESPACE = Regex("\\s+")
    }
}
