package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.entities.DiscordRolePanel
import de.topicelite.admin_panel.discord.entities.DiscordRolePanelButton
import de.topicelite.admin_panel.discord.entities.DiscordVerificationConfig
import de.topicelite.admin_panel.discord.enums.DiscordButtonStyle
import de.topicelite.admin_panel.discord.enums.DiscordLogEventType
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.utils.logger
import net.dv8tion.jda.api.exceptions.ErrorResponseException
import net.dv8tion.jda.api.requests.ErrorResponse
import org.springframework.stereotype.Service

/** Ergebnis von Senden/Aktualisieren einer Panel-Nachricht. */
sealed interface PanelPublishResult {
    data class Posted(val messageId: Long, val url: String) : PanelPublishResult
    data class Updated(val messageId: Long, val url: String) : PanelPublishResult
    /** [reason] ist der Text fürs Panel (Sprache der Anfrage). */
    data class Failed(val reason: UiMessage) : PanelPublishResult
}

/** Zustand einer gespeicherten Panel-Nachricht, live aus Discord gelesen. */
enum class PanelMessageStatus { NOT_POSTED, OK, MISSING, CHANNEL_MISSING, UNKNOWN }

/**
 * Sendet und aktualisiert die Panel-Nachrichten (Verifizierung, Rollen-Panels) — nur von der
 * sendenden Instanz, weil Klicks immer an den Bot gehen, der die Nachricht gesendet hat.
 *
 * `complete()` nur, weil die Controller auf HTTP-Threads aufrufen; [verifyPostedMessages] und
 * [markMessageDeleted] laufen beim Start bzw. aus dem Event-Thread und nutzen nur `queue()`.
 * Ohne `@Transactional` auf Klassenebene: eine JDA-Exception durch den Proxy machte die Transaktion
 * rollback-only.
 */
