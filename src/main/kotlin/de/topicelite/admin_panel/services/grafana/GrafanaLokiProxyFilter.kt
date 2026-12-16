package de.topicelite.admin_panel.services.grafana

import de.topicelite.admin_panel.configs.GrafanaConfig
import de.topicelite.admin_panel.configs.GrafanaLokiProxyConnector
import de.topicelite.admin_panel.entities.GrafanaLogGroup
import de.topicelite.admin_panel.repositories.GrafanaLogGroupRepository
import jakarta.servlet.Filter
import jakarta.servlet.FilterChain
import jakarta.servlet.ServletRequest
import jakarta.servlet.ServletResponse
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Duration

/** Ahead of Spring Security; the filter only answers on the log filter port anyway. */
private const val FILTER_ORDER = -102

/**
 * Log filter of the Grafana groups. ⚠️ Answers only on the port `GrafanaLokiProxyConnector` really opened
 * (`activePort`), never on the configured one, and refuses anything it does not know. Depth: `grafana.md`.
 */
@Component
@Order(FILTER_ORDER)
class GrafanaLokiProxyFilter(
    private val config: GrafanaConfig,
    private val proxy: GrafanaLokiProxyConnector,
    private val groupRepository: GrafanaLogGroupRepository,
) : Filter {

    private val log = LoggerFactory.getLogger(GrafanaLokiProxyFilter::class.java)

    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(CONNECT_TIMEOUT)
        .followRedirects(HttpClient.Redirect.NEVER)
        .build()

    companion object {
        const val KEY_HEADER = "X-Panel-Loki-Key"
        private val PATH = Regex("^/internal/loki/(\\d{1,12})/loki/api/v1/([a-z_/]{1,40}|label/[A-Za-z_][A-Za-z0-9_]{0,63}/values)$")
        private val CONNECT_TIMEOUT: Duration = Duration.ofSeconds(3)
        private val LOKI_TIMEOUT: Duration = Duration.ofSeconds(120)
        private const val MAX_PARAM_LENGTH = 200
        private const val MAX_SERIES_SELECTORS = 20
        private const val BUILD_INFO = "status/buildinfo"

        /** Endpoints with a stream query in `query`. `true` = without a query the group's selector is put in. */
        private val QUERY_ENDPOINTS = mapOf(
            "query" to false,
            "query_range" to false,
            "labels" to true,
            "index/stats" to true,
            "index/volume" to true,
            "index/volume_range" to true,
            "detected_labels" to true,
            "detected_fields" to true,
            "patterns" to true,
        )

        /** Parameters passed on as they are; `query` and `match[]` always go through the guard. */
        private val PASS_PARAMS = setOf(
            "start", "end", "since", "limit", "direction", "step", "interval", "time",
            "targetLabels", "aggregateBy", "line_limit", "field_limit",
        )

        fun sha256(value: String): String =
            MessageDigest.getInstance("SHA-256").digest(value.toByteArray(StandardCharsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
    }

    override fun doFilter(request: ServletRequest, response: ServletResponse, chain: FilterChain) {
        val req = request as HttpServletRequest
        val port = proxy.activePort
        if (port == 0 || req.localPort != port) {
            chain.doFilter(request, response)
            return
        }
        val res = response as HttpServletResponse
        try {
            handle(req, res)
        } catch (e: LokiQueryRejected) {
            deny(res, HttpServletResponse.SC_BAD_REQUEST, e.message ?: "Abfrage abgewiesen")
        } catch (e: Exception) {
            log.warn("Log-Filter: {}", e.message)
            if (!res.isCommitted) deny(res, HttpServletResponse.SC_BAD_GATEWAY, "Loki nicht erreichbar")
        }
    }

    private fun handle(req: HttpServletRequest, res: HttpServletResponse) {
        if (req.method != "GET" && req.method != "POST") return deny(res, HttpServletResponse.SC_METHOD_NOT_ALLOWED, "Methode nicht erlaubt")
        val match = PATH.matchEntire(req.requestURI ?: "") ?: return deny(res, HttpServletResponse.SC_NOT_FOUND, "Unbekannter Pfad")
        val groupId = match.groupValues[1].toLong()
        val endpoint = match.groupValues[2]

        val group = authorizedGroup(req, groupId)
        if (group == null) {
            log.warn("Log filter: key for group {} rejected", groupId)
            return deny(res, HttpServletResponse.SC_UNAUTHORIZED, "Schlüssel ungültig")
        }
        if (endpoint == BUILD_INFO) return forward(res, endpoint, emptyList())

        val matchers = LokiRule.of(group).matchers()
            ?: return deny(res, HttpServletResponse.SC_FORBIDDEN, "Für diese Gruppe ist kein Log freigegeben")
        val params = passedParams(req)
        when {
            endpoint in QUERY_ENDPOINTS || endpoint.startsWith("label/") -> {
                val query = restrictedQuery(req, endpoint, matchers)
                    ?: return deny(res, HttpServletResponse.SC_BAD_REQUEST, "Abfrage fehlt")
                params += "query" to query
            }
            endpoint == "series" -> restrictedSelectors(req, matchers).forEach { params += "match[]" to it }
            else -> return deny(res, HttpServletResponse.SC_FORBIDDEN, "Endpunkt nicht freigegeben")
        }
        forward(res, endpoint, params)
    }

    /** The group, if the request carries its key; compared in constant time. */
    private fun authorizedGroup(req: HttpServletRequest, groupId: Long): GrafanaLogGroup? {
        val key = req.getHeader(KEY_HEADER)
        val group = groupRepository.findById(groupId).orElse(null)
        val hash = group?.tokenHash
        if (group == null || key.isNullOrBlank() || hash == null) return null
        return group.takeIf { MessageDigest.isEqual(sha256(key).toByteArray(), hash.toByteArray()) }
    }

    private fun passedParams(req: HttpServletRequest): MutableList<Pair<String, String>> {
        val params = mutableListOf<Pair<String, String>>()
        req.parameterMap.forEach { (name, values) ->
            if (name in PASS_PARAMS) values.firstOrNull()?.takeIf { it.length <= MAX_PARAM_LENGTH }?.let { params += name to it }
        }
        return params
    }

    /** `null` when the endpoint needs a query and none came. */
    private fun restrictedQuery(req: HttpServletRequest, endpoint: String, matchers: String): String? {
        val queries = req.getParameterValues("query").orEmpty().filter { it.isNotBlank() }
        if (queries.isNotEmpty()) return LokiQueryGuard.restrict(queries.first(), matchers)
        if (QUERY_ENDPOINTS[endpoint] == false) return null
        return LokiQueryGuard.selector(matchers)
    }

    private fun restrictedSelectors(req: HttpServletRequest, matchers: String): List<String> {
        val selectors = req.getParameterValues("match[]").orEmpty().filter { it.isNotBlank() }
        if (selectors.isEmpty()) return listOf(LokiQueryGuard.selector(matchers))
        return selectors.take(MAX_SERIES_SELECTORS).map { LokiQueryGuard.restrict(it, matchers) }
    }

    private fun forward(res: HttpServletResponse, endpoint: String, params: List<Pair<String, String>>) {
        val query = params.joinToString("&") { (k, v) -> enc(k) + "=" + enc(v) }
        val uri = URI.create(config.lokiUrl.trimEnd('/') + "/loki/api/v1/" + endpoint + if (query.isEmpty()) "" else "?$query")
        val request = HttpRequest.newBuilder(uri)
            .timeout(LOKI_TIMEOUT)
            .header("Accept", "application/json")
            .GET()
            .build()
        val answer = http.send(request, HttpResponse.BodyHandlers.ofInputStream())
        res.status = answer.statusCode()
        answer.headers().firstValue("Content-Type").ifPresent { res.contentType = it }
        answer.body().use { input -> res.outputStream.use { input.transferTo(it) } }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8)

    private fun deny(res: HttpServletResponse, status: Int, message: String) {
        res.status = status
        res.contentType = "text/plain;charset=UTF-8"
        res.writer.write(message)
    }
}
