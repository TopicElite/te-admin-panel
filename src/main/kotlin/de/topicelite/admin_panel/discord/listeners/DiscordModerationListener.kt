package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.services.DiscordSanctionService
import de.topicelite.admin_panel.enums.DiscordSanctionType
import net.dv8tion.jda.api.audit.ActionType
import net.dv8tion.jda.api.audit.AuditLogKey
import net.dv8tion.jda.api.events.guild.GuildAuditLogEntryCreateEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.time.OffsetDateTime

/**
 * Übernimmt Timeouts und Banns, die **direkt in Discord** vergeben oder aufgehoben werden, ins Panel.
 *
 * Quelle ist das Audit-Log (Intent `GUILD_MODERATION`, Bot-Recht „Audit-Log anzeigen") — nur dort
 * steht, **wer** gehandelt hat. Einträge, deren Urheber der Bot selbst ist, werden übersprungen:
 * Panel und Spam-Falle protokollieren ihre Aktionen schon selbst, sonst stünde alles doppelt da.
 */
@BelongsToModule("discord-sanctions")
@Component
class DiscordModerationListener(
    private val discordGateway: DiscordGateway,
    private val discordSanctionService: DiscordSanctionService,
) : ListenerAdapter() {

    private val logger = LoggerFactory.getLogger(DiscordModerationListener::class.java)

    override fun onGuildAuditLogEntryCreate(event: GuildAuditLogEntryCreateEvent) {
        // Zwei Instanzen mit demselben Bot würden sonst beide protokollieren
        if (!discordGateway.sendsToDiscord()) return
        val entry = event.entry
        if (entry.userIdLong == event.jda.selfUser.idLong) return

        val target = entry.targetIdLong
        val targetName = event.jda.getUserById(target)?.name
        try {
            when (entry.type) {
                ActionType.BAN -> discordSanctionService.recordBanFromDiscord(DiscordId(target), targetName, DiscordId(entry.userIdLong), entry.reason)
                ActionType.UNBAN -> discordSanctionService.recordRevokeFromDiscord(
                    DiscordSanctionType.BAN, DiscordId(target), targetName, DiscordId(entry.userIdLong), entry.reason,
                )
                ActionType.MEMBER_UPDATE -> {
                    val change = entry.getChangeByKey(AuditLogKey.MEMBER_TIME_OUT) ?: return
                    val until = change.getNewValue<Any?>()?.toString()?.let { OffsetDateTime.parse(it) }
                    if (until != null && until.isAfter(OffsetDateTime.now())) {
                        discordSanctionService.recordTimeoutFromDiscord(DiscordId(target), targetName, DiscordId(entry.userIdLong), entry.reason, until)
                    } else {
                        discordSanctionService.recordRevokeFromDiscord(
                            DiscordSanctionType.TIMEOUT, DiscordId(target), targetName, DiscordId(entry.userIdLong), entry.reason,
                        )
                    }
                }
                else -> return
            }
        } catch (e: Exception) {
            logger.warn("Discord moderation ${entry.type} for $target not taken over: ${e.message}")
        }
    }
}
