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

/** Locks spread by ticket ID: a fixed number instead of one per ticket. */
private const val LOCK_STRIPES = 32

private const val ARCHIVE_SEARCH_TIMEOUT_SECONDS = 20L

/** Mentions per message when adding silently (≈ 23 characters per mention, limit 2000). */
private const val SILENT_ADD_CHUNK = 80

/**
 * The private thread [TicketService.INTERN_THREAD_NAME] of a ticket, exactly one per ticket.
 * Blocking (REST calls with `complete`/`get`): never call on the JDA event thread.
 */
internal class TicketInternThreads(
    private val guild: () -> Guild,
    private val ticketRepository: TicketRepository,
    private val ticketSystemConfigRepository: TicketSystemConfigRepository,
) {
    private val logger = logger()
    private val locks = Array(LOCK_STRIPES) { Any() }

    /**
     * An existing thread (active, archived or locked) is reopened, otherwise a new one is created; then
     * [member] is added, never the creator. Serialized per ticket so two concurrent calls do not create two
     * threads. If the lookup fails, deliberately **no** new one is created and the exception propagates;
     * otherwise a second thread would appear next to a merely archived one.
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

    /** Creates none; `null` when there is none or the lookup fails. */
    fun existing(ticket: Ticket): ThreadChannel? {
        val ticketId = ticket.id ?: return null
        val storedId = ticketRepository.findInternalThreadId(ticketId) ?: return null
        val channel = guild().getTextChannelById(ticket.textChannelId) ?: return null
        return runCatching { find(channel, storedId)?.let { reopen(it) } }
            .onFailure { logger.warn("Ticket #{}: internal thread not readable: {}", ticket.number, it.message) }
            .getOrNull()
    }

    /** `true` = the request goes out. Bots and the ticket creator never get in. */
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
     * With a stored ID via the cache (active threads), otherwise in **all** archived private threads of the
     * channel (paged, stops at the first hit). Without an ID (legacy data), a private bot thread named
     * [TicketService.INTERN_THREAD_NAME] counts.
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

    /** Otherwise nobody can write or join. */
    private fun reopen(thread: ThreadChannel): ThreadChannel {
        if (thread.isArchived || thread.isLocked)
            thread.manager.setArchived(false).setLocked(false).complete()
        return thread
    }

    /** Adds `MANAGE_THREADS` for the category roles (tickets from before this rule). */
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
     * Adds all members of the category roles silently: sends the message without mentions, then **edits**
     * it to contain the mentions. A mention added by an edit does not notify but adds the person to the
     * thread. Not via `addThreadMember`, which writes a system line per person.
     * Discord does not document this behavior, hence behind a switch (off by default).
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
