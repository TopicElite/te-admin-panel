package de.topicelite.admin_panel.services.security

import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.enums.CheaterStatsErrorType
import de.topicelite.admin_panel.utils.connectionManagerWithConnectTimeout
import org.apache.hc.client5.http.config.RequestConfig
import org.apache.hc.client5.http.impl.classic.HttpClients
import org.apache.hc.core5.util.Timeout
import org.slf4j.LoggerFactory
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.HttpServerErrorException
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Der einzige Ort, an dem HTTP zu CheaterStats gesprochen wird.
 *
 * ## `NOT_SUPPORTED` ist der Kern dieser Klasse
 * Der Aufruf hängt im Connect-Pfad, und `PlayerConnectService` ist klassenweit `@Transactional`.
 * Ohne diese Annotation hielte jeder HTTP-Call eine **offene DB-Transaktion** für die Dauer der
 * Antwort — bei mehreren Endpunkten je Connect summiert sich das zu Sperren, die nichts mit der
 * Datenbank zu tun haben. `NOT_SUPPORTED` setzt die laufende Transaktion für die Dauer des Calls
 * aus (Muster: `UserBanService`); zur Antwortzeit kommt noch die Wartezeit der Drossel
 * ([CheaterStatsThrottle]).
 *
 * Damit das trägt, nimmt die Klasse **ausschließlich Primitive** entgegen und gibt **rohe
 * Strings** zurück: Käme eine JPA-Entity herein, würde ein Lazy-Zugriff während der ausgesetzten
 * Transaktion sofort scheitern. Persistiert wird ausschließlich beim Aufrufer.
 *
 * ## Fehlerzuordnung
 * 4xx ist eine **Ablehnung** (unser Problem — Token,
 * Kontingent, Ratelimit), alles andere ein **Ausfall**. Nur Letzteres darf den Cache-Fallback
 * auslösen; die Entscheidung trifft [CheaterStatsErrorType.allowsFallback], nicht der Aufrufer.
 */
