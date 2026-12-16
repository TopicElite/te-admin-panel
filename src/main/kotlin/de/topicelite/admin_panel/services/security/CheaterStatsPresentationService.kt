package de.topicelite.admin_panel.services.security

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.entities.CheaterStatsEndpointPolicy
import de.topicelite.admin_panel.entities.CheaterStatsSnapshot
import de.topicelite.admin_panel.enums.CheaterStatsActionStage
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import de.topicelite.admin_panel.i18n.UiMessage
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * Eine Kennzahl als Plakette in der Nutzerakte. [tone] (`neutral`, `warn`, `danger`) ist ein
 * String, weil das Template ihn direkt als CSS-Klasse einsetzt.
 */
data class CheaterStatsMetricView(
    /** Message key of the name (`user.cs.metric.*`); the template shows it with `#{${m.labelKey}}`. */
    val labelKey: String,
    val value: String,
    val tone: String = "neutral",
)

/** Ein Einzelfund aus dem Roh-JSON (Bann, Nachricht, verknüpftes Konto). */
data class CheaterStatsDetailView(
    /** Text from the provider; `null` → [titleFallbackKey]. */
    val title: String?,
    val titleFallbackKey: String = "user.cs.detail.no-title",
    /** Parts of the second line, joined with " · " (provider values as `user.cs.text`). */
    val subtitleParts: List<UiMessage> = emptyList(),
    val body: String? = null,
    /** Externer Link (Videobeleg); wird nur verlinkt, nie eingebettet. */
    val link: String? = null,
)

/**
 * Eine Endpunkt-Karte in der Nutzerakte. [signal] bewertet das **gespeicherte** Ergebnis gegen die
 * **aktuelle** Konfiguration und kann deshalb von der damals eingetretenen Folge abweichen.
 */
data class CheaterStatsCardView(
    val endpoint: CheaterStatsEndpoint,
    val snapshot: CheaterStatsSnapshot?,
    val policy: CheaterStatsEndpointPolicy?,
    val signal: CheaterStatsSignal?,
    val metrics: List<CheaterStatsMetricView> = emptyList(),
    val details: List<CheaterStatsDetailView> = emptyList(),
) {
    val hasSnapshot: Boolean get() = snapshot != null

    /** Die härteste Stufe, die dieses Ergebnis heute auslösen würde. */
    val stage: CheaterStatsActionStage? get() = signal?.stage
}

/**
 * Übersetzt Snapshots in die Anzeige der Nutzerakte: Kennzahlen aus den **Spalten** des Snapshots,
 * Einzelfunde aus dem **Roh-JSON**. Ein unlesbares Roh-JSON ist folgenlos (`runCatching`): die
 * Karte zeigt weiter ihre Kennzahlen, statt die Nutzerakte abzubrechen.
 */
@Service
class CheaterStatsPresentationService {

    private val logger = LoggerFactory.getLogger(CheaterStatsPresentationService::class.java)

    /** Kotlin-fähig, Pflicht (siehe [CheaterStatsApiResponse]). */
    private val mapper = jacksonObjectMapper()

    /** Wie viele Einzelfunde je Karte höchstens gezeigt werden. */
    private val maxDetails = 15

    fun buildCard(
        endpoint: CheaterStatsEndpoint,
        snapshot: CheaterStatsSnapshot?,
        policy: CheaterStatsEndpointPolicy?,
    ): CheaterStatsCardView {
        if (snapshot == null) {
            return CheaterStatsCardView(endpoint = endpoint, snapshot = null, policy = policy, signal = null)
        }

        val signal = policy?.let { CheaterStatsSignalEvaluator.evaluate(snapshot, it) }
        return CheaterStatsCardView(
            endpoint = endpoint,
            snapshot = snapshot,
            policy = policy,
            signal = signal,
            metrics = metricsOf(snapshot),
            details = detailsOf(snapshot),
        )
    }

