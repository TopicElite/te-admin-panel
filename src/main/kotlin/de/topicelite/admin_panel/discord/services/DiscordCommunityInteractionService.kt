package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.texts.BotTexts
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent
import org.springframework.stereotype.Service

/**
 * Klicks und Fenster der Community-Panels: Verifizieren ([VerificationInteractions]) und
 * Rollenvergabe ([RolePanelInteractions]).
 *
 * Läuft auf dem JDA-Event-Thread. Zwei Muster, beide Pflicht:
 * - **Antwort ohne Fenster:** Cooldown → `deferReply(true)` **vor** jedem DB-Zugriff → eine kleine
 *   DB-Lesung → Rollen per `modifyMemberRoles` (ein PATCH auf den Zielstand). Antworten über
 *   `hook.editOriginal`.
 * - **Fenster öffnen:** `replyModal` ist die erste Antwort; davor nur Speicher-Stände
 *   (`DiscordVerificationConfigService.snapshot`, `DiscordRolePanelService.snapshot`) und der
 *   Member-Cache. Beim Absenden sofort `deferReply(true)`, dann frisch aus der DB lesen und alles
 *   erneut prüfen (das Fenster kann lange offen gewesen sein).
 *
 * Discord-Aufrufe nur mit `queue()`. Sende-Einstellung doppelt geprüft: im
 * `DiscordCommunityInteractionListener` und hier — sendet die Instanz nicht an Discord, bleibt der Klick unbeantwortet.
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

    /** Klick auf „Verifizieren“. */
    fun handleVerify(event: ButtonInteractionEvent) = whenSending { verification.handleVerify(event) }

    fun handleRulesSubmit(event: ModalInteractionEvent) = whenSending { verification.handleRulesSubmit(event) }

    /** „Formular lädt nicht?“ — Regeln als Nachricht mit Antwort-Buttons. */
    fun handleVerifyAlt(event: ButtonInteractionEvent) = whenSending { verification.handleVerifyAlt(event) }

    /** Antwort-Button der Ausweich-Nachricht (`te_cm_vans-{token}`). */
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
