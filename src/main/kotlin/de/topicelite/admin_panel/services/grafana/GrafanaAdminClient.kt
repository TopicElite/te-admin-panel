package de.topicelite.admin_panel.services.grafana

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.configs.GrafanaConfig
import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.utils.connectionManagerWithConnectTimeout
import org.apache.hc.client5.http.config.RequestConfig
import org.apache.hc.client5.http.impl.classic.HttpClients
import org.apache.hc.core5.util.Timeout
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientResponseException
import org.springframework.web.util.UriComponentsBuilder
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.concurrent.TimeUnit

@Component
class GrafanaAdminClient(private val config: GrafanaConfig) {

    companion object {
        /**
         * Helper script for the account links (`scripts/grafana/te-grafana-link.sh`), started through sudo.
         * Fixed on purpose: a path from the settings would let any admin run any program as the panel user.
         */
        const val LINK_HELPER = "/usr/local/sbin/te-grafana-link"

        private const val CONNECT_TIMEOUT_SECONDS = 3L
        private const val RESPONSE_TIMEOUT_SECONDS = 8L
        private const val HELPER_TIMEOUT_SECONDS = 10L
        private const val HTTP_NOT_FOUND = 404
        private const val HTTP_SERVER_ERROR = 500
        private const val HTTP_GATEWAY_TIMEOUT = 504
        private const val ORG_PAGE_SIZE = 1000
        private const val FOLDER_PAGE_SIZE = 1000
        private const val DASHBOARD_PAGE_SIZE = 5000
        private const val USER_SEARCH_PAGE_SIZE = 50
        private const val LOKI_MAX_LINES = 1000
        private const val LOKI_LABEL_LOOKBACK = "720h"

        /** What Grafana reports as `lastSeenAtAge` for an account that never logged in. */
        private const val NEVER_SEEN_AGE = "10 years"
    }

    private val mapper = jacksonObjectMapper()

    private val restClient = RestClient.builder()
        .requestFactory(
            HttpComponentsClientHttpRequestFactory(
                HttpClients.custom()
                    .setConnectionManager(connectionManagerWithConnectTimeout(Timeout.ofSeconds(CONNECT_TIMEOUT_SECONDS)))
                    .setDefaultRequestConfig(
                        RequestConfig.custom()
                            .setResponseTimeout(Timeout.ofSeconds(RESPONSE_TIMEOUT_SECONDS))
                            .build()
                    )
                    .build()
            )
        )
        .build()

    private fun auth(): String =
        "Basic " + Base64.getEncoder().encodeToString(
            "${config.adminUser}:${config.adminPassword}".toByteArray(StandardCharsets.UTF_8)
        )

    /** `orgId` sets `X-Grafana-Org-Id`; the panel account must be a member of that organisation (admin in the ones it created). */
    private fun call(method: HttpMethod, path: String, body: Any? = null, orgId: Long? = null): JsonNode? {
        val uri = config.baseUrl.trimEnd('/') + path
        try {
            val spec = restClient.method(method)
                .uri(uri)
                .header(HttpHeaders.AUTHORIZATION, auth())
                .accept(MediaType.APPLICATION_JSON)
            if (orgId != null) spec.header("X-Grafana-Org-Id", orgId.toString())
            if (body != null) {
                spec.contentType(MediaType.APPLICATION_JSON).body(mapper.writeValueAsString(body))
            }
            val text = spec.retrieve().body(String::class.java)
            return if (text.isNullOrBlank()) null else mapper.readTree(text)
        } catch (e: RestClientResponseException) {
            throw apiException(e)
        }
    }

    private fun apiException(e: RestClientResponseException): GrafanaApiException {
        val msg = runCatching { mapper.readTree(e.responseBodyAsString).path("message").asText() }
            .getOrNull().orEmpty().ifBlank { e.statusText }
        return GrafanaApiException(e.statusCode.value(), msg)
    }

    private fun deleteIfPresent(path: String, orgId: Long? = null) {
        try {
            call(HttpMethod.DELETE, path, orgId = orgId)
        } catch (e: GrafanaApiException) {
            if (e.status != HTTP_NOT_FOUND) throw e
        }
    }

    private fun <T> nullIfMissing(block: () -> T?): T? = try {
        block()
    } catch (e: GrafanaApiException) {
        if (e.status == HTTP_NOT_FOUND) null else throw e
    }

    fun health(): Boolean = runCatching { call(HttpMethod.GET, "/api/health") != null }.getOrDefault(false)

    fun listOrgs(): List<GrafanaOrg> =
        call(HttpMethod.GET, "/api/orgs?perpage=$ORG_PAGE_SIZE")?.map { GrafanaOrg(it.path("id").asLong(), it.path("name").asText()) }
            ?.sortedBy { it.id }
            .orEmpty()

