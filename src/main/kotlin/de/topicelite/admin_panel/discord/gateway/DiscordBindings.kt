package de.topicelite.admin_panel.discord.gateway

import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.modules.PanelModules
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import org.springframework.data.jpa.repository.JpaRepository

/**
 * What a Discord role is used for. Only the purposes are fixed in code; which roles serve them is
 * chosen under Settings → Discord (table `discord_role_binding`). [multiple] = several roles allowed,
 * [module] = only shown while that module is on. Order of the team hierarchy and colours come from
 * Discord itself (role position and colour). Never rename an entry without a Liquibase data migration.
 * Name and hint on the settings page: [labelKey] and [descriptionKey] (`discord.role.<name>`).
 */
enum class RoleBindingPurpose(
    val multiple: Boolean = false,
    val module: String? = null,
) : Translatable {
    TEAM(multiple = true),
    TEAM_PING(module = PanelModules.NOTES.key),
    ANALYSIS_PING(module = PanelModules.NOTES.key),
    VOICE_SUPPORT_PING(module = PanelModules.VOICE_SUPPORT.key),
    VOICE_ANALYSIS_PING(module = PanelModules.VOICE_SUPPORT.key),
    VOICE_ALWAYS_ACCESS(multiple = true, module = PanelModules.VOICE_SUPPORT.key),
    CHANGELOG_PING(module = PanelModules.DEPLOY.key),
    IC_WHITELIST,
    WHITELISTED,
    STREAMER,
    DONATOR,
    ;

    override val labelKey: String get() = "discord.role." + slug(name)

    val descriptionKey: String get() = "$labelKey.description"

    companion object {
        /** Mirrored per user in the database: a changed binding means reading the members again. */
        val MIRRORED: Set<RoleBindingPurpose> = setOf(TEAM, WHITELISTED, STREAMER, DONATOR)
    }
}

/** Kind of Discord channel a binding expects; the settings page offers only matching channels. */
enum class ChannelKind { TEXT, VOICE, CATEGORY, FORUM }

/** Sections of the channel dropdowns; name on screen `discord.channel-group.<name>`. */
enum class ChannelBindingGroup : Translatable {
    SANCTIONS,
    OBSERVATION,
    SECURITY,
    VOICE,
    TEAM,
    ;

    override val labelKey: String get() = "discord.channel-group." + slug(name)
}

/**
 * Where the panel posts or what it watches in Discord (table `discord_channel_binding`). Unbound =
 * the feature is skipped and logged once. Several events may share one channel. Never rename an
 * entry without a Liquibase data migration. Name on the settings page: [labelKey] (`discord.channel.<name>`),
 * the hint below the dropdown [descriptionKey] where [described].
 */
