package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.discord.entities.Ticket
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.listeners.PlaneModalParts.readCheckbox
import de.topicelite.admin_panel.discord.listeners.PlaneModalParts.readChoice
import de.topicelite.admin_panel.discord.listeners.PlaneModalParts.sendChunked
import de.topicelite.admin_panel.discord.repositories.TicketModalResponseRepository
import de.topicelite.admin_panel.discord.repositories.TicketRepository
import de.topicelite.admin_panel.discord.services.TicketPermissionService
import de.topicelite.admin_panel.entities.PlaneTicketReply
import de.topicelite.admin_panel.entities.PlaneTicketReplyKind
import de.topicelite.admin_panel.entities.PlaneTicketReplyStatus
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.repositories.PlaneTicketLinkRepository
import de.topicelite.admin_panel.repositories.PlaneTicketReplyRepository
import de.topicelite.admin_panel.services.plane.PlaneApiService
import de.topicelite.admin_panel.services.plane.PlaneIssueSearchService
import de.topicelite.admin_panel.services.plane.TicketHandoverInput
import de.topicelite.admin_panel.services.plane.TicketHandoverResult
import de.topicelite.admin_panel.services.plane.TicketPlaneIds
import de.topicelite.admin_panel.services.plane.TicketPlaneService
import de.topicelite.admin_panel.utils.replyEphemeral
import net.dv8tion.jda.api.components.checkbox.Checkbox
import net.dv8tion.jda.api.components.label.Label
import net.dv8tion.jda.api.components.selections.SelectOption
import net.dv8tion.jda.api.components.selections.StringSelectMenu
import net.dv8tion.jda.api.components.textinput.TextInput
import net.dv8tion.jda.api.components.textinput.TextInputStyle
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.MessageContextInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import net.dv8tion.jda.api.interactions.callbacks.IModalCallback
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback
import net.dv8tion.jda.api.interactions.commands.build.CommandData
import net.dv8tion.jda.api.interactions.commands.Command
import net.dv8tion.jda.api.modals.Modal
import org.slf4j.LoggerFactory
import java.util.concurrent.Executors
import org.springframework.stereotype.Component as SpringComponent
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.discord.texts.CommandTexts

/**
 * Discord-Seite von „An Plane übergeben“ ([TicketPlaneService], `plane.md` → „Support-Tickets“):
 * Knopf an der Eröffnungsnachricht und `/ticket plane` → Modal, Knöpfe am Antwortvorschlag,
 * Nachrichten-Kontextmenü „An Plane anhängen“. Recht überall: Kategorie-Recht wie beim Claim.
 * Vor `replyModal` nur DB-Lesen und der Suchindex im Speicher (3-Sekunden-Regel), Plane-Aufrufe
 * laufen nach `deferReply` im eigenen Thread.
 */
