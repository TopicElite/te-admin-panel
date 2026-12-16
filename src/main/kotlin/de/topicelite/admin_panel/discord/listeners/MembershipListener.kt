package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.enums.DiscordEventType
import de.topicelite.admin_panel.discord.services.DiscordLogService
import de.topicelite.admin_panel.discord.services.DiscordWelcomeService
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.security.SecurityCheckService
import net.dv8tion.jda.api.events.guild.member.GuildMemberJoinEvent
import net.dv8tion.jda.api.events.guild.member.GuildMemberRemoveEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.util.concurrent.TimeUnit

/**
 * Beitritt/Austritt: Join-/Leave-Daten am `User`, Kontoalter-Prüfung, danach Begrüßung und Log.
 *
 * Die DB-Erfassung (Join-/Leave-Zeitpunkte, Kontoalter am User, Security-Bann-Eintrag) ist bewusst
 * **nicht** produktiv-gesperrt — jede Umgebung pflegt ihre eigene Datenbank. Der Discord-Bann wegen
 * zu jungem Konto (nur mit dem Schalter `accountAgeDiscordBan` der Sicherheits-Seite), Begrüßung/Auto-Rollen (`DiscordWelcomeService`) und Discord-Log
 * (`DiscordLogService`) passieren nur, wenn diese Instanz an Discord sendet.
 * Begrüßung und Log laufen **nach** der Kontoalter-Entscheidung — wer gleich gebannt wird, wird
 * nicht begrüßt und bekommt keine Rollen.
 */
@BelongsToModule("users")
@Component
class MembershipListener(
    private val userService: UserService,
    private val securityCheckService: SecurityCheckService,
    private val discordGateway: DiscordGateway,
    private val discordWelcomeService: DiscordWelcomeService,
    private val discordLogService: DiscordLogService,
    private val modules: ModuleService,
) : ListenerAdapter() {

    private val logger = LoggerFactory.getLogger(MembershipListener::class.java)

    override fun onGuildMemberJoin(event: GuildMemberJoinEvent) {
        val user = event.user

        logger.info("Member joined: userId={}, name='{}'", user.idLong, user.effectiveName)
        var accountAgeBlocked = false
        var joinCount: Int? = null
        // Bots and Discord's system account never become panel users (no account-age check either)
        if (!user.isBot && !user.isSystem) try {
            val dbUser = userService.updateUserMemberShip(user.discordId, user.effectiveName, user.name, DiscordEventType.JOINED)
            joinCount = runCatching { dbUser?.discordJoinDate?.size }.getOrNull()
            if (dbUser != null && modules.isEnabled(PanelModules.SECURITY)) {
                val result = securityCheckService.checkAccountAge(dbUser, user.discordId, 0)
                // Owner switch "Discord ban for too young accounts": off = the member stays and is greeted as usual
                // (the panel's own ban and the check when connecting to FiveM are not affected).
                accountAgeBlocked = !result.passed && securityCheckService.discordBanForYoungAccounts()
                if (accountAgeBlocked) {
                    if (discordGateway.sendsToDiscord()) {
                        event.member.ban(7, TimeUnit.DAYS).queue()
                    } else {
                        logger.info("Account of userId={} too young - no Discord ban, this instance does not send to Discord", user.idLong)
                    }
                }
            }
        } catch (e: Exception) {
            logger.error("Error processing GuildMemberJoinEvent for userId={}: {}", user.idLong, e.message, e)
        }

        if (modules.isEnabled(PanelModules.DISCORD_COMMUNITY)) try {
            discordWelcomeService.onMemberJoined(event.member, accountAgeBlocked)
        } catch (e: Exception) {
            logger.error("Welcome for userId={} failed: {}", user.idLong, e.message, e)
        }
        if (modules.isEnabled(PanelModules.DISCORD_LOGS)) try {
            discordLogService.memberJoined(event.member, joinCount, accountAgeBlocked)
        } catch (e: Exception) {
            logger.error("Join log for userId={} failed: {}", user.idLong, e.message, e)
        }
    }

    override fun onGuildMemberRemove(event: GuildMemberRemoveEvent) {
        val user = event.user
        logger.info("Member left: userId={}, name='{}'", user.idLong, user.effectiveName)
        if (!user.isBot && !user.isSystem) try {
            userService.updateUserMemberShip(user.discordId, user.effectiveName, user.name, DiscordEventType.LEFT)
        } catch (e: Exception) {
            logger.error("Error processing GuildMemberRemoveEvent for userId={}: {}", user.idLong, e.message, e)
        }

        if (modules.isEnabled(PanelModules.DISCORD_COMMUNITY)) try {
            discordWelcomeService.onMemberLeft(user, event.member)
        } catch (e: Exception) {
            logger.error("Farewell for userId={} failed: {}", user.idLong, e.message, e)
        }
        if (modules.isEnabled(PanelModules.DISCORD_LOGS)) try {
            discordLogService.memberLeft(user, event.member)
        } catch (e: Exception) {
            logger.error("Leave log for userId={} failed: {}", user.idLong, e.message, e)
        }
    }
}