enum class ChannelBindingEvent(
    val group: ChannelBindingGroup,
    /** Has a hint `discord.channel.<name>.description`. */
    val described: Boolean = false,
    val kind: ChannelKind = ChannelKind.TEXT,
    val multiple: Boolean = false,
    /** System channel: posts there cannot be imported into "Gesendete Embeds". */
    val system: Boolean = true,
    /** Only shown while this module is on; `null` = always. */
    val module: String? = null,
) : Translatable {
    USER_BANNED(ChannelBindingGroup.SANCTIONS, described = true, module = PanelModules.SANCTIONS.key),
    USER_WARNED(ChannelBindingGroup.SANCTIONS, module = PanelModules.SANCTIONS.key),
    DISCORD_SANCTION(ChannelBindingGroup.SANCTIONS, described = true, module = PanelModules.DISCORD_SANCTIONS.key),
    SANCTION_USER_NOTIFY(ChannelBindingGroup.SANCTIONS, described = true),
    NOTE_ATTACHMENTS(ChannelBindingGroup.SANCTIONS, module = PanelModules.NOTES.key),
    ANALYSIS_NOTE_ATTACHMENTS(ChannelBindingGroup.SANCTIONS, module = PanelModules.NOTES.key),

    OBSERVATION_STARTED(ChannelBindingGroup.OBSERVATION, module = PanelModules.NOTES.key),
    OBSERVATION_PLAYER_JOINED(ChannelBindingGroup.OBSERVATION, module = PanelModules.NOTES.key),
    ANALYSIS_OBSERVATION_STARTED(ChannelBindingGroup.OBSERVATION, module = PanelModules.NOTES.key),
    ANALYSIS_OBSERVATION_PLAYER_JOINED(ChannelBindingGroup.OBSERVATION, module = PanelModules.NOTES.key),

    SECURITY_BAN(ChannelBindingGroup.SECURITY, described = true, module = PanelModules.SECURITY.key),
    CHEATERSTATS_PLAYER_FLAGGED(ChannelBindingGroup.SECURITY, described = true, module = PanelModules.CHEATERSTATS.key),
    CHEATERSTATS_TOKEN(ChannelBindingGroup.SECURITY, module = PanelModules.CHEATERSTATS.key),
    CHEATERSTATS_UNAVAILABLE(ChannelBindingGroup.SECURITY, module = PanelModules.CHEATERSTATS.key),
    CHEATERSTATS_API_ERROR(ChannelBindingGroup.SECURITY, module = PanelModules.CHEATERSTATS.key),
    SPAM_TRAP(ChannelBindingGroup.SECURITY, described = true, module = PanelModules.DISCORD_SANCTIONS.key),

    VOICE_SUPPORT_WAIT(ChannelBindingGroup.VOICE, kind = ChannelKind.VOICE, module = PanelModules.VOICE_SUPPORT.key),
    VOICE_SUPPORT_INFO(ChannelBindingGroup.VOICE, module = PanelModules.VOICE_SUPPORT.key),
    VOICE_ANALYSIS_WAIT(ChannelBindingGroup.VOICE, kind = ChannelKind.VOICE, module = PanelModules.VOICE_SUPPORT.key),
    VOICE_ANALYSIS_INFO(ChannelBindingGroup.VOICE, module = PanelModules.VOICE_SUPPORT.key),
    VOICE_WAIT_REMINDER(ChannelBindingGroup.VOICE, module = PanelModules.VOICE_SUPPORT.key),
    VOICE_SUPPORT_CATEGORY(ChannelBindingGroup.VOICE, described = true, kind = ChannelKind.CATEGORY, module = PanelModules.VOICE_SUPPORT.key),
    VOICE_SUPPORT_DOCS(ChannelBindingGroup.VOICE, described = true, module = PanelModules.VOICE_SUPPORT.key),

    CHANGELOG(ChannelBindingGroup.TEAM, system = false, module = PanelModules.CHANGELOG.key),
    DEPLOY_REQUEST(ChannelBindingGroup.TEAM, module = PanelModules.DEPLOY.key),
    MAINTENANCE(ChannelBindingGroup.TEAM, module = PanelModules.MAINTENANCE.key),
    FACTION_ANNOUNCEMENT(ChannelBindingGroup.TEAM, module = PanelModules.FACTIONS.key),
    CHANNEL_ORDER_AUDIT(ChannelBindingGroup.TEAM, module = PanelModules.DISCORD_LOGS.key),
    PLANE_BUG_FORUM(ChannelBindingGroup.TEAM, described = true, kind = ChannelKind.FORUM, system = false, module = PanelModules.PLANE.key),
    TICKET_ACTIVITY_CATEGORIES(
        ChannelBindingGroup.TEAM, described = true,
        kind = ChannelKind.CATEGORY, multiple = true, system = false, module = PanelModules.SUPPORT_ACTIVITY.key,
    ),
    ;

    override val labelKey: String get() = "discord.channel." + slug(name)

    val descriptionKey: String? get() = if (described) "$labelKey.description" else null
}

/** `VOICE_SUPPORT_PING` → `voice-support-ping`, the last part of the message keys above. */
private fun slug(name: String): String = name.lowercase().replace('_', '-')

@Entity
@Table(
    name = "discord_role_binding",
    uniqueConstraints = [UniqueConstraint(name = "uk_discord_role_binding", columnNames = ["purpose", "role_id"])],
)
class DiscordRoleBinding(
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 40)
    var purpose: RoleBindingPurpose = RoleBindingPurpose.TEAM,
    @Column(name = "role_id", nullable = false)
    var roleId: Long = 0,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)

@Entity
@Table(
    name = "discord_channel_binding",
    uniqueConstraints = [UniqueConstraint(name = "uk_discord_channel_binding", columnNames = ["event", "channel_id"])],
)
class DiscordChannelBinding(
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 60)
    var event: ChannelBindingEvent = ChannelBindingEvent.CHANGELOG,
    @Column(name = "channel_id", nullable = false)
    var channelId: Long = 0,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
)

interface DiscordRoleBindingRepository : JpaRepository<DiscordRoleBinding, Long> {
    fun findAllByPurpose(purpose: RoleBindingPurpose): List<DiscordRoleBinding>
}

interface DiscordChannelBindingRepository : JpaRepository<DiscordChannelBinding, Long> {
    fun findAllByEvent(event: ChannelBindingEvent): List<DiscordChannelBinding>
}
