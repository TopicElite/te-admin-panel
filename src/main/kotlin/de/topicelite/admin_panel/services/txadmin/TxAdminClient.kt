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
 * HTTP-Sitzung bei **einem** txAdmin (8.1.1) — Login, CSRF-Token, automatisches Neu-Anmelden.
 * Die Web-API ist intern und undokumentiert.
 *
 * Kein Spring-Bean: [TxAdminService] hält je Server genau eine Instanz, damit sich Steuerung,
 * Restart-Plan und Socket.io **eine** Sitzung teilen.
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
                            // Die Legacy-Seiten leiten bei abgelaufener Sitzung nicht um, sondern
                            // liefern eine Logout-Seite — Redirects würden das nur verschleiern.
                            .setRedirectsEnabled(false)
                            .build()
                    )
                    // ⚠️ Cookies verwalten wir selbst (Session.cookie). Mit dem eingebauten Cookie-Speicher
                    // schickt der Client beim Neu-Login das ALTE Session-Cookie mit — txAdmin legt die neue
                    // Sitzung dann unter dieser ID ab und sendet kein Set-Cookie (sessSet in sessionMws.ts).
                    // Nach jedem txAdmin-Neustart hinge das Panel so in einer Login-Schleife.
                    .disableCookieManagement()
                    // ⚠️ Keine automatischen Wiederholungen: auf ein 429 („Too many attempts") wartet der
                    // Standard-Client sonst die Retry-After-Zeit ab — bis zu 15 Minuten, und solange hängt
                    // der aufrufende Request (die txAdmin-Seite lud dann gar nicht mehr).
                    .disableAutomaticRetries()
                    .build()
            )
        )
        .build()

    /**
     * Ergebnis einer Steuerungsaktion. [message] ist der Text fürs Protokoll (`tx_admin_action_log`, bleibt
     * deutsch bzw. txAdmins eigener Text), [ui] derselbe Text für die Oberfläche in der Sprache der Anfrage
     * (`null` = [message] unverändert zeigen, z. B. txAdmins eigene Meldung). Der Controller nimmt [text].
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

    /** Einmal angemeldet, bis txAdmin die Sitzung verwirft — dann wird neu eingeloggt. */
    @Volatile
    private var session: Session? = null

    val configured: Boolean
        get() = connection.isConfigured

    val baseUrl: String
        get() = connection.url

    private val notConfiguredMessage: String
        get() = "txAdmin-Zugang für ${connection.serverName} ist nicht eingerichtet (Einstellungen → Server)."

    private val notConfigured: UiMessage
        get() = UiMessage("txadmin.client.not-configured", connection.serverName)

    /** Session-Cookie für die Socket.io-Verbindung, die nur das Cookie prüft. */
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
     * POST auf eine API-Route, die mit einem Toast antwortet (`{type, msg}`).
     * [body] darf neben Texten auch Booleans enthalten (`setNextSkip`).
     */
    fun postAction(path: String, body: Map<String, Any>): ActionResult {
        if (!connection.isConfigured) return ActionResult(false, notConfiguredMessage, notConfigured)
        return try {
            toActionResult(withRelogin({ postJson(path, body, it) }, ::loggedOut))
        } catch (e: Exception) {
            logger.warn("txAdmin {} POST {} failed: {}", connection.serverKey, path, e.message)
            ActionResult(false, "${connection.serverName} nicht erreichbar: ${e.message}",
                UiMessage("txadmin.client.unreachable", connection.serverName, e.message ?: ""))
        }
    }

    /** GET auf eine API-Route (`apiAuthMw`, JSON). Wirft bei Verbindungsfehlern. */
    fun getApi(path: String): JsonNode {
        if (!connection.isConfigured) throw TxAdminException(notConfigured, notConfiguredMessage)
        return withRelogin({ getJson(path, it) }, ::loggedOut)
    }

    /**
     * GET auf eine Legacy-Seite (`webAuthMw`, HTML). Bei abgelaufener Sitzung liefert txAdmin keine
     * Umleitung, sondern eine kleine „User logged out"-Seite — daran wird es erkannt.
     */
    fun getLegacyPage(path: String): String {
        if (!connection.isConfigured) throw TxAdminException(notConfigured, notConfiguredMessage)
        return withRelogin({ getText(path, it) }) { it.contains("logoutNotice") }
    }

    /** Sitzung abgelaufen: txAdmin antwortet mit `logout=true` statt 401. */
    private fun loggedOut(json: JsonNode): Boolean = json.path("logout").asBoolean(false)

    /** Einmal mit der aktuellen Sitzung; hat txAdmin sie verworfen, einmal mit frischem Login. */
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
            .body(String::class.java) ?: throw IllegalStateException("Leere Antwort von txAdmin.")
        return mapper.readTree(response)
    }

    private fun getJson(path: String, s: Session): JsonNode =
        mapper.readTree(getText(path, s))

    private fun getText(path: String, s: Session): String =
        restClient.get()
            .uri("$baseUrl$path")
            .headers { h -> authHeaders(h, s) }
            .retrieve()
            .body(String::class.java) ?: throw IllegalStateException("Leere Antwort von txAdmin.")

    private fun authHeaders(h: HttpHeaders, s: Session) {
        h.set(HttpHeaders.COOKIE, s.cookie)
        h.set("x-txadmin-csrftoken", s.csrfToken)
    }

    private fun toActionResult(json: JsonNode): ActionResult {
        if (json.path("logout").asBoolean(false)) {
            val reason = json.path("reason").asText("")
            return ActionResult(false, "txAdmin hat die Anmeldung abgelehnt ($reason).", UiMessage("txadmin.client.rejected", reason))
        }
        // txAdmin antwortet mit {type: success|warning|error, msg: "..."}; ältere Routen mit {error}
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
            throw IllegalStateException("txAdmin-Login abgelehnt: $error")
        }
        val csrf = json.path("csrfToken").asText("")
        if (csrf.isBlank()) {
            throw IllegalStateException("txAdmin lieferte keinen CSRF-Token — Login unvollständig.")
        }
        // Frisch angelegte txAdmin-Passwörter sind als temporär markiert; damit schlägt jede
        // weitere Aktion fehl, bis sich der Account einmal im Browser neu gesetzt hat.
        if (json.path("isTempPassword").asBoolean(false)) {
            throw IllegalStateException(
                "Das txAdmin-Passwort ist noch als temporär markiert. Einmal im txAdmin einloggen " +
                    "und ein endgültiges Passwort setzen."
            )
        }

        val cookie = cookies.joinToString("; ") { it.substringBefore(';') }
        if (cookie.isBlank()) throw IllegalStateException("txAdmin lieferte kein Session-Cookie.")

        return Session(cookie, csrf, AccountRights.of(json))
    }

    /** txAdmin liefert Meldungen teils mit HTML (`<br>`) — für eine Flash-Message unbrauchbar. */
    private fun stripHtml(value: String): String =
        value.replace(HTML_TAG, " ").replace(WHITESPACE, " ").trim()

    private companion object {
        val CONNECT_TIMEOUT: Timeout = Timeout.ofSeconds(5)
        val RESPONSE_TIMEOUT: Timeout = Timeout.ofSeconds(15)
        val HTML_TAG = Regex("<[^>]*>")
        val WHITESPACE = Regex("\\s+")
    }
}
