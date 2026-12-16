package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.entities.Ticket
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.time.DiscordTimestamps
import de.topicelite.admin_panel.utils.replyEphemeral
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent

/**
 * Wertet die Modals der `/ticket`-Unterbefehle aus ([TicketCommandModals], `ticket_cmd_<unterbefehl>_<channelId>`).
 * Eingabefehler antworten sofort ephemer; vor der eigentlichen Arbeit kommt `deferReply`, weil
 * Discord die erste Antwort binnen 3 s will.
 */
internal class TicketCommandSubmissions(
    private val guild: () -> Guild,
    private val guard: TicketGuard,
    private val ticketService: TicketService,
    private val ticketCategoryService: TicketCategoryService,
    private val ticketTranscriptService: TicketTranscriptService,
    private val userService: UserService,
    private val bot: BotTexts,
) {
    fun handle(event: ModalInteractionEvent) {
        val (subcommand, channelId) = TicketCommandModals.parseModalId(event.modalId)
            ?: return event.replyEphemeral(bot.get("bot.tickets.invalid-modal-id"))
        if (subcommand == "closereject") return submitCloseReject(event, channelId)
        val ticket = guard.forCommand(event, channelId, allowCreator = subcommand == "close") ?: return

        when (subcommand) {
            "add" -> submitAdd(event, ticket)
            "remove" -> submitRemove(event, ticket)
            "claim" -> submitClaim(event, ticket)
            "close" -> submitClose(event, ticket)
            "reopen" -> submitReopen(event, ticket)
            "closerequest" -> submitCloseRequest(event, ticket)
            "delete" -> submitDelete(event, ticket)
            "rename" -> submitRename(event, ticket)
            "transfer" -> submitTransfer(event, ticket)
            "autoclose" -> submitAutoClose(event, ticket)
            else -> event.replyEphemeral(bot.get("bot.tickets.unknown-subcommand"))
        }
    }

    private fun submitAdd(event: ModalInteractionEvent, ticket: Ticket) {
        val userIds = TicketCommandModals.selectedIds(event, TicketCommandModals.USERS)
        val roleIds = TicketCommandModals.selectedIds(event, TicketCommandModals.ROLES)
        if (userIds.isEmpty() && roleIds.isEmpty()) return event.replyEphemeral(bot.get("bot.tickets.select-targets"))

        deferEphemeral(event)
        val result = AddResult()
        userIds.forEach { addUser(ticket, it, result) }
        roleIds.forEach { addRole(ticket, it, result) }
        val text = buildString {
            append(TicketReplies.resultText(bot, result.done, result.skipped, added = true))
            if (result.refused.isNotEmpty()) {
                if (isNotEmpty()) append('\n')
                append(bot.get("bot.tickets.add.refused", result.refused.joinToString(", ")))
            }
        }
        event.hook.sendMessage(text.take(Message.MAX_CONTENT_LENGTH)).queue()
    }

    private class AddResult {
        val done = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        val refused = mutableListOf<String>()
    }

    /** `addToTicket` braucht den Member im Cache — wer nicht auf dem Server ist, wird nur gemeldet. */
    private fun addUser(ticket: Ticket, id: Long, result: AddResult) {
        val member = guild().getMemberById(id)
        if (member == null) {
            result.skipped += "<@$id>"
            return
        }
        ticketService.addToTicket(ticket, id, false)
        result.done += member.asMention
    }

    /**
     * `@everyone` öffnete das Ticket für den ganzen Server; verwaltete Rollen (Bots, Integrationen,
     * Booster) vergibt Discord selbst — beides gehört nicht in ein Ticket.
     */
    private fun addRole(ticket: Ticket, id: Long, result: AddResult) {
        val role = guild().getRoleById(id)
        if (role == null) {
            result.skipped += "<@&$id>"
            return
        }
        if (role.isPublicRole || role.isManaged) {
            result.refused += if (role.isPublicRole) "@everyone" else role.asMention
            return
        }
        ticketService.addToTicket(ticket, id, true)
        result.done += role.asMention
    }

    private fun submitRemove(event: ModalInteractionEvent, ticket: Ticket) {
        val targets = TicketCommandModals.parseTargets(TicketCommandModals.selectedValues(event, TicketCommandModals.TARGETS))
        if (targets.isEmpty()) return event.replyEphemeral(bot.get("bot.tickets.select-targets"))

        deferEphemeral(event)
        val done = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        targets.forEach { (id, isRole) ->
            val mention = if (isRole) guild().getRoleById(id)?.asMention else guild().getMemberById(id)?.asMention
            if (mention == null) {
                skipped += if (isRole) "<@&$id>" else "<@$id>"
            } else {
                ticketService.removeFromTicket(ticket, id, isRole)
                done += mention
            }
        }
        event.hook.sendMessage(TicketReplies.resultText(bot, done, skipped, added = false)).queue()
    }

    private fun submitClaim(event: ModalInteractionEvent, ticket: Ticket) {
        val selectedIds = TicketCommandModals.selectedIds(event, TicketCommandModals.USER)
        val targetMember = TicketCommandModals.selectedMember(event, TicketCommandModals.USER)
            ?: selectedIds.firstOrNull()?.let { guild().getMemberById(it) }
        if (selectedIds.isNotEmpty() && targetMember == null)
            return event.replyEphemeral(bot.get("bot.tickets.claim.member-missing"))
        val reason = TicketCommandModals.text(event, TicketCommandModals.REASON)

        deferEphemeral(event)
        val claimer = targetMember ?: event.member!!
        val delaySec = ticketService.claimAs(ticket, claimer, userService.getUserByDiscordIdLong(claimer.discordId), reason)
        event.hook.sendMessage(TicketReplies.withRenameNotice(bot, bot.get("bot.tickets.claimed"), delaySec)).queue()
    }

    private fun submitClose(event: ModalInteractionEvent, ticket: Ticket) {
        val reason = TicketCommandModals.resolveCloseReason(
            bot = bot,
            type = TicketCommandModals.text(event, TicketCommandModals.CLOSE_TYPE),
            text = TicketCommandModals.text(event, TicketCommandModals.REASON),
        ).getOrElse { return event.replyEphemeral(it.message ?: bot.get("bot.tickets.close.choose-type")) }
        if (ticket.isClosed()) return event.replyEphemeral(bot.get("bot.tickets.already-closed"))

        deferEphemeral(event)
        ticketService.closeTicket(ticket, userService.getUserByDiscordIdLong(event.user.discordId), reason)
        event.hook.sendMessage(bot.get("bot.tickets.closed")).queue()
    }

    private fun submitReopen(event: ModalInteractionEvent, ticket: Ticket) {
        val reason = TicketCommandModals.text(event, TicketCommandModals.REASON)
        deferEphemeral(event)
        ticketService.reopenTicket(ticket, reason)
        event.hook.sendMessage(bot.get("bot.tickets.reopened")).queue()
    }

    private fun submitCloseRequest(event: ModalInteractionEvent, ticket: Ticket) {
        val reason = TicketCommandModals.text(event, TicketCommandModals.REASON)
            ?: return event.replyEphemeral(bot.get("bot.tickets.close-request.reason-missing"))
        deferEphemeral(event)
        ticketService.sendCloseRequest(ticket, reason)
        event.hook.sendMessage(bot.get("bot.tickets.close-request.sent")).queue()
    }

    /** Discord erzwingt den Haken schon (Pflicht-Gruppe) — hier nur die Gegenprobe. */
    private fun submitDelete(event: ModalInteractionEvent, ticket: Ticket) {
        if (TicketCommandModals.CONFIRM_YES !in TicketCommandModals.selectedValues(event, TicketCommandModals.CONFIRM))
            return event.replyEphemeral(bot.get("bot.tickets.delete.confirm-missing"))
        val reason = TicketCommandModals.text(event, TicketCommandModals.REASON)

        deferEphemeral(event)
        ticketTranscriptService.generateAndSave(ticket)
        ticketService.deleteTicket(ticket, reason)
        event.hook.sendMessage(bot.get("bot.tickets.delete.done")).queue()
    }

    private fun submitCloseReject(event: ModalInteractionEvent, channelId: Long) {
        val ticket = guard.forCloseRequestByCreator(
            event, ticketService.findByChannelId(channelId), bot.get("bot.tickets.no-ticket"), bot.get("bot.tickets.only-creator-rejects"),
        ) ?: return
        val openPoints = TicketCommandModals.text(event, TicketCommandModals.OPEN_POINTS)
            ?: return event.replyEphemeral(bot.get("bot.tickets.close-reject.missing"))

        deferEphemeral(event)
        ticketService.rejectCloseRequest(ticket, openPoints)
        event.hook.sendMessage(bot.get("bot.tickets.close-reject.done")).queue()
    }

    private fun submitRename(event: ModalInteractionEvent, ticket: Ticket) {
        val newName = TicketCommandModals.text(event, TicketCommandModals.NAME)
            ?: return event.replyEphemeral(bot.get("bot.tickets.rename.missing"))
        val sanitized = TicketReplies.channelName(newName)
        if (sanitized.isBlank())
            return event.replyEphemeral(bot.get("bot.tickets.rename.invalid"))

        deferEphemeral(event)
        var delaySec: Long? = null
        val renamed = ticketService.renameTicket(ticket, sanitized) { delaySec = it }
        val text = when {
            !renamed -> bot.get("bot.tickets.rename.cooldown")
            delaySec != null -> bot.get("bot.tickets.rename.delayed", delaySec.toString(), sanitized)
            else -> bot.get("bot.tickets.rename.done", sanitized)
        }
        event.hook.sendMessage(text).queue()
    }

    private fun submitTransfer(event: ModalInteractionEvent, ticket: Ticket) {
        val categoryId = TicketCommandModals.selectedValues(event, TicketCommandModals.CATEGORY)
            .firstOrNull()?.toLongOrNull()
            ?: return event.replyEphemeral(bot.get("bot.tickets.transfer.invalid"))

        deferEphemeral(event)
        val newCategory = ticketCategoryService.getAllSorted().find { it.id == categoryId }
            ?: return event.hook.sendMessage(bot.get("bot.tickets.transfer.not-found")).queue()
        if (newCategory.id == ticket.category.id)
            return event.hook.sendMessage(bot.get("bot.tickets.transfer.same")).queue()

        ticketService.transferTicket(ticket, newCategory)
        event.hook.sendMessage(bot.get("bot.tickets.transfer.done", newCategory.label)).queue()
    }

    private fun submitAutoClose(event: ModalInteractionEvent, ticket: Ticket) {
        val autoCloseAt = TicketCommandModals.resolveAutoClose(
            bot = bot,
            preset = TicketCommandModals.text(event, TicketCommandModals.PRESET),
            custom = TicketCommandModals.text(event, TicketCommandModals.CUSTOM_TIME),
        ).getOrElse { return event.replyEphemeral(it.message ?: bot.get("bot.tickets.autoclose.invalid")) }

        deferEphemeral(event)
        ticketService.setAutoClose(ticket, autoCloseAt)
        event.hook.sendMessage(bot.get("bot.tickets.autoclose.done", DiscordTimestamps.full(autoCloseAt))).queue()
    }

    private fun deferEphemeral(event: ModalInteractionEvent) {
        event.deferReply().setEphemeral(true).queue()
    }
}