@Service
class DiscordCommunityPublisher(
    private val discordGateway: DiscordGateway,
    private val verificationConfigService: DiscordVerificationConfigService,
    private val rolePanelService: DiscordRolePanelService,
    private val roleCheckService: DiscordRoleCheckService,
    private val placeholderService: DiscordPlaceholderService,
    private val messageBuilder: DiscordCommunityMessageBuilder,
    private val discordLogService: DiscordLogService,
    private val bot: BotTexts,
) {
    private val logger = logger()

    private val writer = PanelMessageWriter({ discordGateway.requireGuild() }, logger)

    fun publishVerification(forceNew: Boolean = false): PanelPublishResult {
        if (!discordGateway.sendsToDiscord()) return PanelPublishResult.Failed(UiMessage("discord-admin.sending-disabled"))
        return try {
            val config = verificationConfigService.get()

            val problems = mutableListOf<UiMessage>()
            problems += roleProblems(config.grantRoleIds, RolePurpose.VERIFICATION_GRANT, assignable = true)
            problems += roleProblems(config.removeRoleIds, RolePurpose.VERIFICATION_REMOVE, assignable = true)
            problems += roleCheckService.checkChannel(config.channelId, ChannelPurpose.PANEL)
            val buttons = verificationButtons(bot, config)
            problems += messageBuilder.validate(config.design, buttons.size)
            if (problems.isNotEmpty()) return PanelPublishResult.Failed(UiMessage("discord-admin.problems", problems))

            val components = messageBuilder.build(config.design, placeholderService.guildContext(), buttons)

            writer.publish(components, config.channelId, config.messageChannelId, config.messageId, forceNew) { channelId, messageId ->
                verificationConfigService.updateMessageRef(channelId, messageId)
            }
        } catch (e: Exception) {
            logger.error("Verification panel could not be sent: {}", e.message, e)
            PanelPublishResult.Failed(UiMessage("discord-admin.publish.unexpected", discordErrorMessage(e)))
        }
    }

    fun publishRolePanel(panelId: Long, forceNew: Boolean = false): PanelPublishResult {
        if (!discordGateway.sendsToDiscord()) return PanelPublishResult.Failed(UiMessage("discord-admin.sending-disabled"))
        return try {
            val panel = rolePanelService.get(panelId) ?: return PanelPublishResult.Failed(UiMessage("discord-admin.panel.error.gone"))
            val buttons = orderedButtons(panel)

            val problems = mutableListOf<UiMessage>()
            if (buttons.isEmpty()) problems += UiMessage("discord-admin.publish.no-buttons")
            if (buttons.size > DiscordRolePanelService.MAX_BUTTONS) {
                problems += UiMessage("discord-admin.publish.too-many-buttons", DiscordRolePanelService.MAX_BUTTONS, buttons.size)
            }
            problems += roleProblems(buttons.map { it.roleId }, RolePurpose.SELF_ROLE, assignable = true)
            problems += roleProblems(panel.requiredRoleIds, RolePurpose.REQUIRED, assignable = false)
            problems += roleCheckService.checkChannel(panel.channelId, ChannelPurpose.PANEL)
            val specs = rolePanelButtons(bot, panel)
            problems += messageBuilder.validate(panel.design, specs.size)
            if (problems.isNotEmpty()) return PanelPublishResult.Failed(UiMessage("discord-admin.problems", problems))

            val components = messageBuilder.build(panel.design, placeholderService.guildContext(), specs)

            writer.publish(components, panel.channelId, panel.messageChannelId, panel.messageId, forceNew) { channelId, messageId ->
                rolePanelService.updateMessageRef(panelId, channelId, messageId)
            }
        } catch (e: Exception) {
            logger.error("Role panel {} could not be sent: {}", panelId, e.message, e)
            PanelPublishResult.Failed(UiMessage("discord-admin.publish.unexpected", discordErrorMessage(e)))
        }
    }

    /** Löscht die Verifizierungs-Nachricht. `true` = Nachricht ist danach weg (auch: war schon weg). */
    fun deleteVerificationMessage(): Boolean {
        if (!discordGateway.sendsToDiscord()) return false
        return try {
            val config = verificationConfigService.get()
            if (config.messageId == 0L) return true
            val deleted = writer.deleteMessage(effectiveChannel(config.messageChannelId, config.channelId), config.messageId)
            if (deleted) verificationConfigService.updateMessageRef(0L, 0L)
            deleted
        } catch (e: Exception) {
            logger.error("Verification message could not be deleted: {}", e.message, e)
            false
        }
    }

    /** Löscht die Nachricht eines Rollen-Panels. `true` = Nachricht ist danach weg (auch: war schon weg). */
    fun deleteRolePanelMessage(panelId: Long): Boolean {
        if (!discordGateway.sendsToDiscord()) return false
        return try {
            val panel = rolePanelService.get(panelId) ?: return true
            if (panel.messageId == 0L) return true
            val deleted = writer.deleteMessage(effectiveChannel(panel.messageChannelId, panel.channelId), panel.messageId)
            if (deleted) rolePanelService.updateMessageRef(panelId, 0L, 0L)
            deleted
        } catch (e: Exception) {
            logger.error("Message of role panel {} could not be deleted: {}", panelId, e.message, e)
            false
        }
    }

    /** Liest live aus Discord, ob die gespeicherte Nachricht noch existiert. Nur HTTP-Threads. */
    fun messageStatus(channelId: Long, messageId: Long): PanelMessageStatus {
        if (messageId == 0L) return PanelMessageStatus.NOT_POSTED
        if (!discordGateway.sendsToDiscord()) return PanelMessageStatus.UNKNOWN
        return writer.messageStatus(channelId, messageId)
    }

    fun messageUrl(channelId: Long, messageId: Long): String = writer.messageUrl(channelId, messageId)

    fun isPanelMessage(messageId: Long): Boolean = writer.isPanelMessage(messageId)

    /**
     * Eine Panel-Nachricht wurde in Discord gelöscht: Referenz auf 0 setzen und COMMUNITY_ERROR
     * loggen. Bewusst **kein** automatisches Neu-Senden — das würde ein gewolltes Löschen
     * rückgängig machen; gesendet wird beim nächsten „Senden" im Panel.
     */
    fun markMessageDeleted(messageId: Long) {
        if (!discordGateway.sendsToDiscord()) return
        writer.forget(messageId)
        try {
            val verification = verificationConfigService.get()
            if (verification.messageId == messageId) {
                val channelId = effectiveChannel(verification.messageChannelId, verification.channelId)
                verificationConfigService.updateMessageRef(channelId, 0L)
                logDeleted(bot.get("bot.community.publish.verification"), channelId, "/admin/discord/community/verification")
            }
            val panel = rolePanelService.findByMessageId(messageId)
            val panelId = panel?.id
            if (panel != null && panelId != null) {
                val channelId = effectiveChannel(panel.messageChannelId, panel.channelId)
                rolePanelService.updateMessageRef(panelId, channelId, 0L)
                logDeleted(bot.get("bot.community.publish.role-panel", panel.name), channelId, "/admin/discord/community/role-panels?panelId=$panelId")
            }
        } catch (e: Exception) {
            logger.error("Deleted Panel message {} could not be recorded: {}", messageId, e.message, e)
        }
    }

    /**
     * Startprüfung (aus `onJdaReady`): merkt alle Panel-Nachrichten und prüft jede gespeicherte
     * Nachricht asynchron. Fehlt sie (oder ihr Kanal), wird sie als gelöscht vermerkt.
     */
    fun verifyPostedMessages() {
        if (!discordGateway.sendsToDiscord()) return
        val refs = try {
            postedMessageRefs()
        } catch (e: Exception) {
            logger.error("Panel messages could not be loaded: {}", e.message, e)
            return
        }

        refs.forEach { (_, messageId) -> writer.remember(messageId) }
        refs.forEach { (channelId, messageId) ->
            val channel = writer.findChannel(channelId)
            if (channel == null) {
                markMessageDeleted(messageId)
                return@forEach
            }
            channel.retrieveMessageById(messageId).queue(null) { error ->
                val response = (error as? ErrorResponseException)?.errorResponse
                if (response == ErrorResponse.UNKNOWN_MESSAGE || response == ErrorResponse.UNKNOWN_CHANNEL) {
                    markMessageDeleted(messageId)
                } else {
                    logger.warn("Panel message {} not checkable: {}", messageId, error.message)
                }
            }
        }
        logger.info("Community panels: checking {} sent message(s)", refs.size)
    }

    /** Alle gespeicherten Panel-Nachrichten als (Kanal, Nachricht). */
    private fun postedMessageRefs(): List<Pair<Long, Long>> = buildList {
        val verification = verificationConfigService.get()
        if (verification.messageId != 0L) {
            add(effectiveChannel(verification.messageChannelId, verification.channelId) to verification.messageId)
        }
        rolePanelService.getAll().filter { it.messageId != 0L }.forEach { panel ->
            add(effectiveChannel(panel.messageChannelId, panel.channelId) to panel.messageId)
        }
    }

    /**
     * Rollenprobleme, die das Senden verhindern: BLOCKED immer, ERROR nur bei Rollen, die der
     * Bot vergeben muss. Warnungen (z. B. Whitelist-Rolle) stehen nur auf der Seite.
     */
    private fun roleProblems(roleIds: Collection<Long>, purpose: RolePurpose, assignable: Boolean): List<UiMessage> {
        if (roleIds.isEmpty()) return emptyList()
        return roleCheckService.checkRoles(roleIds, purpose)
            .filter { it.level == IssueLevel.BLOCKED || (assignable && it.level == IssueLevel.ERROR) }
            .map { UiMessage("discord-admin.publish.role-problem", it.roleName, it.message) }
    }

    private fun effectiveChannel(messageChannelId: Long, channelId: Long): Long =
        PanelMessageWriter.effectiveChannel(messageChannelId, channelId)

    private fun logDeleted(what: String, channelId: Long, panelPath: String) {
        logger.warn("{}: Panel message in channel {} was deleted in Discord", what, channelId)
        try {
            discordLogService.log(
                DiscordLogEntry(
                    type = DiscordLogEventType.COMMUNITY_ERROR,
                    title = bot.get("bot.community.publish.log.deleted"),
                    lines = listOf(
                        bot.get("bot.community.publish.log.deleted-hint"),
                        bot.get("bot.community.log.panel", what),
                        bot.get("bot.community.publish.log.channel", channelId.toString()),
                    ),
                    channelId = channelId,
                    panelPath = panelPath,
                )
            )
        } catch (e: Exception) {
            logger.warn("COMMUNITY_ERROR could not be logged: {}", e.message)
        }
    }

    companion object {
        /**
         * Buttons der Verifizierungs-Nachricht: immer `te_cm_verify`; bei eingeschaltetem
         * Regel-Fenster mit Ausweichweg zusätzlich `te_cm_verifyalt`.
         */
        fun verificationButtons(bot: BotTexts, config: DiscordVerificationConfig): List<CommunityButtonSpec> = buildList {
            add(CommunityButtonSpec(DiscordCommunityIds.VERIFY, config.buttonLabel, config.buttonEmoji, config.buttonStyle))
            if (config.rulesEnabled && config.rulesFallback) {
                add(CommunityButtonSpec(DiscordCommunityIds.VERIFY_ALT, bot.get("bot.community.publish.verify-alt"), "", DiscordButtonStyle.SECONDARY))
            }
        }

        /** Buttons in der eingestellten Reihenfolge, bei gleicher Position nach Anlage. */
        fun orderedButtons(panel: DiscordRolePanel): List<DiscordRolePanelButton> =
            panel.buttons.sortedWith(compareBy({ it.sortOrder }, { it.id ?: 0L }))

        /**
         * Buttons eines Rollen-Panels: je Rolle `te_cm_role-{buttonId}`, im Dialog-Modus stattdessen
         * `te_cm_pick-{panelId}` (+ `te_cm_list-{panelId}` als Ausweichweg).
         */
        fun rolePanelButtons(bot: BotTexts, panel: DiscordRolePanel): List<CommunityButtonSpec> {
            val panelId = panel.id ?: return emptyList()
            if (panel.mode.dialog) {
                return buildList {
                    add(CommunityButtonSpec(DiscordCommunityIds.roleDialogButton(panelId), panel.dialogButtonLabel, panel.dialogButtonEmoji, panel.dialogButtonStyle))
                    if (panel.dialogFallback) {
                        add(CommunityButtonSpec(DiscordCommunityIds.roleListButton(panelId), bot.get("bot.community.publish.role-list"), "", DiscordButtonStyle.SECONDARY))
                    }
                }
            }
            return orderedButtons(panel).mapNotNull { button ->
                val id = button.id ?: return@mapNotNull null
                CommunityButtonSpec(DiscordCommunityIds.roleButton(id), button.label, button.emoji, button.style)
            }
        }
    }
}
