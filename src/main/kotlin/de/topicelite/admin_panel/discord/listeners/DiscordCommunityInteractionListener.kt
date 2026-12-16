package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.services.DiscordCommunityIds
import de.topicelite.admin_panel.discord.services.DiscordCommunityInteractionService
import de.topicelite.admin_panel.utils.replyEphemeral
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import org.springframework.stereotype.Component

/**
 * Buttons und Fenster der Community-Panels (Präfix `te_cm_`, IDs in `DiscordCommunityIds`):
 * Verifizieren, Regel-Fenster samt Ausweich-Nachricht, Rollen-Buttons, Auswahl-Fenster der
 * Dialog-Panels. Fremde IDs bleiben unbeantwortet — die gehören anderen Listenern.
 */
@BelongsToModule("discord-community")
@Component
class DiscordCommunityInteractionListener(
    private val discordGateway: DiscordGateway,
    private val interactionService: DiscordCommunityInteractionService,
) : ListenerAdapter() {

    override fun onButtonInteraction(event: ButtonInteractionEvent) {
        val id = event.componentId
        if (!id.startsWith(DiscordCommunityIds.PREFIX)) return
        // Zwei Instanzen mit demselben Bot — ohne die Prüfung antworten beide.
        if (!discordGateway.sendsToDiscord()) return

        when {
            id == DiscordCommunityIds.VERIFY -> interactionService.handleVerify(event)
            id == DiscordCommunityIds.VERIFY_ALT -> interactionService.handleVerifyAlt(event)
            id.startsWith(DiscordCommunityIds.VERIFY_ANSWER_PREFIX) ->
                interactionService.handleVerifyAnswer(event, id.removePrefix(DiscordCommunityIds.VERIFY_ANSWER_PREFIX))
            id.startsWith(DiscordCommunityIds.ROLE_PREFIX) -> {
                val buttonId = id.removePrefix(DiscordCommunityIds.ROLE_PREFIX).toLongOrNull()
                    ?: return event.replyEphemeral("Unbekannter Button.")
                interactionService.handleRoleButton(event, buttonId)
            }
            id.startsWith(DiscordCommunityIds.ROLE_DIALOG_PREFIX) -> {
                val panelId = id.removePrefix(DiscordCommunityIds.ROLE_DIALOG_PREFIX).toLongOrNull()
                    ?: return event.replyEphemeral("Unbekannter Button.")
                interactionService.handleRoleDialogOpen(event, panelId)
            }
            id.startsWith(DiscordCommunityIds.ROLE_LIST_PREFIX) -> {
                val panelId = id.removePrefix(DiscordCommunityIds.ROLE_LIST_PREFIX).toLongOrNull()
                    ?: return event.replyEphemeral("Unbekannter Button.")
                interactionService.handleRoleList(event, panelId)
            }
            else -> event.replyEphemeral("Unbekannter Button.")
        }
    }

    override fun onModalInteraction(event: ModalInteractionEvent) {
        val id = event.modalId
        if (!id.startsWith(DiscordCommunityIds.PREFIX)) return
        if (!discordGateway.sendsToDiscord()) return

        when {
            id == DiscordCommunityIds.VERIFY_RULES_MODAL -> interactionService.handleRulesSubmit(event)
            id.startsWith(DiscordCommunityIds.ROLE_DIALOG_MODAL_PREFIX) -> {
                val panelId = id.removePrefix(DiscordCommunityIds.ROLE_DIALOG_MODAL_PREFIX).toLongOrNull()
                    ?: return event.replyEphemeral("Unbekanntes Formular.")
                interactionService.handleRoleDialogSubmit(event, panelId)
            }
            else -> event.replyEphemeral("Unbekanntes Formular.")
        }
    }
}
