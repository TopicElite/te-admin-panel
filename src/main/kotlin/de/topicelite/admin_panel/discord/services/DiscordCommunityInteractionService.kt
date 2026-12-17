package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.texts.BotTexts
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent
import org.springframework.stereotype.Service

/**
 * Clicks and modals of the community panels: verification ([VerificationInteractions]) and
 * role assignment ([RolePanelInteractions]).
 *
 * Runs on the JDA event thread. Two patterns, both mandatory:
 * - **Reply without modal:** cooldown → `deferReply(true)` **before** any DB access → one small
 *   DB read → roles via `modifyMemberRoles` (one PATCH to the target state). Replies via
 *   `hook.editOriginal`.
 * - **Open a modal:** `replyModal` is the first reply; before it only in-memory snapshots
 *   (`DiscordVerificationConfigService.snapshot`, `DiscordRolePanelService.snapshot`) and the
 *   member cache. On submit `deferReply(true)` at once, then read fresh from the DB and check
 *   everything again (the modal may have been open for a long time).
 *
 * Discord calls only with `queue()`. The send setting is checked twice: in
 * `DiscordCommunityInteractionListener` and here; if this instance does not send to Discord, the click stays unanswered.
 */
@Service
class DiscordCommunityInteractionService(
    private val discordGateway: DiscordGateway,
    verificationConfigService: DiscordVerificationConfigService,
    rolePanelService: DiscordRolePanelService,
    roleCheckService: DiscordRoleCheckService,
    placeholderService: DiscordPlaceholderService,
    discordLogService: DiscordLogService,
    messageBuilder: DiscordCommunityMessageBuilder,
    bot: BotTexts,
) {
    private val support = CommunityInteractionSupport(roleCheckService, discordLogService, bot)
    private val verification = VerificationInteractions(verificationConfigService, placeholderService, messageBuilder, support, bot)
    private val rolePanels = RolePanelInteractions(rolePanelService, messageBuilder, support, bot)

    fun handleVerify(event: ButtonInteractionEvent) = whenSending { verification.handleVerify(event) }

    fun handleRulesSubmit(event: ModalInteractionEvent) = whenSending { verification.handleRulesSubmit(event) }

    /** "Form not loading?": rules as a message with answer buttons. */
    fun handleVerifyAlt(event: ButtonInteractionEvent) = whenSending { verification.handleVerifyAlt(event) }

    /** Answer button of the fallback message (`te_cm_vans-{token}`). */
    fun handleVerifyAnswer(event: ButtonInteractionEvent, token: String) =
        whenSending { verification.handleVerifyAnswer(event, token) }

    fun handleRoleButton(event: ButtonInteractionEvent, buttonId: Long) =
        whenSending { rolePanels.handleRoleButton(event, buttonId) }

    /** `te_cm_pick-{panelId}` */
    fun handleRoleDialogOpen(event: ButtonInteractionEvent, panelId: Long) =
        whenSending { rolePanels.handleRoleDialogOpen(event, panelId) }

    /** `te_cm_pickdlg-{panelId}` */
    fun handleRoleDialogSubmit(event: ModalInteractionEvent, panelId: Long) =
        whenSending { rolePanels.handleRoleDialogSubmit(event, panelId) }

    /** `te_cm_list-{panelId}` */
    fun handleRoleList(event: ButtonInteractionEvent, panelId: Long) =
        whenSending { rolePanels.handleRoleList(event, panelId) }

    private inline fun whenSending(action: () -> Unit) {
        if (discordGateway.sendsToDiscord()) action()
    }
}