    private fun helper(vararg args: String): String {
        val process = ProcessBuilder(listOf("sudo", "-n", LINK_HELPER) + args).start()
        if (!process.waitFor(HELPER_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            throw GrafanaApiException(HTTP_GATEWAY_TIMEOUT, "Hilfsskript antwortet nicht")
        }
        val out = process.inputStream.bufferedReader().readText().trim()
        if (process.exitValue() != 0) {
            val err = process.errorStream.bufferedReader().readText().trim()
            throw GrafanaApiException(HTTP_SERVER_ERROR, err.ifBlank { "Hilfsskript fehlgeschlagen" })
        }
        return out
    }

    fun linkedUserId(discordId: DiscordId): Long? = helper("find", discordId.toString()).toLongOrNull()

    fun link(userId: Long, discordId: DiscordId) {
        helper("link", userId.toString(), discordId.toString())
    }

    fun findByDiscordId(discordId: DiscordId): GrafanaUser? {
        val id = linkedUserId(discordId) ?: return null
        val base = call(HttpMethod.GET, "/api/users/$id")?.let { toUser(it) } ?: return null
        val path = UriComponentsBuilder.fromPath("/api/users/search")
            .queryParam("perpage", USER_SEARCH_PAGE_SIZE)
            .queryParam("query", base.login)
            .build().toUriString()
        val seen = call(HttpMethod.GET, path)?.path("users")?.firstOrNull { it.path("id").asLong() == id }
        return if (seen != null) toUser(seen) else base
    }

    fun findByLogin(login: String): GrafanaUser? = nullIfMissing {
        val path = UriComponentsBuilder.fromPath("/api/users/lookup").queryParam("loginOrEmail", login).build().toUriString()
        call(HttpMethod.GET, path)?.let { toUser(it) }
    }

    private fun toUser(n: JsonNode) = GrafanaUser(
        id = n.path("id").asLong(),
        login = n.path("login").asText(),
        email = n.path("email").asText(),
        name = n.path("name").asText(),
        disabled = n.path("isDisabled").asBoolean(false),
        serverAdmin = n.path("isAdmin").asBoolean(false) || n.path("isGrafanaAdmin").asBoolean(false),
        lastSeenAge = n.path("lastSeenAtAge").asText("").takeUnless { it.isBlank() || it == NEVER_SEEN_AGE },
    )

    fun userOrgs(userId: Long): List<GrafanaOrgMembership> =
        call(HttpMethod.GET, "/api/users/$userId/orgs")
            ?.map { GrafanaOrgMembership(it.path("orgId").asLong(), it.path("name").asText(), it.path("role").asText()) }
            ?.sortedBy { it.orgId }
            .orEmpty()

    fun createUser(login: String, name: String, discordId: DiscordId, password: String, orgId: Long): Long =
        call(
            HttpMethod.POST, "/api/admin/users",
            mapOf("login" to login, "name" to name, "email" to discordId.toString(), "password" to password, "OrgId" to orgId)
        )?.path("id")?.asLong() ?: throw GrafanaApiException(HTTP_SERVER_ERROR, "Grafana hat keine ID zurückgegeben")

    fun addToOrg(orgId: Long, login: String, role: String) {
        call(HttpMethod.POST, "/api/orgs/$orgId/users", mapOf("loginOrEmail" to login, "role" to role))
    }

    fun setOrgRole(orgId: Long, userId: Long, role: String) {
        call(HttpMethod.PATCH, "/api/orgs/$orgId/users/$userId", mapOf("role" to role))
    }

    /**
     * ⚠️ Grafana deletes the whole account when this is its last organisation (admin API, orphaned users).
     * Callers check [userOrgs] first.
     */
    fun removeFromOrg(orgId: Long, userId: Long) {
        call(HttpMethod.DELETE, "/api/orgs/$orgId/users/$userId")
    }

    /** Through the helper: the API refuses to disable users with an external login. */
    fun disable(userId: Long) {
        helper("disable", userId.toString())
        runCatching { call(HttpMethod.POST, "/api/admin/users/$userId/logout") }
    }

    fun enable(userId: Long) {
        helper("enable", userId.toString())
    }

    fun delete(userId: Long) {
        call(HttpMethod.DELETE, "/api/admin/users/$userId")
    }

    fun userById(userId: Long): GrafanaUser? = nullIfMissing {
        call(HttpMethod.GET, "/api/users/$userId")?.let { toUser(it) }
    }

    fun createOrg(name: String): Long =
        call(HttpMethod.POST, "/api/orgs", mapOf("name" to name))?.path("orgId")?.asLong()?.takeIf { it > 0 }
            ?: throw GrafanaApiException(HTTP_SERVER_ERROR, "Grafana hat keine Organisations-ID zurückgegeben")

    fun deleteOrg(orgId: Long) = deleteIfPresent("/api/orgs/$orgId")

    fun renameOrg(orgId: Long, name: String) {
        call(HttpMethod.PUT, "/api/orgs/$orgId", mapOf("name" to name))
    }

    fun folderUids(orgId: Long): List<String> =
        call(HttpMethod.GET, "/api/folders?limit=$FOLDER_PAGE_SIZE", orgId = orgId)
            ?.map { it.path("uid").asText() }?.filter { it.isNotBlank() }.orEmpty()

    fun deleteFolder(orgId: Long, uid: String) = deleteIfPresent("/api/folders/$uid?forceDeleteRules=true", orgId)

    fun orgUsers(orgId: Long): List<GrafanaOrgUser> =
        call(HttpMethod.GET, "/api/orgs/$orgId/users")
            ?.map { GrafanaOrgUser(it.path("userId").asLong(), it.path("login").asText(), it.path("name").asText(), it.path("role").asText()) }
            .orEmpty()

    fun datasources(orgId: Long): List<GrafanaDatasource> =
        call(HttpMethod.GET, "/api/datasources", orgId = orgId)
            ?.map { GrafanaDatasource(it.path("uid").asText(), it.path("name").asText(), it.path("type").asText(), it.path("url").asText()) }
            .orEmpty()

    private fun lokiDatasourceBody(name: String, url: String, headerName: String, key: String) = mapOf(
        "name" to name,
        "type" to "loki",
        "access" to "proxy",
        "url" to url,
        "isDefault" to true,
        "jsonData" to mapOf("httpHeaderName1" to headerName, "maxLines" to LOKI_MAX_LINES),
        "secureJsonData" to mapOf("httpHeaderValue1" to key),
    )

    /** Returns the UID of the new filtered Loki datasource. Grafana stores the key encrypted. */
    fun createLokiDatasource(orgId: Long, name: String, url: String, headerName: String, key: String): String =
        call(HttpMethod.POST, "/api/datasources", lokiDatasourceBody(name, url, headerName, key), orgId)
            ?.path("datasource")?.path("uid")?.asText()?.takeIf { it.isNotBlank() }
            ?: throw GrafanaApiException(HTTP_SERVER_ERROR, "Grafana hat keine Datenquellen-UID zurückgegeben")

    fun updateLokiDatasource(orgId: Long, uid: String, name: String, url: String, headerName: String, key: String) {
        call(HttpMethod.PUT, "/api/datasources/uid/$uid", lokiDatasourceBody(name, url, headerName, key) + ("uid" to uid), orgId)
    }

    fun deleteDatasource(orgId: Long, uid: String) = deleteIfPresent("/api/datasources/uid/$uid", orgId)

    fun dashboards(orgId: Long, folderUid: String? = null): List<GrafanaDashboardRef> {
        val builder = UriComponentsBuilder.fromPath("/api/search").queryParam("type", "dash-db").queryParam("limit", DASHBOARD_PAGE_SIZE)
        if (folderUid != null) builder.queryParam("folderUIDs", folderUid)
        return call(HttpMethod.GET, builder.build().toUriString(), orgId = orgId)
            ?.map {
                GrafanaDashboardRef(it.path("uid").asText(), it.path("title").asText(),
                    it.path("folderUid").asText(""), it.path("folderTitle").asText("General"))
            }
            ?.sortedWith(compareBy({ it.folderTitle.lowercase() }, { it.title.lowercase() }))
            .orEmpty()
    }

    fun dashboard(orgId: Long, uid: String): JsonNode =
        call(HttpMethod.GET, "/api/dashboards/uid/$uid", orgId = orgId)?.path("dashboard")?.takeIf { it.isObject }
            ?: throw GrafanaApiException(HTTP_NOT_FOUND, "Dashboard $uid nicht gefunden")

    fun ensureFolder(orgId: Long, uid: String, title: String) {
        try {
            call(HttpMethod.GET, "/api/folders/$uid", orgId = orgId)
        } catch (e: GrafanaApiException) {
            if (e.status != HTTP_NOT_FOUND) throw e
            call(HttpMethod.POST, "/api/folders", mapOf("uid" to uid, "title" to title), orgId)
        }
    }

    fun saveDashboard(orgId: Long, dashboard: JsonNode, folderUid: String) {
        call(HttpMethod.POST, "/api/dashboards/db",
            mapOf("dashboard" to dashboard, "folderUid" to folderUid, "overwrite" to true, "message" to "Vom Admin-Panel übertragen"),
            orgId)
    }

    fun deleteDashboard(orgId: Long, uid: String) = deleteIfPresent("/api/dashboards/uid/$uid", orgId)

    /** Values of a label straight from Loki (loopback), for the choices of the log filter. Errors give an empty list. */
    fun lokiLabelValues(label: String, selector: String? = null): List<String> = runCatching {
        val query = if (selector != null) "&query=" + URLEncoder.encode(selector, StandardCharsets.UTF_8) else ""
        lokiData("/loki/api/v1/label/$label/values?since=$LOKI_LABEL_LOOKBACK$query")
            .map { it.asText() }.filter { it.isNotBlank() }.sorted()
    }.getOrDefault(emptyList())

    /** Label names in Loki; throws when Loki does not answer (connection test). */
    fun lokiLabels(): List<String> = lokiData("/loki/api/v1/labels").map { it.asText() }

    private fun lokiData(pathAndQuery: String): JsonNode {
        val uri = URI.create(config.lokiUrl.trimEnd('/') + pathAndQuery)
        val text = restClient.get().uri(uri).accept(MediaType.APPLICATION_JSON).retrieve().body(String::class.java)
        return mapper.readTree(text).path("data")
    }
}
