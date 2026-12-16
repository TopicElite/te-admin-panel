package de.topicelite.admin_panel.services.security

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty

/**
 * Antwort-DTOs der CheaterStats-Endpunkte.
 *
 * ⚠️ Kotlin-Data-Classes mit Pflichtfeldern brauchen einen Kotlin-fähigen Mapper
 * (`jacksonObjectMapper()`); ein nacktes `ObjectMapper()` scheitert nur bei Antworten mit Inhalt.
 * `ignoreUnknown` überall, weil CheaterStats Felder ohne Ankündigung ergänzt.
 */

@JsonIgnoreProperties(ignoreUnknown = true)
data class CheaterStatsApiResponse(
    val game: String? = null,
    val user: String? = null,
    val type: String? = null,
    val data: List<CheaterStatsServerEntry> = emptyList()
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CheaterStatsServerEntry(
    val serverId: String,
    val serverName: String,
    val joinedTimestamp: String? = null,
    val roles: List<CheaterStatsRoleEntry> = emptyList()
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CheaterStatsRoleEntry(
    @JsonProperty("id") val roleId: String,
    @JsonProperty("name") val roleName: String,
    @JsonProperty("roleDetected") val roleDetected: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class ThreadScoreResponse(
    val status: Boolean? = null,
    val user: String? = null,
    val game: String? = null,
    val threadScore: Int? = null,
    val trustScore: Int? = null,
    /** `low` | `medium` | `high` | `critical` — über `CheaterStatsRiskLevel.fromApi` lesen. */
    val level: String? = null,
    val confidence: Int? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CheckMessagesResponse(
    val status: Boolean? = null,
    val message: String? = null,
    val data: List<CheatMessageEntry> = emptyList(),
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CheatMessageEntry(
    val messageId: String? = null,
    val authorId: String? = null,
    val guildId: String? = null,
    val channelId: String? = null,
    val content: String? = null,
    val createdTimestamp: String? = null,
    val authorUsername: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class ApiKeyStatsResponse(
    val planName: String? = null,
    val tokenMode: String? = null,
    val tokensUsed: Int? = null,
    val tokensLimit: Int? = null,
    val tokensRemaining: Int? = null,
    val usagePercent: Double? = null,
    val tokensResetAt: String? = null,
    val planExpiresAt: String? = null,
    val keyExpiresAt: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class AcBansResponse(
    val success: Boolean? = null,
    val found: Boolean? = null,
    val user: String? = null,
    val data: AcBansData? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class AcBansData(
    val steam: AcBansSteam? = null,
    val bans: List<AcBanEntry> = emptyList(),
    val uniqueHwids: List<String> = emptyList(),
    val summary: AcBansSummary? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class AcBansSteam(val banInfo: AcBansSteamBanInfo? = null)

@JsonIgnoreProperties(ignoreUnknown = true)
data class AcBansSteamBanInfo(
    @JsonProperty("VACBanned") val vacBanned: Boolean? = null,
    val numberOfGameBans: Int? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class AcBanEntry(
    val banId: String? = null,
    val name: String? = null,
    val reason: String? = null,
    val serverName: String? = null,
    val bannedAt: String? = null,
    /** Rohdetails des Anticheats, oft selbst JSON; nur zur Anzeige. */
    val details: String? = null,
    val evidence: String? = null,
)

/** [customerGuilds] zählt die Cheat-Shops, in denen der Spieler als Kunde geführt wird. */
@JsonIgnoreProperties(ignoreUnknown = true)
data class AcBansSummary(
    val riskScore: Double? = null,
    val riskLevel: String? = null,
    val banCount: Int? = null,
    val customerGuilds: Int? = null,
    val serversVisited: Int? = null,
    val vacBans: Int? = null,
    val gameBans: Int? = null,
    val hwidCount: Int? = null,
    val lastActive: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class WsResponse(
    val found: Boolean? = null,
    val total: Int? = null,
    val active: Int? = null,
    val player: WsPlayer? = null,
    val bans: List<WsBan> = emptyList(),
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class WsPlayer(
    val identifier: String? = null,
    val lastName: String? = null,
    val discordId: String? = null,
    val totalBans: Int? = null,
    val activeBans: Int? = null,
    /** Double, nicht Int — die API liefert Nachkommastellen (z. B. `74.5`). */
    val threatScore: Double? = null,
    val riskLevel: String? = null,
    /** Auf wie vielen **verschiedenen** Servern der Spieler gebannt ist. */
    val distinctServers: Int? = null,
    val distinctReasons: List<String> = emptyList(),
    val knownNames: List<String> = emptyList(),
    val firstBanAt: String? = null,
    val lastBanAt: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class WsBan(
    val banId: String? = null,
    val playerName: String? = null,
    val reason: String? = null,
    val bannedAt: String? = null,
    val expiresAt: String? = null,
    val serverName: String? = null,
    /** Rohdetails des meldenden Anticheats, meist selbst JSON; nur zur Anzeige. */
    val details: String? = null,
    val evidence: String? = null,
    val playTimeMinutes: Int? = null,
)

/**
 * Alt-Account-Erkennung. Die API-Doku nennt nur `data` ohne Schema; echte Antworten tragen
 * [relatedAccounts]. [data] bleibt als Rückfallebene.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class OceanResponse(
    val found: Boolean? = null,
    val discordId: String? = null,
    val message: String? = null,
    val relatedAccounts: List<OceanRelatedAccount> = emptyList(),
    val data: Map<String, Any?>? = null,
)

/** Ein verknüpftes Zweitkonto. Schema unbelegt, deshalb wird nur die Zahl ausgewertet. */
@JsonIgnoreProperties(ignoreUnknown = true)
data class OceanRelatedAccount(
    val discordId: String? = null,
    val name: String? = null,
    val reason: String? = null,
)
