package de.topicelite.admin_panel.discord.gateway

import de.topicelite.admin_panel.discord.enums.DiscordUserRoles
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Role
import net.dv8tion.jda.api.entities.channel.concrete.Category
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.concurrent.ConcurrentHashMap

/** Published once per save, with every purpose whose roles changed. */
data class RoleBindingsChangedEvent(val purposes: Set<RoleBindingPurpose>)

/**
 * Role and channel bindings (tables `discord_role_binding`, `discord_channel_binding`).
 *
 * - Reads come from an in-memory snapshot (Discord events never hit the DB); every write replaces it.
 * - An unbound purpose/event returns nothing; the first lookup logs it once, so a feature without
 *   binding is skipped quietly. A binding whose role or channel is gone from Discord behaves the same.
 * - Every change lands in `panel_audit_log` (kind `DISCORD`), old and new IDs.
 *
 * Generalises the pattern of the Discord logs (`DiscordLogConfigService`: config in the DB, snapshot
 * in memory). Docs: `docs/discord.md`.
 */
@Service
class DiscordBindingService(
    private val roleRepository: DiscordRoleBindingRepository,
    private val channelRepository: DiscordChannelBindingRepository,
    private val auditRepository: PanelAuditEntryRepository,
    private val gateway: DiscordGateway,
    private val events: ApplicationEventPublisher,
) {
    private val log = LoggerFactory.getLogger(DiscordBindingService::class.java)

    private data class Snapshot(
        val roles: Map<RoleBindingPurpose, Set<Long>>,
        val channels: Map<ChannelBindingEvent, Set<Long>>,
    )

    @Volatile
    private var snapshot: Snapshot? = null

    private val reported = ConcurrentHashMap.newKeySet<String>()

    /** All roles bound to [purpose]; empty = unbound (logged once). */
    fun roles(purpose: RoleBindingPurpose): Set<Long> {
        val ids = current().roles[purpose].orEmpty()
        if (ids.isEmpty()) reportOnce("no role assigned for ${purpose.name}")
        return ids
    }

    fun isBound(purpose: RoleBindingPurpose): Boolean = roles(purpose).isNotEmpty()

    /** The single role of [purpose], or `null` when unbound (logged once). */
    fun role(purpose: RoleBindingPurpose): Long? = roles(purpose).firstOrNull()

    /** Does a member with these role IDs count as team ([RoleBindingPurpose.TEAM])? */
    fun isTeam(memberRoleIds: Collection<Long>): Boolean {
        val team = roles(RoleBindingPurpose.TEAM)
        return memberRoleIds.any { it in team }
    }

    fun isTeam(member: Member?): Boolean = member != null && isTeam(member.roles.map { it.idLong })

    /** The team roles among [memberRoleIds] — what `WebUser.discordRoles` stores. */
    fun teamRolesOf(memberRoleIds: Collection<Long>): Set<Long> {
        val team = roles(RoleBindingPurpose.TEAM)
        return memberRoleIds.filterTo(LinkedHashSet()) { it in team }
    }

    /** Player roles ([DiscordUserRoles]) a member with these role IDs has. */
    fun userRolesOf(memberRoleIds: Collection<Long>): MutableSet<DiscordUserRoles> =
        DiscordUserRoles.entries.filterTo(mutableSetOf()) { r -> roles(r.purpose).any { it in memberRoleIds } }

    /** The player role a Discord role stands for, or `null` when it is none. */
    fun userRoleFor(roleId: Long): DiscordUserRoles? =
        DiscordUserRoles.entries.firstOrNull { roleId in roles(it.purpose) }

    /** Mention text of [purpose], or an empty string when unbound. */
    fun mention(purpose: RoleBindingPurpose): String = roles(purpose).joinToString(" ") { "<@&$it>" }

    /** The JDA role of [purpose] in the connected guild, `null` without bot or binding. */
    fun guildRole(purpose: RoleBindingPurpose): Role? = guildRoles(purpose).firstOrNull()

    fun guildRoles(purpose: RoleBindingPurpose): List<Role> {
        val ids = roles(purpose)
        val guild = gateway.guild() ?: return emptyList()
        return ids.mapNotNull { id ->
            val role = guild.getRoleById(id)
            if (role == null) reportOnce("role $id for ${purpose.name} does not exist in Discord")
            role
        }
    }

    fun channels(event: ChannelBindingEvent): Set<Long> {
        val ids = current().channels[event].orEmpty()
        if (ids.isEmpty()) reportOnce("no channel assigned for ${event.name}")
        return ids
    }

    /** The single channel of [event], or `null` when unbound (logged once). */
    fun channel(event: ChannelBindingEvent): Long? = channels(event).firstOrNull()

    fun textChannel(event: ChannelBindingEvent): TextChannel? = resolve(event) { getTextChannelById(it) }

    fun category(event: ChannelBindingEvent): Category? = resolve(event) { getCategoryById(it) }

    private fun <T : Any> resolve(event: ChannelBindingEvent, find: Guild.(Long) -> T?): T? {
        val id = channel(event) ?: return null
        val guild = gateway.guild() ?: return null
        val channel = guild.find(id)
        if (channel == null) reportOnce("channel $id for ${event.name} is not reachable in Discord")
        return channel
    }

    /** Channel IDs of all system events (blocked for the embed import). */
    fun systemChannelIds(): Set<Long> =
        current().channels.filterKeys { it.system }.values.flatten().toSet()

    fun boundRoles(): Map<RoleBindingPurpose, Set<Long>> = current().roles

    fun boundChannels(): Map<ChannelBindingEvent, Set<Long>> = current().channels

    /** Replaces the given bindings and leaves all others alone; returns `true` when something changed. */
    @Transactional
    fun replace(
        roles: Map<RoleBindingPurpose, Collection<Long>>,
        channels: Map<ChannelBindingEvent, Collection<Long>>,
        actor: String,
    ): Boolean {
        val before = current()
        val changedRoles = roles.mapValues { (purpose, ids) -> normalize(ids, purpose.multiple) }
            .filter { (purpose, ids) -> ids != before.roles[purpose].orEmpty() }
        val changedChannels = channels.mapValues { (event, ids) -> normalize(ids, event.multiple) }
            .filter { (event, ids) -> ids != before.channels[event].orEmpty() }
        if (changedRoles.isEmpty() && changedChannels.isEmpty()) return false

        changedRoles.forEach { (purpose, ids) -> storeRoles(purpose, ids, actor) }
        changedChannels.forEach { (event, ids) -> storeChannels(event, ids, actor) }
        snapshot = Snapshot(before.roles + changedRoles, before.channels + changedChannels)
        reported.clear()
        if (changedRoles.isNotEmpty()) events.publishEvent(RoleBindingsChangedEvent(changedRoles.keys))
        return true
    }

    private fun storeRoles(purpose: RoleBindingPurpose, wanted: Set<Long>, actor: String) {
        val existing = roleRepository.findAllByPurpose(purpose)
        val before = existing.map { it.roleId }.toSet()
        existing.filter { it.roleId !in wanted }.forEach(roleRepository::delete)
        (wanted - before).forEach { roleRepository.save(DiscordRoleBinding(purpose, it)) }
        audit("role:${purpose.name}", before, wanted, actor) { gateway.guild()?.getRoleById(it)?.name?.let { name -> "@$name" } }
    }

    private fun storeChannels(event: ChannelBindingEvent, wanted: Set<Long>, actor: String) {
        val existing = channelRepository.findAllByEvent(event)
        val before = existing.map { it.channelId }.toSet()
        existing.filter { it.channelId !in wanted }.forEach(channelRepository::delete)
        (wanted - before).forEach { channelRepository.save(DiscordChannelBinding(event, it)) }
        audit("channel:${event.name}", before, wanted, actor) { gateway.guild()?.getGuildChannelById(it)?.name }
    }

    private fun current(): Snapshot = snapshot ?: load().also { snapshot = it }

    private fun load(): Snapshot = Snapshot(
        roles = roleRepository.findAll().groupBy({ it.purpose }, { it.roleId }).mapValues { (_, ids) -> ids.toSortedSet() },
        channels = channelRepository.findAll().groupBy({ it.event }, { it.channelId }).mapValues { (_, ids) -> ids.toSortedSet() },
    )

    private fun normalize(ids: Collection<Long>, multiple: Boolean): Set<Long> {
        val valid = ids.filter { it > 0 }.toSortedSet()
        return if (multiple) valid else valid.take(1).toSet()
    }

    private fun reportOnce(problem: String) {
        if (reported.add(problem)) log.info("Discord: {} - feature skipped (Settings → Discord)", problem)
    }

    private fun audit(subject: String, before: Set<Long>, after: Set<Long>, actor: String, nameOf: (Long) -> String?) {
        val describe = { ids: Set<Long> ->
            ids.sorted().joinToString { id -> nameOf(id)?.let { "$it ($id)" } ?: id.toString() }.ifEmpty { null }
        }
        auditRepository.save(
            PanelAuditEntry(
                kind = AuditKind.DISCORD,
                subject = subject,
                oldValue = describe(before),
                newValue = describe(after),
                changedBy = actor,
            )
        )
    }
}