    /**
     * Nur befüllte Kennzahlen. Die Farbe folgt festen Grenzen, **nicht** den Schwellen: sie sagt
     * „auffällig“, die Schwelle „löst aus“ — sonst sähe ein Ergebnis bei hoher Schwelle harmlos aus.
     */
    private fun metricsOf(s: CheaterStatsSnapshot): List<CheaterStatsMetricView> {
        val out = mutableListOf<CheaterStatsMetricView>()

        fun add(labelKey: String, value: Any?, tone: String = "neutral") {
            if (value != null) out += CheaterStatsMetricView(labelKey, value.toString(), tone)
        }

        when (s.endpoint) {
            CheaterStatsEndpoint.CHECK_USER -> {
                add("user.cs.metric.server-entries", s.hitCount, if (s.hitCount > 0) "warn" else "neutral")
                s.flaggedServerCount?.let {
                    add("user.cs.metric.flagged-role", it, if (it > 0) "danger" else "neutral")
                }
            }

            CheaterStatsEndpoint.THREADSCORE -> {
                s.threatScore?.let { add("user.cs.metric.threat-score", it, tone(it >= 50, it >= 25)) }
                s.trustScore?.let { add("user.cs.metric.trust-score", it, tone(it <= 40, it <= 70)) }
                add("user.cs.metric.confidence", s.confidence?.let { "$it %" })
                add("user.cs.metric.risk", s.riskLevel, levelTone(s.riskLevel))
            }

            CheaterStatsEndpoint.ACBANS -> {
                s.riskScore?.let { add("user.cs.metric.risk-score", it, tone(it >= 50, it >= 25)) }
                add("user.cs.metric.risk", s.riskLevel, levelTone(s.riskLevel))
                s.customerGuilds?.let { add("user.cs.metric.cheat-shop-customer", it, tone(it >= 1, false)) }
                s.banCountTotal?.let { add("user.cs.metric.bans", it, tone(it >= 1, false)) }
                s.gameBans?.let { add("user.cs.metric.steam-game-bans", it, tone(it >= 1, false)) }
                s.hwidCount?.let { add("user.cs.metric.known-hwids", it, tone(it >= 3, it >= 2)) }
                add("user.cs.metric.servers-visited", s.serversVisited)
                if (s.vacBanned == true) add("user.cs.metric.vac-ban", "✓", "danger")
            }

            CheaterStatsEndpoint.WS -> {
                s.banCountActive?.let { add("user.cs.metric.active-bans", it, tone(it >= 1, false)) }
                s.banCountTotal?.let { add("user.cs.metric.bans-total", it, tone(it >= 1, false)) }
                s.distinctServers?.let { add("user.cs.metric.affected-servers", it, tone(it >= 2, it >= 1)) }
                s.threatScore?.let { add("user.cs.metric.threat-score", it, tone(it >= 50, it >= 25)) }
                add("user.cs.metric.risk", s.riskLevel, levelTone(s.riskLevel))
            }

            CheaterStatsEndpoint.CHECK_MESSAGES ->
                add("user.cs.metric.message-hits", s.hitCount, tone(s.hitCount >= 1, false))

            CheaterStatsEndpoint.OCEAN ->
                s.relatedAccounts?.let { add("user.cs.metric.related-accounts", it, tone(it >= 1, false)) }

            CheaterStatsEndpoint.APIKEY_STATS -> Unit
        }

        return out
    }

    private fun tone(danger: Boolean, warn: Boolean): String =
        if (danger) "danger" else if (warn) "warn" else "neutral"

    private fun levelTone(level: String?): String = when (level?.uppercase()) {
        "CRITICAL", "HIGH" -> "danger"
        "MEDIUM" -> "warn"
        else -> "neutral"
    }

    /** Scheitert das Lesen, bleibt die Liste leer. */
    private fun detailsOf(s: CheaterStatsSnapshot): List<CheaterStatsDetailView> {
        val raw = s.rawJson ?: return emptyList()

        return runCatching {
            when (s.endpoint) {
                CheaterStatsEndpoint.WS -> mapper.readValue(raw, WsResponse::class.java).bans.take(maxDetails)
                    .map { ban ->
                        CheaterStatsDetailView(
                            title = ban.reason,
                            titleFallbackKey = "user.cs.detail.ban-without-reason",
                            subtitleParts = listOfNotNull(
                                ban.serverName?.let(::text),
                                ban.bannedAt?.let { UiMessage("user.cs.detail.banned-at", it) },
                                ban.expiresAt?.let { UiMessage("user.cs.detail.expires-at", it) } ?: UiMessage("user.cs.detail.permanent"),
                                ban.playTimeMinutes?.let { UiMessage("user.cs.detail.played-minutes", it) },
                            ),
                            body = ban.details,
                            link = ban.evidence,
                        )
                    }

                CheaterStatsEndpoint.ACBANS -> mapper.readValue(raw, AcBansResponse::class.java)
                    .data?.bans.orEmpty().take(maxDetails)
                    .map { ban ->
                        CheaterStatsDetailView(
                            title = ban.reason,
                            titleFallbackKey = "user.cs.detail.ban-without-reason",
                            subtitleParts = listOfNotNull(ban.serverName, ban.bannedAt).map(::text),
                            body = ban.details,
                            link = ban.evidence,
                        )
                    }

                CheaterStatsEndpoint.CHECK_MESSAGES -> mapper.readValue(raw, CheckMessagesResponse::class.java)
                    .data.take(maxDetails)
                    .map { msg ->
                        CheaterStatsDetailView(
                            title = msg.content?.take(400),
                            titleFallbackKey = "user.cs.detail.empty-message",
                            subtitleParts = listOfNotNull(msg.authorUsername, msg.createdTimestamp).map(::text),
                        )
                    }

                CheaterStatsEndpoint.OCEAN -> mapper.readValue(raw, OceanResponse::class.java)
                    .relatedAccounts.take(maxDetails)
                    .map { acc ->
                        CheaterStatsDetailView(
                            title = acc.name ?: acc.discordId,
                            titleFallbackKey = "user.cs.detail.linked-account",
                            subtitleParts = listOfNotNull(acc.discordId).map(::text),
                            body = acc.reason,
                        )
                    }

                else -> emptyList()
            }
        }.getOrElse { e ->
            logger.debug("CheaterStats raw data for {} not readable: {}", s.endpoint.name, e.message)
            emptyList()
        }
    }

    /** A value from the provider as a subtitle part, unchanged in every language. */
    private fun text(value: Any): UiMessage = UiMessage("user.cs.text", value.toString())
}
