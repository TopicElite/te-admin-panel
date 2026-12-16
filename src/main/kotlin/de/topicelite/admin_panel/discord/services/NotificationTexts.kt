package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.services.security.CheaterStatsServerEntry
import java.time.Instant

/**
 * Text blocks of [NotificationService] that the templates cannot express (lists, code blocks).
 * The caps keep a message below Discord's 4000 characters — an HTML error page instead of JSON
 * would otherwise exceed it, and nothing would arrive. Fixed labels come from [BotTexts] (system language).
 */
internal object NotificationTexts {
    const val SERVER_NAME_MAX = 256
    const val API_MESSAGE_MAX = 300
    const val RESPONSE_BODY_MAX = 600
    const val DEPLOY_PATHS_MAX = 1800
    const val MAINTENANCE_INFO_MAX = 800

    /** Detail lines of a security ban: number of servers (CheaterStats) or the account-age check. */
    fun securityBanDetails(bot: BotTexts, additionalInfo: Map<String, Any>, cheaterStatsData: List<CheaterStatsServerEntry>?): String = buildList {
        if (cheaterStatsData != null) {
            add(bot.get("bot.tickets.notify.detected-servers", cheaterStatsData.size))
        } else {
            additionalInfo["minAgeDays"]?.let { add(bot.get("bot.tickets.notify.min-age", it.toString())) }
            additionalInfo["accountAgeDays"]?.let { add(bot.get("bot.tickets.notify.account-age", it.toString())) }
            additionalInfo["discordCreatedAt"]?.let { add(bot.get("bot.tickets.notify.created-at", it.toString())) }
        }
    }.joinToString("\n")

    /** One CheaterStats server with its roles; [index] counts from 0. */
    fun cheaterStatsServer(bot: BotTexts, index: Int, entry: CheaterStatsServerEntry): String {
        val rolesText = entry.roles.joinToString("\n") { role ->
            "- ${role.roleName} — ${relativeTime(bot, role.roleDetected)} (${role.roleId})"
        }.ifBlank { bot.get("bot.tickets.notify.no-roles") }
        return bot.get("bot.tickets.notify.server", index + 1, entry.serverName.take(SERVER_NAME_MAX), entry.serverId) + "\n$rolesText"
    }

    private fun relativeTime(bot: BotTexts, isoInstant: String?): String {
        if (isoInstant == null) return bot.get("bot.tickets.notify.unknown")
        return try {
            "<t:${Instant.parse(isoInstant).epochSecond}:R>"
        } catch (_: Exception) {
            bot.get("bot.tickets.notify.unknown")
        }
    }

    fun apiErrorDetails(
        bot: BotTexts,
        endpointName: String,
        endpointPath: String,
        errorTypeName: String,
        httpStatus: Int?,
        message: String,
        affectedDiscordId: DiscordId?,
        occurrenceCount: Int,
    ): String = buildString {
        append(bot.get("bot.tickets.notify.api.endpoint", endpointName, endpointPath))
        append("\n").append(bot.get("bot.tickets.notify.api.error", errorTypeName))
        if (httpStatus != null) append(" — HTTP $httpStatus")
        append("\n").append(bot.get("bot.tickets.notify.api.message", message.take(API_MESSAGE_MAX)))
        if (affectedDiscordId != null) append("\n").append(bot.get("bot.tickets.notify.api.affected", affectedDiscordId.toString()))
        if (occurrenceCount > 1) append("\n").append(bot.get("bot.tickets.notify.api.frequency", occurrenceCount))
    }

    fun responseBody(bot: BotTexts, body: String): String = bot.get("bot.tickets.notify.response") + "\n```\n${body.take(RESPONSE_BODY_MAX)}\n```"

    fun deployPaths(bot: BotTexts, paths: String): String = bot.get("bot.tickets.notify.paths") + "\n```\n${paths.take(DEPLOY_PATHS_MAX)}\n```"
}