@Service
class CheaterStatsApiClient(
    private val throttle: CheaterStatsThrottle,
) {

    private val logger = LoggerFactory.getLogger(CheaterStatsApiClient::class.java)

    /** ⚠️ Timeouts sind Pflicht: der Call blockiert einen Spieler im Verbindungsbildschirm. */
    private val restClient = RestClient.builder()
        .requestFactory(HttpComponentsClientHttpRequestFactory(
            HttpClients.custom()
                .setConnectionReuseStrategy { _, _, _ -> false }
                .setConnectionManager(connectionManagerWithConnectTimeout(Timeout.ofSeconds(CONNECT_TIMEOUT_SECONDS)))
                .setDefaultRequestConfig(
                    RequestConfig.custom()
                        .setResponseTimeout(Timeout.ofSeconds(RESPONSE_TIMEOUT_SECONDS))
                        .build()
                )
                .build()
        ))
        .build()

    /**
     * Ruft einen Endpunkt auf und gibt die **rohe** Antwort zurück.
     *
     * Bewusst kein `body<T>()`: Jackson würde hier deserialisieren, und ein Schemafehler käme als
     * dieselbe Exception an wie ein Netzwerkfehler. Geparst wird beim Aufrufer, wo ein Fehlschlag
     * als eigener [CheaterStatsErrorType.PARSE_ERROR] sichtbar wird.
     *
     * @param extraParams zusätzliche Query-Parameter (`game` bei `threadscore`, `keyword` bei
     *   `checkMessages`). Werte werden URL-kodiert — `keyword` ist Freitext aus der UI.
     * @param queryParamOverride überschreibt den Standard-Parameternamen; nötig für `ws`, das
     *   wahlweise `discordId`, `license` oder `name` entgegennimmt.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun call(
        endpoint: CheaterStatsEndpoint,
        baseUrl: String,
        apiToken: String,
        queryValue: String?,
        extraParams: Map<String, String> = emptyMap(),
        queryParamOverride: String? = null,
        minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
        maxThrottleWaitMs: Long = DEFAULT_MAX_THROTTLE_WAIT_MS,
    ): CheaterStatsCallResult = callUrl(
        endpoint = endpoint,
        url = buildUrl(endpoint, baseUrl, queryValue, extraParams, queryParamOverride),
        apiToken = apiToken,
        minIntervalMs = minIntervalMs,
        maxThrottleWaitMs = maxThrottleWaitMs,
    )

    /**
     * Wie [call], aber mit **fertiger** URL (für `checkUser`). Alle Endpunkte laufen über diesen
     * einen Client, damit jeder Drossel, Wiederholung und Fehlerzuordnung bekommt.
     *
     * ## Ablauf
     * 1. Sendeplatz reservieren und bis dahin warten. Ist der Platz weiter weg als
     *    [maxThrottleWaitMs], wird **gar nicht** gesendet ([CheaterStatsCallResult.Skipped]) —
     *    ein absehbares 429 hilft niemandem und verlängert nur die Strafe.
     * 2. Aufrufen.
     * 3. Bei einem echten Ratelimit `retry_after_seconds` auswerten, die Drossel für **alle**
     *    nachziehen und **genau einmal** wiederholen — aber nur, wenn die Wartezeit kurz ist und
     *    das Zeitbudget des Aufrufers sie noch hergibt.
     *
     * @param maxThrottleWaitMs Zeitbudget für Warten **insgesamt** (Sendeplatz + Wiederholung).
     *   Im Connect-Pfad steht dahinter ein Spieler im Verbindungsbildschirm.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun callUrl(
        endpoint: CheaterStatsEndpoint,
        url: String,
        apiToken: String,
        minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
        maxThrottleWaitMs: Long = DEFAULT_MAX_THROTTLE_WAIT_MS,
    ): CheaterStatsCallResult {
        val deadlineNanos = System.nanoTime() + maxThrottleWaitMs * NANOS_PER_MILLI

        val waitMs = throttle.reserve(minIntervalMs, maxThrottleWaitMs)
        if (waitMs == null) {
            // Bewusste Auslassung, kein Fehler: wird nicht protokolliert und weist niemanden ab.
            logger.warn(
                "CheaterStats {} skipped: next send slot is more than {} ms away (throttle/rate limit)",
                endpoint.path, maxThrottleWaitMs,
            )
            return CheaterStatsCallResult.Skipped("Sendetakt: nächster Platz liegt über ${maxThrottleWaitMs} ms entfernt")
        }
        if (waitMs > 0) sleepQuietly(waitMs)

        val first = execute(endpoint, url, apiToken)
        val retryAfter = rateLimitRetryAfter(first) ?: return first

        // Gilt für alle: der nächste Aufruf — egal aus welchem Connect-Thread — wartet mit.
        throttle.penalize(retryAfter)

        val remainingMs = (deadlineNanos - System.nanoTime()) / NANOS_PER_MILLI
        val retryWaitMs = retryAfter * MILLIS_PER_SECOND
        if (retryAfter > MAX_RETRY_AFTER_SECONDS || retryWaitMs > remainingMs) {
            logger.warn(
                "CheaterStats {}: rate limit, no retry (retry_after={}s, remaining budget={}ms)",
                endpoint.path, retryAfter, remainingMs,
            )
            return first
        }

        logger.info("CheaterStats {}: rate limit, retry in {}s", endpoint.path, retryAfter)
        sleepQuietly(retryWaitMs)
        return execute(endpoint, url, apiToken)
    }

    /** Ein einzelner HTTP-Versuch, ohne Drossel und ohne Wiederholung. */
    private fun execute(endpoint: CheaterStatsEndpoint, url: String, apiToken: String): CheaterStatsCallResult =
        try {
            val body = restClient.get()
                .uri(URI.create(url))
                .header("Authorization", apiToken)
                .header("User-Agent", "Mozilla/5.0 (compatible; TE-AdminPanel/1.0)")
                .retrieve()
                .body(String::class.java) ?: ""
            CheaterStatsCallResult.Success(body, HTTP_OK)
        } catch (e: HttpClientErrorException) {
            val status = e.statusCode.value()
            val body = e.responseBodyAsString.take(MAX_ERROR_BODY)
            // Der Body entscheidet bei 429 über den Typ — „Kontingent leer" und „zu schnell"
            // teilen sich den Statuscode, brauchen aber gegensätzliche Maßnahmen.
            val type = CheaterStatsErrorType.fromHttpStatus(status, body)
            logger.warn("CheaterStats {} rejected: HTTP {} ({})", endpoint.path, status, type.displayName)
            CheaterStatsCallResult.Rejected(
                httpStatus = status,
                body = body,
                type = type,
                retryAfterSeconds = parseRetryAfter(e.responseHeaders?.getFirst("Retry-After"), body),
            )
        } catch (e: HttpServerErrorException) {
            CheaterStatsCallResult.Unreachable(
                cause = "HTTP ${e.statusCode.value()}: ${e.responseBodyAsString.take(MAX_CAUSE)}",
                type = CheaterStatsErrorType.SERVER_ERROR,
            )
        } catch (e: RestClientException) {
            // RestClient verpackt Timeout und Connect-Fehler beide hierin; die Unterscheidung
            // steckt nur in der Ursachenkette.
            val timedOut = generateSequence(e as Throwable) { it.cause }
                .any { it is java.net.SocketTimeoutException }
            CheaterStatsCallResult.Unreachable(
                cause = e.message?.take(MAX_CAUSE) ?: e.javaClass.simpleName,
                type = if (timedOut) CheaterStatsErrorType.TIMEOUT else CheaterStatsErrorType.CONNECT_FAILED,
            )
        }

    /**
     * Die Wartezeit aus einem **echten** Ratelimit, sonst `null`.
     *
     * `OUT_OF_TOKENS` fällt hier bewusst heraus, obwohl es denselben Statuscode trägt: Warten
     * hilft dagegen nicht, das Kontingent füllt sich erst zum Abrechnungstermin wieder.
     */
    private fun rateLimitRetryAfter(result: CheaterStatsCallResult): Long? {
        if (result !is CheaterStatsCallResult.Rejected) return null
        if (result.type != CheaterStatsErrorType.RATE_LIMITED) return null
        return result.retryAfterSeconds ?: DEFAULT_RETRY_AFTER_SECONDS
    }

    /**
     * Liest die Wartezeit — erst aus dem Standard-Header `Retry-After`, dann aus dem Body.
     *
     * Der Body wird per Regex gelesen statt per Jackson: die Antwort ist ein Fehlerobjekt fremder
     * Bauart, und ein Schemawechsel dort darf nicht als Parse-Fehler in unserer Fehlerliste
     * landen. Findet die Regex nichts, greift der Standardwert des Aufrufers.
     */
    private fun parseRetryAfter(header: String?, body: String?): Long? {
        header?.trim()?.toLongOrNull()?.let { if (it >= 0) return it }
        val match = body?.let { RETRY_AFTER_PATTERN.find(it) } ?: return null
        return match.groupValues[1].toLongOrNull()
    }

    /** Das Unterbrechungs-Flag bleibt stehen, sonst hängt der Shutdown an einem Aufruf, den niemand mehr auswertet. */
    private fun sleepQuietly(millis: Long) {
        try {
            Thread.sleep(millis)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    /** Öffentlich, weil der Fehlerdienst die URL (redigiert) mitprotokolliert. */
    fun buildUrl(
        endpoint: CheaterStatsEndpoint,
        baseUrl: String,
        queryValue: String?,
        extraParams: Map<String, String> = emptyMap(),
        queryParamOverride: String? = null,
    ): String {
        val base = baseUrl.trimEnd('/')
        val params = LinkedHashMap<String, String>()
        val paramName = queryParamOverride ?: endpoint.queryParam
        if (paramName.isNotBlank() && !queryValue.isNullOrBlank()) {
            params[paramName] = queryValue
        }
        params.putAll(extraParams.filterValues { it.isNotBlank() })

        val query = params.entries.joinToString("&") { (k, v) ->
            "$k=${URLEncoder.encode(v, StandardCharsets.UTF_8)}"
        }
        return if (query.isEmpty()) "$base/${endpoint.path}" else "$base/${endpoint.path}?$query"
    }

    companion object {
        /** Fällt nur an, wo keine Config zur Hand ist (Tests); im Betrieb kommt der Wert aus der DB. */
        const val DEFAULT_MIN_INTERVAL_MS = 400L

        /** Obergrenze fürs Warten, wenn der Aufrufer kein eigenes Zeitbudget nennt. */
        const val DEFAULT_MAX_THROTTLE_WAIT_MS = 5_000L

        /** Länger wird nie auf eine Wiederholung gewartet: dahinter steht ein Spieler im Verbindungsbildschirm. */
        const val MAX_RETRY_AFTER_SECONDS = 3L

        /** Wenn CheaterStats ein Ratelimit meldet, aber keine Wartezeit dazu. */
        const val DEFAULT_RETRY_AFTER_SECONDS = 2L

        private const val CONNECT_TIMEOUT_SECONDS = 3L
        private const val RESPONSE_TIMEOUT_SECONDS = 8L
        private const val HTTP_OK = 200
        private const val MAX_ERROR_BODY = 2000
        private const val MAX_CAUSE = 300
        private const val NANOS_PER_MILLI = 1_000_000L
        private const val MILLIS_PER_SECOND = 1000L

        private val RETRY_AFTER_PATTERN = Regex("\"retry_after_seconds\"\\s*:\\s*(\\d+)")
    }
}
