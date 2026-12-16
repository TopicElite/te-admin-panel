package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.discord.entities.Ticket
import de.topicelite.admin_panel.discord.entities.TicketCategory
import de.topicelite.admin_panel.discord.entities.TicketModalField
import de.topicelite.admin_panel.discord.enums.ModalFieldStyle
import de.topicelite.admin_panel.discord.enums.TicketStatus
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.repositories.TicketModalResponseRepository
import de.topicelite.admin_panel.discord.repositories.TicketRepository
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.repositories.PlaneTicketLinkRepository
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import de.topicelite.admin_panel.utils.logger
import de.topicelite.admin_panel.utils.replyEphemeral
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.components.selections.SelectMenu
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent
import net.dv8tion.jda.api.interactions.callbacks.IModalCallback
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback
import net.dv8tion.jda.api.modals.Modal
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.concurrent.Executors

/** Alle `/ticket`-Unterbefehle (registriert in `OnReadyListener`, alle ohne Optionen). */
private val TICKET_SUBCOMMANDS = setOf(
    "add", "remove", "claim", "unclaim", "close", "reopen", "closerequest", "delete",
    "rename", "transfer", "internal", "autoclose", "cancelautoclose", "cancelcloserequest", "plane",
)

/**
 * Discord-Seite des Ticket-Systems: Formular und Einspruch eröffnen Tickets ([openTicket]),
 * `/ticket`-Befehle öffnen Modals ([TicketCommandModals], ausgewertet in [handleCommandModal]),
 * dazu die Knöpfe an den Ticket-Nachrichten. Die Fachlogik steht in [TicketService].
 */
