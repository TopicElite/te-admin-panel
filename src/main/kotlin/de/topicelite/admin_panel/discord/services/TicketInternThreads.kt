package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.entities.Ticket
import de.topicelite.admin_panel.discord.repositories.TicketRepository
import de.topicelite.admin_panel.discord.repositories.TicketSystemConfigRepository
import de.topicelite.admin_panel.utils.logger
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.channel.ChannelType
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel
import java.util.concurrent.TimeUnit

/** Sperren nach Ticket-ID verteilt — eine feste Zahl statt einer je Ticket. */
private const val LOCK_STRIPES = 32

private const val ARCHIVE_SEARCH_TIMEOUT_SECONDS = 20L

/** Erwähnungen je Nachricht beim stillen Eintragen (≈ 23 Zeichen je Erwähnung, Grenze 2000). */
private const val SILENT_ADD_CHUNK = 80

/**
 * Der private Thread „🔒 Intern“ eines Tickets — je Ticket genau einer (`tickets.md` → „Interner Thread“).
 * ⚠️ Blockiert (REST-Aufrufe mit `complete`/`get`) — nie im JDA-Event-Thread aufrufen.
 */
internal class TicketInternThreads(
    private val guild: () -> Guild,
    private val ticketRepository: TicketRepository,
    private val ticketSystemConfigRepository: TicketSystemConfigRepository,
) {
    private val logger = logger()
    private val locks = Array(LOCK_STRIPES) { Any() }

    /**
     * Vorhandener Thread (aktiv, archiviert oder gesperrt) wird wieder geöffnet, sonst entsteht ein
     * neuer; danach kommt [member] dazu, nie der Ersteller. Je Ticket serialisiert, damit zwei
     * gleichzeitige Aufrufe nicht zwei Threads anlegen. Schlägt die Suche fehl, wird bewusst **kein**
     * neuer angelegt, sondern die Exception weitergereicht — sonst entstünde ein zweiter neben einem
     * nur archivierten.
     */
    fun ensure(ticket: Ticket, member: Member?): TicketService.InternThreadResult? {
        val ticketId = ticket.id ?: return null
        synchronized(locks[Math.floorMod(ticketId, locks.size.toLong()).toInt()]) {
            val channel = guild().getTextChannelById(ticket.textChannelId) ?: return null
            val storedId = ticketRepository.findInternalThreadId(ticketId)
            val found = find(channel, storedId)
            val reopened = found != null && (found.isArchived || found.isLocked)
            val thread = found?.let { reopen(it) } ?: run {
                if (storedId != null)
                    logger.info("Ticket #{}: internal thread {} is gone, creating a new one", ticket.number, storedId)
                create(channel, ticket)
            }
            if (thread.idLong != storedId) ticketRepository.updateInternalThreadId(ticketId, thread.idLong)
            ticket.internalThreadId = thread.idLong
            val added = member != null && addMember(ticket, thread, member)
            if (found == null && ticketSystemConfigRepository.findAll().firstOrNull()?.internThreadSilentAdd == true)
                addTeamSilently(thread, ticket)
            return TicketService.InternThreadResult(thread, created = found == null, reopened = reopened, memberAdded = added)
        }
    }

    /** Legt keinen an; `null`, wenn es keinen gibt oder die Suche fehlschlägt. */
    fun existing(ticket: Ticket): ThreadChannel? {
        val ticketId = ticket.id ?: return null
        val storedId = ticketRepository.findInternalThreadId(ticketId) ?: return null
        val channel = guild().getTextChannelById(ticket.textChannelId) ?: return null
        return runCatching { find(channel, storedId)?.let { reopen(it) } }
            .onFailure { logger.warn("Ticket #{}: internal thread not readable: {}", ticket.number, it.message) }
            .getOrNull()
    }

    /** `true` = die Anfrage geht raus. Bots und der Ersteller des Tickets kommen nie hinein. */
    fun addMember(ticket: Ticket, thread: ThreadChannel, member: Member): Boolean {
        if (member.user.isBot) return false
        if (ticket.isOpenedBy(member.discordId)) {
            logger.warn("Ticket #{}: opener {} not added to the internal thread", ticket.number, member.id)
            return false
        }
        thread.addThreadMember(member).queue(null) {
            logger.warn("Ticket #{}: {} not added to the internal thread: {}", ticket.number, member.id, it.message)
        }
        return true
    }

    /**
     * Mit gespeicherter ID über den Cache (aktive Threads), sonst in **allen** archivierten privaten
     * Threads des Kanals (seitenweise, bricht beim Treffer ab). Ohne ID (Altbestand) zählt ein
     * privater Thread des Bots namens [TicketService.INTERN_THREAD_NAME].
     */
    private fun find(channel: TextChannel, storedId: Long?): ThreadChannel? {
        val guild = guild()
        fun matches(t: ThreadChannel): Boolean =
            if (storedId != null) t.idLong == storedId
            else t.type == ChannelType.GUILD_PRIVATE_THREAD && t.ownerIdLong == guild.selfMember.idLong && t.name == TicketService.INTERN_THREAD_NAME
        val active = if (storedId != null) guild.getThreadChannelById(storedId) else channel.threadChannels.firstOrNull(::matches)
        if (active != null) return active
        var hit: ThreadChannel? = null
        channel.retrieveArchivedPrivateThreadChannels()
            .forEachAsync { thread -> if (matches(thread)) { hit = thread; false } else true }
            .get(ARCHIVE_SEARCH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        return hit
    }

    /** Sonst kann niemand schreiben oder dazukommen. */
    private fun reopen(thread: ThreadChannel): ThreadChannel {
        if (thread.isArchived || thread.isLocked)
            thread.manager.setArchived(false).setLocked(false).complete()
        return thread
    }

    /** Trägt `MANAGE_THREADS` für die Kategorie-Rollen nach (Tickets von vor dieser Regel). */
    private fun create(channel: TextChannel, ticket: Ticket): ThreadChannel {
        val guild = guild()
        ticket.category.permittedRoleIds.forEach { roleId ->
            val role = guild.getRoleById(roleId) ?: return@forEach
            channel.upsertPermissionOverride(role).grant(Permission.MANAGE_THREADS)
                .queue(null) { logger.warn("Internal thread: MANAGE_THREADS for role {} failed: {}", roleId, it.message) }
        }
        return channel.createThreadChannel(TicketService.INTERN_THREAD_NAME, true)
            .setInvitable(false)
            .setAutoArchiveDuration(ThreadChannel.AutoArchiveDuration.TIME_1_WEEK)
            .complete()
    }

    /**
     * Trägt alle Mitglieder der Kategorie-Rollen still ein: Nachricht ohne Erwähnung senden, danach
     * so **bearbeiten**, dass sie die Erwähnungen enthält. Eine Erwähnung, die erst beim Bearbeiten
     * dazukommt, benachrichtigt nicht, fügt die Person aber dem Thread hinzu. Nicht über
     * `addThreadMember` — das schreibt je Person eine Systemzeile.
     * ⚠️ Discord sagt das Verhalten nicht schriftlich zu; deshalb hinter einem Schalter (Standard aus).
     */
    private fun addTeamSilently(thread: ThreadChannel, ticket: Ticket) {
        val guild = guild()
        val roles = ticket.category.permittedRoleIds.mapNotNull { guild.getRoleById(it) }
        val members = guild.members.filter { m -> !m.user.isBot && m.roles.any { it in roles } && !ticket.isOpenedBy(m.discordId) }
            .map { it.asMention }.distinct()
        if (members.isEmpty()) return
        members.chunked(SILENT_ADD_CHUNK).forEach { chunk ->
            thread.sendMessage("👥 Team-Zugriff").setAllowedMentions(emptyList()).queue({ msg ->
                msg.editMessage("👥 Team-Zugriff\n" + chunk.joinToString(" ")).queue(null) {
                    logger.warn("Internal thread {}: silently adding team failed: {}", thread.id, it.message)
                }
            }) { logger.warn("Internal thread {}: team access not sent: {}", thread.id, it.message) }
        }
    }
}
