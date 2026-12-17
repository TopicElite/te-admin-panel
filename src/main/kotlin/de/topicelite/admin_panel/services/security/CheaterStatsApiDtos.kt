package de.topicelite.admin_panel.services.security

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty

/**
 * Response DTOs of the CheaterStats endpoints.
 *
 * Data classes with required fields need a Kotlin-aware mapper (`jacksonObjectMapper()`); a plain
 * `ObjectMapper()` fails only on responses with content. `ignoreUnknown` everywhere because
 * CheaterStats adds fields without notice.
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
    /** `low` | `medium` | `high` | `critical`; read via `CheaterStatsRiskLevel.fromApi`. */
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
    /** Raw anticheat details, often JSON themselves; display only. */
    val details: String? = null,
    val evidence: String? = null,
)

/** [customerGuilds] counts the cheat shops listing the player as a customer. */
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
    /** Double, not Int: the API returns decimals (e.g. `74.5`). */
    val threatScore: Double? = null,
    val riskLevel: String? = null,
    /** On how many **distinct** servers the player is banned. */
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
    /** Raw details of the reporting anticheat, usually JSON themselves; display only. */
    val details: String? = null,
    val evidence: String? = null,
    val playTimeMinutes: Int? = null,
)

/**
 * Alt account detection. The API docs only name `data` without a schema; real responses carry
 * [relatedAccounts]. [data] stays as a fallback.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class OceanResponse(
    val found: Boolean? = null,
    val discordId: String? = null,
    val message: String? = null,
    val relatedAccounts: List<OceanRelatedAccount> = emptyList(),
    val data: Map<String, Any?>? = null,
)

/** A linked alt account. Schema undocumented, so only the count is evaluated. */
@JsonIgnoreProperties(ignoreUnknown = true)
data class OceanRelatedAccount(
    val discordId: String? = null,
    val name: String? = null,
    val reason: String? = null,
)
