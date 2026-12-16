package de.topicelite.admin_panel.teamlog

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.discord.DiscordId
import java.time.LocalDateTime

/**
 * A team action as te_bridge sends it (`POST /api/internal/admin/team-action`, from the event queue).
 * [actor], [target] and [data] are loose on purpose: Lua encodes an empty table as `[]`, and a body Jackson cannot
 * read would be a 400 that drops the event for good. Discord IDs come as text (a Lua number loses digits).
 *
 *   actor/target = { serverId, discordId, characterId, name }
 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class TeamActionReport(
    val event: String? = null,
    val level: String? = null,
    val category: String? = null,
    val resource: String? = null,
    val actor: Any? = null,
    val target: Any? = null,
    val data: Any? = null,
    val occurredAt: Long? = null,
    val eventId: String? = null,
)

/** Who acted or was acted on, read leniently from [TeamActionReport.actor]/[TeamActionReport.target]. */
data class TeamParty(val serverId: Int?, val discordId: DiscordId?, val characterId: String?, val name: String?) {
    val empty: Boolean get() = serverId == null && discordId == null && characterId == null && name == null
}

/** Turns a report into a [TeamAction]; without Spring and database, so the rules are testable on their own. */
object TeamActions {
    /** Longest JSON of the details that is stored; above it only `{"truncated":true,"size":…}` remains. */
    const val MAX_DETAILS = 16_000

    const val DEFAULT_CATEGORY = "other"
    private val LEVELS = setOf("debug", "info", "warn", "error")
    private val CATEGORY = Regex("[a-z0-9_-]{1,32}")
    private val mapper = jacksonObjectMapper()

    fun category(raw: String?): String {
        val value = raw?.trim()?.lowercase().orEmpty()
        return if (CATEGORY.matches(value)) value else DEFAULT_CATEGORY
    }

    fun level(raw: String?): String = raw?.trim()?.lowercase()?.takeIf { it in LEVELS } ?: "info"

    fun party(raw: Any?): TeamParty? {
        val map = raw as? Map<*, *> ?: return null
        val party = TeamParty(
            serverId = (map["serverId"] as? Number)?.toInt()?.takeIf { it > 0 },
            discordId = discordId(map["discordId"]),
            characterId = text(map["characterId"], 64),
            name = text(map["name"], 128),
        )
        return party.takeUnless { it.empty }
    }

    /** `discord:123…`, `123…` or a number; anything else is no id. */
    fun discordId(raw: Any?): DiscordId? = when (raw) {
        is Number -> DiscordId.orNull(raw.toLong())
        is String -> DiscordId.orNull(raw.trim().removePrefix("discord:").toLongOrNull())
        else -> null
    }

    /** The details as JSON, `null` when there are none; too large = a marker with the size. */
    fun details(raw: Any?): String? {
        if (raw == null) return null
        if (raw is Collection<*> && raw.isEmpty()) return null
        if (raw is Map<*, *> && raw.isEmpty()) return null
        val json = runCatching { mapper.writeValueAsString(raw) }.getOrNull() ?: return null
        return if (json.length <= MAX_DETAILS) json else """{"truncated":true,"size":${json.length}}"""
    }

    fun toEntity(
        report: TeamActionReport,
        occurredAt: LocalDateTime,
        receivedAt: LocalDateTime,
        serverId: Long?,
        serverName: String?,
        webUserIdOf: (DiscordId) -> Long?,
    ): TeamAction {
        val actor = party(report.actor)
        val target = party(report.target)
        return TeamAction(
            occurredAt = occurredAt,
            receivedAt = receivedAt,
            serverId = serverId,
            serverName = serverName?.take(60),
            category = category(report.category),
            event = text(report.event, 64) ?: "unknown",
            level = level(report.level),
            resource = text(report.resource, 64),
            actorDiscordId = actor?.discordId?.value,
            actorServerId = actor?.serverId,
            actorCharacterId = actor?.characterId,
            actorName = actor?.name,
            webUserId = actor?.discordId?.let(webUserIdOf),
            targetDiscordId = target?.discordId?.value,
            targetServerId = target?.serverId,
            targetCharacterId = target?.characterId,
            targetName = target?.name,
            details = details(report.data),
        )
    }

    private fun text(raw: Any?, max: Int): String? =
        (raw as? String)?.trim()?.takeIf { it.isNotEmpty() }?.take(max)
}
