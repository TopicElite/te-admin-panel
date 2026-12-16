package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.entities.Ticket
import de.topicelite.admin_panel.discord.entities.TicketCategory
import de.topicelite.admin_panel.discord.enums.TicketStatus
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.repositories.TicketModalResponseRepository
import de.topicelite.admin_panel.discord.repositories.TicketRepository
import de.topicelite.admin_panel.discord.repositories.TicketSystemConfigRepository
import de.topicelite.admin_panel.discord.templates.DiscordMessageKind
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.enums.TicketRatingMode
import de.topicelite.admin_panel.time.DiscordTimestamps
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.utils.logger
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.components.actionrow.ActionRow
import net.dv8tion.jda.api.components.buttons.Button
import net.dv8tion.jda.api.components.container.ContainerChildComponent
import net.dv8tion.jda.api.components.separator.Separator
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

@Service
class TicketService(
    private val ticketRepository: TicketRepository,
    private val ticketModalResponseRepository: TicketModalResponseRepository,
    private val ticketSystemConfigRepository: TicketSystemConfigRepository,
    private val discordGateway: DiscordGateway,
    private val supportRatingDiscordService: SupportRatingDiscordService,
    private val templates: DiscordTemplateService,
    private val bot: BotTexts,
) {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = logger()

    private val renamer = TicketChannelRenamer { guild }
    private val access = TicketChannelAccess { guild }
    private val internThreads = TicketInternThreads({ guild }, ticketRepository, ticketSystemConfigRepository)

    fun findByChannelId(channelId: Long): Ticket? = ticketRepository.findByTextChannelId(channelId)

    @Transactional
    fun save(ticket: Ticket): Ticket = ticketRepository.save(ticket)

    @Synchronized
    @Transactional
    fun getNextTicketNumber(): Long {
        val config = ticketSystemConfigRepository.findAll().firstOrNull() ?: return 1L
        config.lastTicketNumber += 1
        ticketSystemConfigRepository.save(config)
        return config.lastTicketNumber
    }

    private fun sendTemplate(channel: MessageChannel, kind: DiscordMessageKind, values: Map<String, String>, extras: List<ContainerChildComponent> = emptyList()) {
        channel.sendMessage("")
            .useComponentsV2()
            .setComponents(templates.container(kind, values, extras))
            .queue()
    }

    private fun sendTemplateComplete(channel: MessageChannel, kind: DiscordMessageKind, values: Map<String, String>, extras: List<ContainerChildComponent>): Message? =
        channel.sendMessage("")
            .useComponentsV2()
            .setComponents(templates.container(kind, values, extras))
            .complete()

    /**
     * @param automatic vom Autoclose-Scheduler geschlossen — dann gibt es keine Bewertungsanfrage:
     *   Der Spieler hat nicht mehr geantwortet, eine Frage nach Sternen käme ins Leere.
     */
    @Transactional
    fun closeTicket(ticket: Ticket, closedByUser: User?, reason: String, automatic: Boolean = false) {
        ticket.status = TicketStatus.CLOSED
        ticket.closedAt = utcNow()
        ticket.closedBy = closedByUser
        ticket.closedReason = reason
        clearAutoClose(ticket)
        clearCloseRequest(ticket)
        ticketRepository.save(ticket)

        val channel = guild.getTextChannelById(ticket.textChannelId) ?: return
        if (!automatic) requestRating(ticket)
        access.setParticipantAccess(channel, ticket, visible = false, logPrefix = "Ticket-Close")

        val mention = closedByUser?.let { "<@${it.discordIdLong}>" } ?: "System"
        sendTemplate(channel, DiscordMessageKind.TICKET_CLOSED, mapOf("staff.mention" to mention, "reason" to reason), listOf(
            ActionRow.of(
                Button.success("ticket_reopen_channel_${channel.idLong}", bot.get("bot.ticket.button.reopen")),
                Button.danger("ticket_delete_channel_${channel.idLong}", bot.get("bot.ticket.button.delete"))
            )
        ))
        moveToClosedCategory(channel)
    }

    /** Eigener Thread im Notify-Kanal — der Ticket-Kanal wird ja weggeräumt. */
    private fun requestRating(ticket: Ticket) {
        try {
            supportRatingDiscordService.requestTicketRatings(ticket)
        } catch (e: Exception) {
            logger.error("Rating request for ticket #${ticket.number} failed", e)
        }
    }

    /**
     * ⚠️ Verschieben und Umbenennen bewusst als zwei Requests, Umbenennen erst nach dem Verschieben:
     * Ein kombiniertes Update speichert Discord, verteilt es aber nicht an die Clients (`tickets.md`).
     */
    private fun moveToClosedCategory(channel: TextChannel) {
        val closedName = "closed-${channel.name}".take(TicketCommandModals.CHANNEL_NAME_MAX)
        val renameClosed = {
            renamer.rename(channel.idLong, closedName, "Ticket close rename failed") { delaySec ->
                logger.info("Ticket close rename for ${channel.idLong} delayed by ~${delaySec}s (rate limit)")
            }
        }
        val closedCategory = ticketSystemConfigRepository.findAll().firstOrNull()
            ?.closedCategoryId?.takeIf { it > 0L }?.let { guild.getCategoryById(it) }
        if (closedCategory == null) {
            renameClosed()
            return
        }
        channel.manager.setParent(closedCategory).queue({ renameClosed() }) {
            logger.warn("Ticket close move failed: ${it.message}")
            renameClosed()
        }
    }

    @Transactional
    fun reopenTicket(ticket: Ticket, reason: String?) {
        ticket.status = TicketStatus.OPENED
        ticket.closedAt = null
        ticket.closedBy = null
        ticket.closedReason = null
        clearAutoClose(ticket)
        clearCloseRequest(ticket)
        ticketRepository.save(ticket)

        val channel = guild.getTextChannelById(ticket.textChannelId) ?: return
        access.setParticipantAccess(channel, ticket, visible = true, logPrefix = "Ticket-Reopen")

        val discordCategory = guild.getCategoryById(ticket.category.discordCategoryId)
        if (discordCategory != null) {
            channel.manager.setParent(discordCategory).complete()
        } else {
            logger.warn("transferTicket: Discord category ${ticket.category.discordCategoryId} not found")
        }
        channel.manager.setName(ticket.channelBaseName).complete()

        sendTemplate(channel, DiscordMessageKind.TICKET_REOPENED, mapOf("reason" to reason.orEmpty()))
    }

    private fun clearAutoClose(ticket: Ticket) {
        ticket.autoCloseAt = null
        ticket.autoCloseSetAt = null
        ticket.autoCloseReminderMessageId = null
    }

    private fun clearCloseRequest(ticket: Ticket) {
        ticket.closeRequestMessageId = null
        ticket.closeRequestReason = null
    }

    /** @param reason optionaler Grund aus `/ticket claim` — steht dann in der Claim-Nachricht. */
    @Transactional
    fun claimTicket(ticket: Ticket, claimedByUser: User?, reason: String? = null) {
        ticket.claimedBy = claimedByUser
        ticket.claimedAt = utcNow()
        ticketRepository.save(ticket)

        val channel = guild.getTextChannelById(ticket.textChannelId) ?: return
        val mention = claimedByUser?.let { "<@${it.discordIdLong}>" } ?: "System"
        sendTemplate(channel, DiscordMessageKind.TICKET_CLAIMED, mapOf("staff.mention" to mention, "reason" to reason.orEmpty()))
    }

    /**
     * Claim samt Kürzel des Bearbeiters im Kanalnamen. Rückgabe: Verzögerung der Umbenennung in
     * Sekunden (Discords Grenze), sonst `null`.
     */
    @Transactional
    fun claimAs(ticket: Ticket, claimer: Member, claimedByUser: User?, reason: String? = null): Long? {
        claimTicket(ticket, claimedByUser, reason)
        var delaySec: Long? = null
        appendClaimerSuffix(ticket, claimerSuffix(claimer.effectiveName)) { delaySec = it }
        return delaySec
    }

    /**
     * Ein Teamler hat im Ticket geschrieben. Merkt das für die Bewertung und weist das Ticket in
     * Kategorien mit persönlicher Bewertung automatisch zu, wenn es noch niemandem gehört — so muss
     * niemand ans Claimen denken. Der Eröffner selbst claimt nie durch eine eigene Nachricht.
     */
    @Transactional
    fun registerTeamReply(ticket: Ticket, member: Member, user: User) {
        if (ticket.isClosed()) return
        if (ticket.isOpenedBy(user.discordId)) return

        if (!ticket.teamReplied) {
            ticket.teamReplied = true
            ticketRepository.save(ticket)
        }
        if (ticket.claimedBy == null && ticket.category.ratingMode == TicketRatingMode.PERSONAL) {
            claimAs(ticket, member, user)
        }
    }

    /** Kürzel des Bearbeiters für den Kanalnamen: der Teil nach einem Kürzel wie „TE | ", sonst die ersten fünf Zeichen. */
    fun claimerSuffix(effectiveName: String): String = TicketChannelRenamer.claimerSuffix(effectiveName)

    @Transactional
    fun unclaimTicket(ticket: Ticket, onDelayed: ((Long) -> Unit)? = null) {
        ticket.claimedBy = null
        ticket.claimedAt = null
        ticketRepository.save(ticket)

        val channel = guild.getTextChannelById(ticket.textChannelId) ?: return
        sendTemplate(channel, DiscordMessageKind.TICKET_UNCLAIMED, emptyMap())
        renamer.rename(channel.idLong, baseChannelName(ticket), "Ticket rename after unclaim failed", onDelayed)
    }

    fun appendClaimerSuffix(ticket: Ticket, suffix: String, onDelayed: ((Long) -> Unit)? = null) {
        val channel = guild.getTextChannelById(ticket.textChannelId) ?: return
        val newName = TicketChannelRenamer.nameWithSuffix(baseChannelName(ticket), suffix) ?: return
        renamer.rename(channel.idLong, newName, "Ticket rename after claim failed", onDelayed)
    }

    private fun baseChannelName(ticket: Ticket): String =
        ticket.channelBaseName.ifBlank { "ticket-${paddedNumber(ticket.number)}" }

    @Transactional
    fun renameTicket(ticket: Ticket, newName: String, onDelayed: ((Long) -> Unit)? = null): Boolean {
        val lastRenamed = ticket.renamedAt
        if (lastRenamed != null && Duration.between(lastRenamed, utcNow()) < RENAME_COOLDOWN) return false
        ticket.renamedAt = utcNow()
        ticket.channelBaseName = newName
        ticketRepository.save(ticket)
        renamer.rename(ticket.textChannelId, newName, "Ticket rename failed", onDelayed)
        return true
    }

    @Transactional
    fun addToTicket(ticket: Ticket, targetId: Long, isRole: Boolean) =
        updateParticipant(ticket, targetId, isRole, added = true)

    @Transactional
    fun removeFromTicket(ticket: Ticket, targetId: Long, isRole: Boolean) =
        updateParticipant(ticket, targetId, isRole, added = false)

    private fun updateParticipant(ticket: Ticket, targetId: Long, isRole: Boolean, added: Boolean) {
        val channel = guild.getTextChannelById(ticket.textChannelId) ?: return
        val ids = if (isRole) ticket.additionalRoleIds else ticket.additionalUserIds
        if (added) ids.add(targetId) else ids.remove(targetId)
        val mention = access.setTargetAccess(channel, targetId, isRole, visible = added) ?: return
        ticketRepository.save(ticket)
        val kind = if (added) DiscordMessageKind.TICKET_MEMBER_ADDED else DiscordMessageKind.TICKET_MEMBER_REMOVED
        sendTemplate(channel, kind, mapOf("target" to mention))
    }

    @Transactional
    fun transferTicket(ticket: Ticket, newCategory: TicketCategory) {
        val channel = guild.getTextChannelById(ticket.textChannelId) ?: return
        val discordCategory = guild.getCategoryById(newCategory.discordCategoryId) ?: run {
            logger.warn("transferTicket: Discord category ${newCategory.discordCategoryId} not found")
            return
        }
        channel.manager.setParent(discordCategory).complete()
        access.applyCategory(channel, ticket, newCategory)

        ticket.category = newCategory
        ticketRepository.save(ticket)

        val ping = if (newCategory.pingRoleId > 0L) "<@&${newCategory.pingRoleId}>" else ""
        sendTemplate(channel, DiscordMessageKind.TICKET_TRANSFERRED, mapOf("category" to newCategory.name, "ping" to ping))
    }

    /** Ergebnis von [ensureInternThread]. [memberAdded] = die Person wurde (erneut) eingetragen. */
    data class InternThreadResult(
        val thread: ThreadChannel,
        val created: Boolean,
        val reopened: Boolean,
        val memberAdded: Boolean,
    )

    /** Kurzform von [ensureInternThread] für Aufrufer, die nur den Thread brauchen (`/report`, Plane). */
    fun openInternThread(ticket: Ticket, member: Member?): ThreadChannel? = ensureInternThread(ticket, member)?.thread

    /**
     * Der private Thread „🔒 Intern“ des Tickets, bei Bedarf neu angelegt oder wieder geöffnet; danach
     * ist [member] drin, **nie** der Ersteller. Sichtbar für alle Kategorie-Rollen über `MANAGE_THREADS`.
     * ⚠️ **Blockiert** — nie im JDA-Event-Thread aufrufen. Ablauf: [TicketInternThreads.ensure].
     */
    fun ensureInternThread(ticket: Ticket, member: Member?): InternThreadResult? = internThreads.ensure(ticket, member)

    /** Vorhandener interner Thread, wieder geöffnet — legt **keinen** an (Plane-Zeilen zu einem Ticket ohne Thread). */
    fun existingInternThread(ticket: Ticket): ThreadChannel? = internThreads.existing(ticket)

    /** Hat [discordId] das Ticket eröffnet? Der Ersteller darf nie in den internen Thread. */
    fun isTicketCreator(ticket: Ticket, discordId: DiscordId): Boolean = ticket.isOpenedBy(discordId)

    /** Trägt [member] in den internen Thread ein — außer den Ersteller des Tickets. `true` = Anfrage geht raus. */
    fun addInternMember(ticket: Ticket, thread: ThreadChannel, member: Member): Boolean = internThreads.addMember(ticket, thread, member)

    @Transactional
    fun setAutoClose(ticket: Ticket, autoCloseAt: LocalDateTime) {
        ticket.autoCloseAt = autoCloseAt
        ticket.autoCloseSetAt = utcNow()
        ticket.status = TicketStatus.AUTOCLOSE
        ticketRepository.save(ticket)

        val channel = guild.getTextChannelById(ticket.textChannelId) ?: return
        val values = mapOf("close.at" to DiscordTimestamps.full(autoCloseAt))
        val message = sendTemplateComplete(channel, DiscordMessageKind.TICKET_AUTOCLOSE_PLANNED, values, emptyList())
        ticket.autoCloseReminderMessageId = message?.idLong
        ticketRepository.save(ticket)
    }

    @Transactional
    fun cancelAutoClose(ticket: Ticket) {
        val reminderId = ticket.autoCloseReminderMessageId
        clearAutoClose(ticket)
        ticket.status = TicketStatus.OPENED
        ticketRepository.save(ticket)

        val channel = guild.getTextChannelById(ticket.textChannelId) ?: return
        if (reminderId != null) channel.deleteMessageById(reminderId).queue(null) { }
        sendTemplate(channel, DiscordMessageKind.TICKET_AUTOCLOSE_CANCELLED, emptyMap())
    }

    /** Bestätigen/Ablehnen darf nur der Ersteller, Abbrechen das Team. */
    @Transactional
    fun sendCloseRequest(ticket: Ticket, reason: String) {
        ticket.status = TicketStatus.CLOSEREQUEST
        ticket.closeRequestReason = reason
        ticketRepository.save(ticket)

        val channel = guild.getTextChannelById(ticket.textChannelId) ?: return
        val openerMention = "<@${ticket.openedBy.discordIdLong}>"
        val message = sendTemplateComplete(channel, DiscordMessageKind.TICKET_CLOSE_REQUEST, mapOf("player.mention" to openerMention, "reason" to reason), listOf(
            Separator.createDivider(Separator.Spacing.SMALL),
            ActionRow.of(
                Button.success("ticket_closerequest_confirm_${ticket.id}", bot.get("bot.ticket.button.closerequest-confirm")),
                Button.secondary("ticket_closerequest_reject_${ticket.id}", bot.get("bot.ticket.button.closerequest-reject")),
                Button.danger("ticket_closerequest_cancel_${ticket.id}", bot.get("bot.ticket.button.closerequest-cancel"))
            )
        ))
        ticket.closeRequestMessageId = message?.idLong
        ticketRepository.save(ticket)
    }

    @Transactional
    fun cancelCloseRequest(ticket: Ticket) {
        reopenCloseRequest(ticket)
        val channel = guild.getTextChannelById(ticket.textChannelId) ?: return
        sendTemplate(channel, DiscordMessageKind.TICKET_CLOSE_REQUEST_CANCELLED, emptyMap())
    }

    /**
     * Der Ersteller lehnt die Schließanfrage ab: Ticket wieder offen, Hinweis mit den offenen Punkten
     * im Kanal. Der Text ist frei getippt — deshalb ohne Pings (nur der Ersteller wird genannt).
     */
    @Transactional
    fun rejectCloseRequest(ticket: Ticket, openPoints: String) {
        reopenCloseRequest(ticket)
        val channel = guild.getTextChannelById(ticket.textChannelId) ?: return
        val values = mapOf(
            "player.mention" to "<@${ticket.openedBy.discordIdLong}>",
            "open.points" to openPoints.lines().joinToString("\n") { "> $it" }.take(OPEN_POINTS_MAX),
        )
        channel.sendMessage("")
            .useComponentsV2()
            .setComponents(templates.container(DiscordMessageKind.TICKET_CLOSE_REQUEST_REJECTED, values))
            .setAllowedMentions(emptyList())
            .queue(null) { logger.warn("Ticket #${ticket.number}: close request rejection not sent: ${it.message}") }
    }

    private fun reopenCloseRequest(ticket: Ticket) {
        ticket.status = TicketStatus.OPENED
        clearCloseRequest(ticket)
        ticketRepository.save(ticket)
    }

    @Transactional
    fun confirmCloseRequest(ticket: Ticket, closedByUser: User?) {
        closeTicket(ticket, closedByUser, ticket.closeRequestReason ?: bot.get("bot.tickets.close-request.confirmed"))
    }

    @Transactional
    fun deleteTicket(ticket: Ticket, reason: String?) {
        ticket.status = TicketStatus.DELETED
        ticketRepository.save(ticket)

        val channel = guild.getTextChannelById(ticket.textChannelId) ?: return
        sendTemplate(channel, DiscordMessageKind.TICKET_DELETING, mapOf("reason" to reason.orEmpty()))
        channel.delete().queueAfter(DELETE_DELAY_SECONDS, TimeUnit.SECONDS)
    }

    companion object {
        /** Leaves room for the rest of the message within Discord's 4000 characters. */
        private const val OPEN_POINTS_MAX = 3000

        /** Eigene Grenze für `/ticket rename`, steht so in der Antwort („5 Minuten Cooldown“). */
        private val RENAME_COOLDOWN: Duration = Duration.ofMinutes(5)

        /** Zeit zum Lesen der Lösch-Nachricht, bevor der Kanal verschwindet. */
        private const val DELETE_DELAY_SECONDS = 5L

        /** Rechte der Kategorie-Rollen im Ticket-Kanal. `MANAGE_THREADS` = sieht den privaten Thread „🔒 Intern“. */
        val TEAM_CHANNEL_PERMISSIONS = listOf(
            Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY, Permission.MANAGE_THREADS,
        )

        const val INTERN_THREAD_NAME = "🔒 Intern"

        /** Ticketnummer vierstellig, wie in Kanalname und Eröffnungsnachricht. */
        fun paddedNumber(number: Long): String = number.toString().padStart(4, '0')
    }
}