@BelongsToModule("plane")
@SpringComponent
class TicketPlaneListener(
    private val discordGateway: DiscordGateway,
    private val planeConfig: PlaneConfig,
    private val ticketPlaneService: TicketPlaneService,
    private val planeIssueSearchService: PlaneIssueSearchService,
    private val planeApiService: PlaneApiService,
    private val ticketRepository: TicketRepository,
    private val ticketModalResponseRepository: TicketModalResponseRepository,
    private val ticketPermissionService: TicketPermissionService,
    private val linkRepository: PlaneTicketLinkRepository,
    private val replyRepository: PlaneTicketReplyRepository,
    private val bot: BotTexts,
) : ListenerAdapter() {

    private val logger = LoggerFactory.getLogger(TicketPlaneListener::class.java)

    private val worker = Executors.newFixedThreadPool(2) { r -> Thread(r, "ticket-plane-ui").apply { isDaemon = true } }

    companion object {
        const val FIELD_PROJECT = "projekt"
        const val FIELD_TITLE = "title"
        const val FIELD_SUMMARY = "summary"
        const val FIELD_TARGET = "target"
        const val FIELD_SCREENSHOTS = "screenshots"
        const val FIELD_TEXT = "text"
        const val FIELD_CLOSE = "schliessanfrage"
        const val TARGET_NEW = "new"
        const val SUMMARY_MAX = 3000
        private const val TITLE_MIN = 3
        private const val TITLE_MAX = 200
        private const val NOT_TRANSFERRED_TEXT_MAX = 1200
        private const val ID_PREFIX = "ticket_plane_"

        /** Registriert in `OnReadyListener`. Zählt gegen Discords 5 Nachrichten-Kontextmenüs. */
        fun commandData(): List<CommandData> = listOf(CommandTexts.menu(Command.Type.MESSAGE, TicketPlaneIds.ATTACH_MENU, "bot.command.menu.attach-plane"))

        /** Zusammenfassung aus den Formularantworten: „**Feld:** Antwort“, gekappt auf [SUMMARY_MAX]. */
        fun summaryFrom(answers: List<Pair<String, String>>): String =
            answers.filter { it.second.isNotBlank() }
                .joinToString("\n") { (label, value) -> if (label.trimEnd().lastOrNull()?.let { it in "?:!" } == true) "$label $value" else "$label: $value" }
                .take(SUMMARY_MAX)

        /** Titel aus der ersten Antwort, eine Zeile, höchstens 200 Zeichen. */
        fun titleFrom(answers: List<Pair<String, String>>, fallback: String): String {
            val first = answers.firstOrNull { it.second.isNotBlank() }?.second?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
            val raw = first?.takeIf { it.length >= TITLE_MIN } ?: fallback
            return if (raw.length <= TITLE_MAX) raw else raw.take(TITLE_MAX - 1).trimEnd() + "…"
        }
    }

    private fun active(): Boolean = discordGateway.sendsToDiscord() && planeConfig.apiReady()

    override fun onSlashCommandInteraction(event: SlashCommandInteractionEvent) {
        if (event.name != "ticket" || event.subcommandName != "plane") return
        if (!discordGateway.sendsToDiscord()) return
        if (!planeConfig.apiReady()) return event.replyEphemeral(bot.get("bot.plane.not-active"))
        openHandover(event, ticketChannelId(event.channel))
    }

    override fun onButtonInteraction(event: ButtonInteractionEvent) {
        val id = event.componentId
        if (!id.startsWith(ID_PREFIX)) return
        if (!active()) return
        TicketPlaneIds.parseReply(id)?.let { (action, replyId) -> return handleReplyButton(event, action, replyId) }
        TicketPlaneIds.suffixId(id, TicketPlaneIds.OPEN_PREFIX)?.let { return openHandover(event, it) }
    }

    /** Im internen Thread gehört das Ticket zum Elternkanal. */
    private fun ticketChannelId(channel: MessageChannel): Long =
        (channel as? ThreadChannel)?.parentChannel?.idLong ?: channel.idLong

    private fun <T> openHandover(event: T, channelId: Long) where T : IModalCallback, T : IReplyCallback {
        val ticket = ticketRepository.findByTextChannelId(channelId) ?: return event.replyEphemeral(bot.get("bot.plane.ticket.no-ticket"))
        val member = event.member ?: return
        if (!ticketPermissionService.hasCategoryPermission(member, ticket.category)) return event.replyEphemeral(bot.get("bot.plane.ticket.not-allowed"))
        ticketPlaneService.activeLink(ticket.id!!)?.let {
            return event.replyEphemeral(bot.get("bot.plane.ticket.already-linked", it.issueKey, planeApiService.issueUrl(it.issueKey)))
        }
        val projects = planeConfig.todoProjects()
        if (projects.isEmpty()) return event.replyEphemeral(bot.get("bot.plane.no-project"))

        val answers = ticketModalResponseRepository.findByTicketOrderBySortOrderAsc(ticket).map { it.fieldLabel to it.value }
        val title = titleFrom(answers, "${ticket.category.label}: Ticket #${ticket.number}")
        val summary = summaryFrom(answers)
        // Nur der Index im Speicher — ist er kalt, gibt es diesmal keine Vorschläge
        val suggestions = runCatching { planeIssueSearchService.suggestCached("$title $summary") }.getOrDefault(emptyList())
        val preselected = ticket.category.planeProjectKey.takeIf { it in projects } ?: projects.keys.singleOrNull()

        val modal = try {
            handoverModal(ticket, projects, preselected, title, summary, suggestions)
        } catch (e: Exception) {
            logger.error("Modal 'Hand over to Plane' could not be built: {}", e.message, e)
            return event.replyEphemeral(bot.get("bot.plane.handover.form-failed"))
        }
        event.replyModal(modal).queue()
    }

    private fun handoverModal(
        ticket: Ticket,
        projects: Map<String, String>,
        preselected: String?,
        title: String,
        summary: String,
        suggestions: List<PlaneIssueSearchService.TicketHit>,
    ): Modal {
        val titleInput = TextInput.create(FIELD_TITLE, TextInputStyle.SHORT)
            .setRequiredRange(TITLE_MIN, TITLE_MAX)
            .setRequired(true)
            .setValue(title)
            .build()
        val summaryInput = TextInput.create(FIELD_SUMMARY, TextInputStyle.PARAGRAPH)
            .setPlaceholder(bot.get("bot.plane.handover.summary.placeholder"))
            .setMaxLength(SUMMARY_MAX)
            .setRequired(false)
            .also { if (summary.isNotBlank()) it.setValue(summary) }
            .build()
        val components = mutableListOf(
            Label.of(bot.get("bot.plane.field.project"), bot.get("bot.plane.handover.project.description"),
                PlaneModalParts.projectChoice(FIELD_PROJECT, projects, preselected)),
            Label.of(bot.get("bot.plane.field.title"), titleInput),
            Label.of(bot.get("bot.plane.handover.summary"), summaryInput),
        )
        if (suggestions.isNotEmpty()) {
            components += Label.of(bot.get("bot.plane.handover.duplicate"), bot.get("bot.plane.handover.duplicate.description"), duplicateChoice(suggestions))
        }
        components += Label.of(bot.get("bot.plane.handover.screenshots"), bot.get("bot.plane.handover.screenshots.description"), Checkbox.of(FIELD_SCREENSHOTS))
        return Modal.create("${TicketPlaneIds.SUBMIT_PREFIX}${ticket.textChannelId}", bot.get("bot.plane.handover.modal-title", ticket.number.toString()).take(Modal.MAX_TITLE_LENGTH))
            .addComponents(components)
            .build()
    }

    private fun duplicateChoice(suggestions: List<PlaneIssueSearchService.TicketHit>): StringSelectMenu =
        StringSelectMenu.create(FIELD_TARGET)
            .addOptions(
                listOf(SelectOption.of(bot.get("bot.plane.handover.new-item"), TARGET_NEW).withDefault(true)) +
                    suggestions.map { hit ->
                        SelectOption.of("${hit.key} · ${hit.title}".take(SelectOption.LABEL_MAX_LENGTH), hit.key)
                            .withDescription(hit.state.take(SelectOption.DESCRIPTION_MAX_LENGTH).ifBlank { null })
                    }
            )
            .setRequiredRange(1, 1)
            .setRequired(true)
            .build()

    /**
     * ⚠️ Erst prüfen, ob diese Instanz sendet, und sonst still bleiben: Eine zweite Instanz hört auf
     * denselben Bot. Antwortet sie, ist die Interaktion verbraucht und `deferReply` der sendenden
     * scheitert (10062).
     */
    override fun onModalInteraction(event: ModalInteractionEvent) {
        val id = event.modalId
        if (!id.startsWith(ID_PREFIX)) return
        if (!discordGateway.sendsToDiscord()) return
        if (!planeConfig.apiReady()) return event.replyEphemeral(bot.get("bot.plane.not-active"))
        TicketPlaneIds.suffixId(id, TicketPlaneIds.SUBMIT_PREFIX)?.let { return submitHandover(event, it) }
        TicketPlaneIds.suffixId(id, TicketPlaneIds.EDIT_PREFIX)?.let { return submitEdit(event, it) }
    }

    /** Das Modal kann lange offen gewesen sein — Recht erneut prüfen. */
    private fun submitHandover(event: ModalInteractionEvent, channelId: Long) {
        val ticket = ticketRepository.findByTextChannelId(channelId) ?: return event.replyEphemeral(bot.get("bot.plane.ticket.no-ticket"))
        val member = event.member ?: return
        if (!ticketPermissionService.hasCategoryPermission(member, ticket.category)) return event.replyEphemeral(bot.get("bot.plane.ticket.not-allowed"))

        val title = event.getValue(FIELD_TITLE)?.asString?.trim().orEmpty()
        val summary = event.getValue(FIELD_SUMMARY)?.asString?.trim().orEmpty()
        val project = readChoice(event, FIELD_PROJECT)
        val target = readChoice(event, FIELD_TARGET)?.takeIf { it != TARGET_NEW }
        val screenshots = readCheckbox(event, FIELD_SCREENSHOTS)
        if (target == null) {
            if (title.length < TITLE_MIN) return event.replyEphemeral(bot.get("bot.plane.handover.title-missing"))
            if (project == null || project !in planeConfig.todoProjects()) return event.replyEphemeral(bot.get("bot.plane.project-invalid"))
        }

        event.deferReply(true).queue()
        val hook = event.hook
        worker.execute {
            val result = try {
                ticketPlaneService.handover(TicketHandoverInput(ticket.id!!, project, title, summary, target, screenshots, member))
            } catch (e: Exception) {
                logger.error("Handover failed: {}", e.message, e)
                TicketHandoverResult.Failed(e.message ?: e.javaClass.simpleName)
            }
            sendChunked(hook, handoverText(result, title, summary))
        }
    }

    /** Bei einem Fehler steht die Eingabe in der Antwort, damit sie nicht verloren geht. */
    private fun handoverText(result: TicketHandoverResult, title: String, summary: String): String = when (result) {
        is TicketHandoverResult.Linked -> buildString {
            append(
                if (result.created) bot.get("bot.plane.handover.created", result.issueKey, result.url)
                else bot.get("bot.plane.handover.attached", result.ticketCount, result.issueKey, result.url)
            )
            if (!result.authorLinked) append("\n").append(bot.get("bot.plane.handover.author-not-linked"))
            if (result.attachmentsUploaded > 0) append("\n").append(bot.get("bot.plane.files-transferred", result.attachmentsUploaded))
            if (result.notTransferred.isNotEmpty()) {
                append("\n").append(bot.get("bot.plane.not-transferred", result.notTransferred.joinToString(", ").take(NOT_TRANSFERRED_TEXT_MAX)))
            }
            append("\n").append(bot.get("bot.plane.handover.thread-hint"))
        }
        is TicketHandoverResult.AlreadyLinked -> bot.get("bot.plane.ticket.already-linked", result.issueKey, result.url)
        is TicketHandoverResult.Failed -> buildString {
            append(bot.get("bot.plane.handover.failed", result.reason, title))
            if (summary.isNotBlank()) append("\n").append(bot.get("bot.plane.handover.failed.summary", summary))
        }
    }

    private fun handleReplyButton(event: ButtonInteractionEvent, action: String, replyId: Long) {
        val (reply, ticket, member) = replyContext(event, replyId) ?: return
        if (reply.status != PlaneTicketReplyStatus.OPEN) return event.replyEphemeral(bot.get("bot.plane.reply.done"))

        when (action) {
            "edit" -> event.replyModal(editModal(replyId, reply, ticket)).queue()
            "send", "sendclose" -> {
                if (reply.kind == PlaneTicketReplyKind.REJECTED) return event.replyEphemeral(bot.get("bot.plane.reply.reject-via-edit"))
                runReplyAction(event) { ticketPlaneService.sendReply(replyId, member, null, action == "sendclose") }
            }
            "discard" -> runReplyAction(event) { ticketPlaneService.discardReply(replyId, member) }
        }
    }

    private fun editModal(replyId: Long, reply: PlaneTicketReply, ticket: Ticket): Modal {
        val text = TextInput.create(FIELD_TEXT, TextInputStyle.PARAGRAPH)
            .setRequiredRange(1, TicketPlaneService.REPLY_TEXT_MAX)
            .setRequired(true)
            .setValue(reply.text.take(TicketPlaneService.REPLY_TEXT_MAX))
            .build()
        val components = mutableListOf(Label.of(bot.get("bot.plane.reply.edit.text"), bot.get("bot.plane.reply.edit.text.description"), text))
        if (TicketPlaneService.isOpenForPlayer(ticket.status)) {
            components += Label.of(bot.get("bot.plane.reply.edit.close"), Checkbox.of(FIELD_CLOSE))
        }
        return Modal.create("${TicketPlaneIds.EDIT_PREFIX}$replyId", bot.get("bot.plane.reply.edit.title")).addComponents(components).build()
    }

    private fun submitEdit(event: ModalInteractionEvent, replyId: Long) {
        val (_, _, member) = replyContext(event, replyId) ?: return
        val text = event.getValue(FIELD_TEXT)?.asString?.trim().orEmpty()
        if (text.isBlank()) return event.replyEphemeral(bot.get("bot.plane.reply.empty"))
        if (text.contains(ticketPlaneService.rejectPlaceholder())) return event.replyEphemeral(bot.get("bot.plane.reply.reason-missing-hint"))
        val close = readCheckbox(event, FIELD_CLOSE)
        runReplyAction(event) { ticketPlaneService.sendReply(replyId, member, text, close) }
    }

    private data class ReplyContext(val reply: PlaneTicketReply, val ticket: Ticket, val member: Member)

    /** Vorschlag → Verknüpfung → Ticket, dazu das Kategorie-Recht; antwortet bei `null` selbst. */
    private fun replyContext(event: IReplyCallback, replyId: Long): ReplyContext? {
        val reply = replyRepository.findById(replyId).orElse(null) ?: return refuse(event, bot.get("bot.plane.reply.not-found"))
        val link = linkRepository.findById(reply.linkId).orElse(null) ?: return refuse(event, bot.get("bot.plane.reply.link-not-found"))
        val ticket = ticketRepository.findById(link.ticketId).orElse(null) ?: return refuse(event, bot.get("bot.plane.ticket.not-found"))
        val member = event.member ?: return null
        if (!ticketPermissionService.hasCategoryPermission(member, ticket.category)) return refuse(event, bot.get("bot.plane.ticket.not-allowed"))
        return ReplyContext(reply, ticket, member)
    }

    private fun refuse(event: IReplyCallback, text: String): ReplyContext? {
        event.replyEphemeral(text)
        return null
    }

    private fun runReplyAction(event: IReplyCallback, action: () -> TicketPlaneService.ReplyOutcome) {
        event.deferReply(true).queue()
        val hook = event.hook
        worker.execute {
            val outcome = runCatching(action).getOrElse { TicketPlaneService.ReplyOutcome(false, bot.get("bot.plane.error", it.message ?: it.javaClass.simpleName)) }
            hook.sendMessage(outcome.message).setEphemeral(true).queue()
        }
    }

    override fun onMessageContextInteraction(event: MessageContextInteractionEvent) {
        if (event.name != TicketPlaneIds.ATTACH_MENU) return
        if (!discordGateway.sendsToDiscord()) return
        if (!planeConfig.apiReady()) return event.replyEphemeral(bot.get("bot.plane.not-active"))
        val message = event.target
        val ticket = ticketRepository.findByTextChannelId(ticketChannelId(message.channel))
            ?: return event.replyEphemeral(bot.get("bot.plane.attach.not-in-ticket"))
        val member = event.member ?: return
        if (!ticketPermissionService.hasCategoryPermission(member, ticket.category)) return event.replyEphemeral(bot.get("bot.plane.ticket.not-allowed"))
        val link = ticketPlaneService.activeLink(ticket.id!!)
            ?: return event.replyEphemeral(bot.get("bot.plane.attach.not-handed-over"))
        if (message.contentDisplay.isBlank() && message.attachments.isEmpty())
            return event.replyEphemeral(bot.get("bot.plane.attach.empty"))

        event.deferReply(true).queue()
        val hook = event.hook
        worker.execute {
            val text = try {
                ticketPlaneService.attachMessage(ticket, link, message, member)
            } catch (e: Exception) {
                logger.warn("Follow-up to {} failed: {}", link.issueKey, e.message, e)
                bot.get("bot.plane.attach.unreachable")
            }
            sendChunked(hook, text)
        }
    }
}
