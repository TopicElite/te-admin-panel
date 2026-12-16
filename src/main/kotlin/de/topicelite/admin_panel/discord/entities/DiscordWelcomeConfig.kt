package de.topicelite.admin_panel.discord.entities

import de.topicelite.admin_panel.discord.enums.DiscordJoinTrigger
import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Embedded
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * Singleton: Begrüßung, Willkommens-DM, Abschied und Auto-Rollen beim Discord-Beitritt.
 * Zugriff nur über `DiscordWelcomeConfigService.get()` (findOrCreate). Discord-IDs: 0 = nicht gesetzt.
 */
@Entity
@Table(name = "discord_welcome_config")
class DiscordWelcomeConfig(

    var welcomeEnabled: Boolean = false,

    var welcomeChannelId: Long = 0L,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 32, nullable = false)
    var welcomeTrigger: DiscordJoinTrigger = DiscordJoinTrigger.ON_JOIN,

    /** Neues Mitglied per Erwähnung anpingen (nur der User selbst, nie @everyone/Rollen). */
    var pingUser: Boolean = true,

    @Embedded
    var design: DiscordMessageDesign = DiscordMessageDesign(
        content = "Willkommen auf **{server}** {user}. Dein neues Leben beginnt jetzt!",
        title = "Willkommen, {user_display}!",
        description = "Du bist unser **{member_count}.** Mitglied.",
        thumbnailUrl = "{user_avatar}",
    ),

    var dmEnabled: Boolean = false,

    @Column(length = Length.LONG32)
    var dmContent: String = "",

    var leaveEnabled: Boolean = false,

    var leaveChannelId: Long = 0L,

    @Column(length = Length.LONG32)
    var leaveContent: String = "**{user_name}** hat den Server verlassen.",

    var autoRolesEnabled: Boolean = false,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 32, nullable = false)
    var autoRoleTrigger: DiscordJoinTrigger = DiscordJoinTrigger.ON_JOIN,

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "discord_welcome_auto_role", joinColumns = [JoinColumn(name = "discord_welcome_config_id")])
    @Column(name = "role_id")
    var autoRoleIds: MutableSet<Long> = mutableSetOf(),

    /** Bots bekommen weder Begrüßung noch DM noch Auto-Rollen. */
    var ignoreBots: Boolean = true,

    var updatedAt: LocalDateTime? = null,

    @Column(length = 100)
    var updatedBy: String? = null,

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DiscordWelcomeConfig) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