@Service
class TicketCommandService(
    private val ticketService: TicketService,
    private val ticketPermissionService: TicketPermissionService,
    private val ticketTranscriptService: TicketTranscriptService,
    private val ticketCategoryService: TicketCategoryService,
    private val ticketRepository: TicketRepository,
    private val ticketModalResponseRepository: TicketModalResponseRepository,
    private val userService: UserService,
    private val discordGateway: DiscordGateway,
    private val fiveMUserService: FiveMUserService,
    private val ticketSystemConfigService: TicketSystemConfigService,
    private val planeConfig: PlaneConfig,
    private val planeTicketLinkRepository: PlaneTicketLinkRepository,
    private val templates: DiscordTemplateService,
    private val bot: BotTexts,
) {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = logger()

    private val guard = TicketGuard(ticketService, ticketRepository, ticketPermissionService, bot)
    private val opening = TicketOpening(
        { guild }, ticketService, ticketModalResponseRepository, fiveMUserService, planeConfig, templates, bot,
    )
    private val submissions = TicketCommandSubmissions(
        { guild }, guard, ticketService, ticketCategoryService, ticketTranscriptService, userService, bot,
    )

    /** Für `/ticket intern` — die Thread-Suche blockiert und darf nicht in den JDA-Event-Thread. */
    private val internWorker = Executors.newSingleThreadExecutor { r -> Thread(r, "ticket-intern").apply { isDaemon = true } }

    /** Eine Konfiguration, die Discord ablehnen würde (Altbestand), endet ephemer statt in „Interaktion fehlgeschlagen“. */
    fun showCreateModal(event: ButtonInteractionEvent, categoryId: Long) {
        val category = categoryOrNull(categoryId) ?: return event.replyEphemeral(TicketReplies.categoryNotFound(bot, categoryId))
        if (category.modalFields.isEmpty()) {
            return event.replyEphemeral(bot.get("bot.tickets.create.no-form"))
        }
        val modal = try {
            TicketModalForm.buildModal("ticket_modal_$categoryId", bot.get("bot.tickets.create.title", category.label), category.modalFields)
        } catch (e: Exception) {
            logger.error("Ticket form of category {} invalid: {}", categoryId, e.message)
            return event.replyEphemeral(bot.get("bot.tickets.create.broken-form"))
        }
        event.replyModal(modal).queue()
    }

    @Transactional
    fun createTicket(event: ModalInteractionEvent, categoryId: Long) {
        event.deferReply().setEphemeral(true).queue()
        val category = categoryOrNull(categoryId)
            ?: return event.hook.sendMessage(TicketReplies.categoryNotFound(bot, categoryId)).queue()
        val user = userService.getUserByDiscordIdLong(event.user.discordId)
            ?: return event.hook.sendMessage(bot.get("bot.tickets.not-in-database")).queue()

        val answers = TicketModalForm.readAnswers(event, category.modalFields)
        val channel = openTicket(TicketOpener.of(event.user), category, user, answers) { event.hook.sendMessage(it).queue() }?.channel ?: return
        event.hook.sendMessage(bot.get("bot.tickets.created", channel.asMention)).queue()
    }

    /**
     * Legt das Ticket an — für Formular, Einspruch und den Report aus dem Spiel (`IngameReportService`).
     * [opener] ist der Ersteller; Fehler gehen als Text an [onError] (Interaktion: über den Hook,
     * Spiel: zurück an den Spieler), dann kommt `null`.
     */
    fun openTicket(
        opener: TicketOpener,
        category: TicketCategory,
        user: User,
        answers: List<TicketFormAnswer>,
        onError: (String) -> Unit,
    ): OpenedTicket? = opening.open(opener, category, user, answers, onError)

    /**
     * Button „Einspruch“ (`ticket_appeal_<discordId>`, gesetzt von
     * `NotificationService.sendSanctionInformationToUser`). Vor `replyModal` nur der Ein-Zeilen-Lookup
     * der Ticket-Konfiguration.
     */
    fun showAppealModal(event: ButtonInteractionEvent, discordId: DiscordId) {
        if (event.user.discordId != discordId) return event.replyEphemeral(bot.get("bot.tickets.only-affected-appeals"))
        if (ticketSystemConfigService.getConfig()?.appealCategoryId == null) return event.replyEphemeral(bot.get("bot.tickets.appeal-unavailable"))
        showModal(event, "appeal") { TicketCommandModals.appealModal(bot, discordId) }
    }

    /**
     * Einspruch absenden → Ticket in der Einspruchs-Kategorie über [openTicket]: Sanktion,
     * Begründung und Dateien stehen als Antworten in der Eröffnungsnachricht. Spieler, Einstellung
     * und offene Einsprüche werden erneut geprüft — das Modal kann lange offen gewesen sein.
     */
    @Transactional
    fun createAppealTicket(event: ModalInteractionEvent, discordId: DiscordId) {
        if (event.user.discordId != discordId) return event.replyEphemeral(bot.get("bot.tickets.only-affected-appeals"))
        val text = TicketCommandModals.text(event, TicketCommandModals.APPEAL_TEXT)
            ?: return event.replyEphemeral(bot.get("bot.tickets.appeal.text-missing"))
        val files = TicketCommandModals.attachments(event, TicketCommandModals.APPEAL_FILES)

        event.deferReply().setEphemeral(true).queue()
        val fail = { message: String -> event.hook.sendMessage(TicketReplies.withInput(bot, message, text)).queue() }
        val category = ticketSystemConfigService.getConfig()?.appealCategoryId?.let { categoryOrNull(it) }
            ?: return fail(bot.get("bot.tickets.appeal-unavailable"))
        val user = userService.getUserByDiscordIdLong(event.user.discordId)
            ?: return fail(bot.get("bot.tickets.not-in-database"))
        openAppeal(user, category)?.let {
            return fail(bot.get("bot.tickets.appeal.already-open", it.textChannelId.toString()))
        }

        val answers = appealAnswers(category, sanctionSummary(event.message), text, files)
        val channel = openTicket(TicketOpener.of(event.user), category, user, answers) { event.hook.sendMessage(it).queue() }?.channel ?: return
        event.hook.sendMessage(bot.get("bot.tickets.appeal.created", channel.asMention)).queue()
    }

    /** Ein offener Einspruch reicht — weitere Punkte gehören in das bestehende Ticket. */
    private fun openAppeal(user: User, category: TicketCategory): Ticket? =
        ticketRepository.findAllByOpenedBy(user).firstOrNull { it.category.id == category.id && !it.isClosed() }

    /** Die Felder dienen nur der Anzeige und werden nie gespeichert (die Antworten schon, mit Label). */
    private fun appealAnswers(category: TicketCategory, sanction: String?, text: String, files: List<Message.Attachment>) = buildList {
        fun field(label: String, sortOrder: Int, style: ModalFieldStyle = ModalFieldStyle.PARAGRAPH) =
            TicketModalField(category = category, label = label, style = style, sortOrder = sortOrder)
        sanction?.let { add(TicketFormAnswer(field(bot.get("bot.tickets.appeal.field.sanction"), 0), it)) }
        add(TicketFormAnswer(field(bot.get("bot.tickets.appeal.field.reason"), 1), text))
        if (files.isNotEmpty()) {
            add(TicketFormAnswer(field(bot.get("bot.tickets.appeal.field.evidence"), 2, ModalFieldStyle.FILE_UPLOAD), files.joinToString(", ") { it.fileName }, files))
        }
    }

    /**
     * Sanktion aus der Info-Nachricht, an der der Button hing: erster `TextDisplay` ohne die erste
     * Zeile (Erwähnung des Spielers) und ohne den Standard-Hinweis ab „Klicke auf Gelesen“.
     */
    private fun sanctionSummary(message: Message?): String? {
        val content = message?.componentTree?.findAll(TextDisplay::class.java)?.firstOrNull()?.content ?: return null
        val summary = content.lines().drop(1)
            .joinToString("\n") { line -> if (line.startsWith("## ")) "**${line.removePrefix("## ").trim()}**" else line }
            .substringBefore("**Klicke auf Gelesen")
            .trim()
        return TicketModalForm.shorten(summary, TicketModalForm.ANSWER_DISPLAY_MAX).ifBlank { null }
    }

    /**
     * `/ticket <unterbefehl>` — gilt immer für das Ticket des Kanals. Befehle mit Eingaben öffnen
     * sofort ein Modal; vorher nur die Ticket-Zeile und die Rechte prüfen (3-Sekunden-Regel).
     * `/ticket plane` beantwortet `TicketPlaneListener`.
     */
    fun handleSlashCommand(event: SlashCommandInteractionEvent) {
        val subcommand = event.subcommandName
        if (subcommand == null || subcommand !in TICKET_SUBCOMMANDS) return event.replyEphemeral(bot.get("bot.tickets.unknown-subcommand"))
        if (subcommand == "plane") return
        val channelId = event.channelIdLong
        val ticket = guard.forCommand(event, channelId, allowCreator = subcommand == "close") ?: return

        when (subcommand) {
            "add" -> showModal(event, subcommand) { TicketCommandModals.addModal(bot, channelId) }
            "remove" -> showRemoveModal(event, ticket)
            "claim" -> showModal(event, subcommand) { TicketCommandModals.claimModal(bot, channelId) }
            "unclaim" -> handleUnclaim(event, ticket)
            "close" -> showModal(event, subcommand) { TicketCommandModals.closeModal(bot, channelId, hasPlaneLink(ticket)) }
            "reopen" -> showModal(event, subcommand) {
                TicketCommandModals.reasonModal(bot, "reopen", channelId, bot.get("bot.tickets.modal.reopen.title"), required = false)
            }
            "closerequest" -> showModal(event, subcommand) {
                TicketCommandModals.reasonModal(bot, "closerequest", channelId, bot.get("bot.tickets.modal.close-request.title"), required = true)
            }
            "delete" -> showModal(event, subcommand) { TicketCommandModals.deleteModal(bot, channelId) }
            "rename" -> showModal(event, subcommand) {
                TicketCommandModals.renameModal(bot, channelId, guild.getTextChannelById(ticket.textChannelId)?.name)
            }
            "transfer" -> showTransferModal(event, ticket)
            "internal" -> handleIntern(event, ticket)
            "autoclose" -> showModal(event, subcommand) { TicketCommandModals.autoCloseModal(bot, channelId) }
            "cancelautoclose" -> handleCancelAutoClose(event, ticket)
            "cancelcloserequest" -> handleCancelCloseRequest(event, ticket)
        }
    }

    /** Modal eines `/ticket`-Unterbefehls oder Knopfs absenden (`ticket_cmd_<unterbefehl>_<channelId>`). */
    fun handleCommandModal(event: ModalInteractionEvent) = submissions.handle(event)

    /** Eine Konfiguration, die JDA ablehnt, endet ephemer statt in „Interaktion fehlgeschlagen“. */
    private fun <T> showModal(event: T, subcommand: String, build: () -> Modal) where T : IModalCallback, T : IReplyCallback {
        val modal = try {
            build()
        } catch (e: Exception) {
            logger.error("/ticket {}: could not build modal: {}", subcommand, e.message)
            return event.replyEphemeral(bot.get("bot.tickets.modal.broken"))
        }
        event.replyModal(modal).queue()
    }

    private fun showRemoveModal(event: SlashCommandInteractionEvent, ticket: Ticket) {
        val participants = currentParticipants(ticket)
        if (participants.isEmpty())
            return event.replyEphemeral(bot.get("bot.tickets.remove.nobody"))
        val truncated = participants.size > SelectMenu.OPTIONS_MAX_AMOUNT
        showModal(event, "remove") {
            TicketCommandModals.removeModal(bot, ticket.textChannelId, participants.take(SelectMenu.OPTIONS_MAX_AMOUNT), truncated)
        }
    }

    /**
     * User und Rollen, die im Ticket stehen — ohne `@everyone` und den Bot. Erst User, dann Rollen.
     * User kommen aus dem Ticket (Ersteller + [Ticket.additionalUserIds]), **nicht** aus den
     * Kanal-Rechten: `CacheFlag.MEMBER_OVERRIDES` ist aus, JDA kennt dort nur den Bot selbst.
     */
    private fun currentParticipants(ticket: Ticket): List<TicketParticipant> {
        val channel = guild.getTextChannelById(ticket.textChannelId) ?: return emptyList()
        val overrides = try {
            channel.permissionOverrides
        } catch (e: Exception) {
            logger.warn("Ticket {}: permission overrides not readable: {}", ticket.textChannelId, e.message)
            return emptyList()
        }
        val userIds = (listOf(ticket.openedBy.discordIdLong) + ticket.additionalUserIds).distinct()
        val users = userIds.filter { it != guild.selfMember.idLong }.mapNotNull { DiscordId.orNull(it) }.mapNotNull { userParticipant(ticket, it) }
        val roles = overrides
            .filter { Permission.VIEW_CHANNEL in it.allowed && it.isRoleOverride && it.idLong != guild.publicRole.idLong }
            .mapNotNull { override ->
                guild.getRoleById(override.idLong)?.let { TicketParticipant(id = it.idLong, isRole = true, label = "@${it.name}", description = bot.get("bot.tickets.participant.role")) }
            }
        return users + roles
    }

    private fun userParticipant(ticket: Ticket, userId: DiscordId): TicketParticipant? {
        val member: Member = guild.getMemberById(userId.value) ?: return null
        val isCreator = ticket.isOpenedBy(member.discordId)
        return TicketParticipant(
            id = member.idLong,
            isRole = false,
            label = member.effectiveName,
            description = bot.get(if (isCreator) "bot.tickets.participant.user-creator" else "bot.tickets.participant.user", member.user.name),
        )
    }

    private fun showTransferModal(event: SlashCommandInteractionEvent, ticket: Ticket) {
        val categories = ticketCategoryService.getAllSorted().filter { it.id != ticket.category.id }
        if (categories.isEmpty())
            return event.replyEphemeral(bot.get("bot.tickets.transfer.no-other"))
        showModal(event, "transfer") {
            TicketCommandModals.transferModal(bot, ticket.textChannelId, categories.take(SelectMenu.OPTIONS_MAX_AMOUNT))
        }
    }

    private fun handleUnclaim(event: SlashCommandInteractionEvent, ticket: Ticket) {
        if (ticket.claimedBy == null) return event.replyEphemeral(bot.get("bot.tickets.unclaim.not-claimed"))
        var delaySec: Long? = null
        ticketService.unclaimTicket(ticket) { delaySec = it }
        event.replyEphemeral(TicketReplies.withRenameNotice(bot, bot.get("bot.tickets.unclaimed"), delaySec))
    }

    /**
     * Legt den internen Thread an oder trägt die Person in den vorhandenen ein. Der Ersteller des
     * Tickets kommt nie hinein. Die Discord-Aufrufe blockieren, deshalb erst `deferReply`, dann [internWorker].
     */
    private fun handleIntern(event: SlashCommandInteractionEvent, ticket: Ticket) {
        val member = event.member ?: return event.replyEphemeral(bot.get("bot.tickets.internal.server-only"))
        if (ticketService.isTicketCreator(ticket, member.discordId))
            return event.replyEphemeral(bot.get("bot.tickets.internal.creator"))
        event.deferReply().setEphemeral(true).queue()
        internWorker.execute {
            val text = try {
                internThreadText(ticketService.ensureInternThread(ticket, member))
            } catch (e: Exception) {
                logger.error("Ticket #{}: /ticket internal failed", ticket.number, e)
                bot.get("bot.tickets.internal.failed", e.message ?: e.javaClass.simpleName)
            }
            event.hook.sendMessage(text).queue()
        }
    }

    private fun internThreadText(result: TicketService.InternThreadResult?): String = when {
        result == null -> bot.get("bot.tickets.internal.channel-missing")
        result.created -> bot.get("bot.tickets.internal.created", result.thread.asMention)
        result.reopened -> bot.get("bot.tickets.internal.reopened", result.thread.asMention)
        else -> bot.get("bot.tickets.internal.joined", result.thread.asMention)
    }

    private fun handleCancelAutoClose(event: SlashCommandInteractionEvent, ticket: Ticket) {
        if (ticket.status != TicketStatus.AUTOCLOSE) return event.replyEphemeral(bot.get("bot.tickets.autoclose.none"))
        ticketService.cancelAutoClose(ticket)
        event.replyEphemeral(bot.get("bot.tickets.autoclose.cancelled"))
    }

    private fun handleCancelCloseRequest(event: SlashCommandInteractionEvent, ticket: Ticket) {
        if (ticket.status != TicketStatus.CLOSEREQUEST) return event.replyEphemeral(bot.get("bot.tickets.close-request.none"))
        ticketService.cancelCloseRequest(ticket)
        event.replyEphemeral(bot.get("bot.tickets.close-request-cancelled"))
    }

    /** Öffnet das Schließen-Modal (Abschlussgrund) — ausgewertet in [handleCommandModal] (`close`). */
    fun handleCloseButton(event: ButtonInteractionEvent, channelId: Long) {
        val ticket = guard.forButton(event, channelId, allowCreator = true) ?: return
        if (ticket.isClosed()) return event.replyEphemeral(bot.get("bot.tickets.already-closed"))
        showModal(event, "close") { TicketCommandModals.closeModal(bot, ticket.textChannelId, hasPlaneLink(ticket)) }
    }

    fun handleClaimButton(event: ButtonInteractionEvent, channelId: Long) {
        val ticket = guard.forButton(event, channelId) ?: return
        val delaySec = ticketService.claimAs(ticket, event.member!!, userService.getUserByDiscordIdLong(event.user.discordId))
        event.replyEphemeral(TicketReplies.withRenameNotice(bot, bot.get("bot.tickets.claimed"), delaySec))
    }

    /** Abschlussgrund „An Entwicklung übergeben“ gibt es nur mit aktiver Plane-Verknüpfung. */
    private fun hasPlaneLink(ticket: Ticket): Boolean =
        ticket.id?.let { planeTicketLinkRepository.existsByTicketIdAndResolvedAtIsNull(it) } ?: false

    fun handleCloseRequestConfirm(event: ButtonInteractionEvent, ticketId: Long) {
        val ticket = guard.forCloseRequestByCreator(
            event, guard.byId(ticketId), bot.get("bot.tickets.not-found"), bot.get("bot.tickets.close-request.only-creator-confirms"),
        ) ?: return
        ticketService.confirmCloseRequest(ticket, userService.getUserByDiscordIdLong(event.user.discordId))
        event.replyEphemeral(bot.get("bot.tickets.closing"))
    }

    fun handleCloseRequestCancel(event: ButtonInteractionEvent, ticketId: Long) {
        val ticket = guard.forCloseRequestByTeam(event, ticketId) ?: return
        ticketService.cancelCloseRequest(ticket)
        event.replyEphemeral(bot.get("bot.tickets.close-request-cancelled"))
    }

    /** „Ablehnen“ an der Schließanfrage — Modal „Was ist noch offen?“ (`closereject`). */
    fun handleCloseRequestReject(event: ButtonInteractionEvent, ticketId: Long) {
        val ticket = guard.forCloseRequestByCreator(
            event, guard.byId(ticketId), bot.get("bot.tickets.not-found"), bot.get("bot.tickets.only-creator-rejects"),
        ) ?: return
        showModal(event, "closereject") { TicketCommandModals.closeRejectModal(bot, ticket.textChannelId) }
    }

    fun handleReopenButton(event: ButtonInteractionEvent, channelId: Long) {
        val ticket = guard.forButton(event, channelId) ?: return
        ticketService.reopenTicket(ticket, null)
        event.replyEphemeral(bot.get("bot.tickets.reopened"))
    }

    /** Öffnet das Löschen-Modal (Pflicht-Bestätigung + Grund) — ausgewertet in [handleCommandModal] (`delete`). */
    fun handleDeleteButton(event: ButtonInteractionEvent, channelId: Long) {
        val ticket = guard.forButton(event, channelId) ?: return
        showModal(event, "delete") { TicketCommandModals.deleteModal(bot, ticket.textChannelId) }
    }

    private fun categoryOrNull(categoryId: Long): TicketCategory? =
        runCatching { ticketCategoryService.getById(categoryId) }.getOrNull()
}
