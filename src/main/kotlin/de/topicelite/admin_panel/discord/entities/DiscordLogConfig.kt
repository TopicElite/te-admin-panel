package de.topicelite.admin_panel.discord.entities

import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.Table
import org.hibernate.annotations.Fetch
import org.hibernate.annotations.FetchMode
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

/**
 * Singleton: global settings of the Discord logs; each event also has a row in [DiscordLogEventSetting]. Never read
 * directly at runtime but through the in-memory snapshot `DiscordLogConfigService.snapshot()`, so events never hit
 * the DB.
 */
@Entity
@Table(name = "discord_log_config")
class DiscordLogConfig(
    /** Master switch: off = nothing is logged or cached. */
    var enabled: Boolean = false,

    /** Channel for all events without a channel of their own (0 = none). */
    var defaultChannelId: Long = 0L,

    /** Ignore messages, names and avatars of bots (join and leave are still logged). */
    var ignoreBots: Boolean = true,

    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SELECT)
    @CollectionTable(name = "discord_log_ignored_channel", joinColumns = [JoinColumn(name = "discord_log_config_id")])
    @Column(name = "channel_id")
    var ignoredChannelIds: MutableSet<Long> = mutableSetOf(),

    /** Categories: apply to all channels (and their threads) inside. */
    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SELECT)
    @CollectionTable(name = "discord_log_ignored_category", joinColumns = [JoinColumn(name = "discord_log_config_id")])
    @Column(name = "channel_id")
    var ignoredCategoryIds: MutableSet<Long> = mutableSetOf(),

    /** Messages from members with any of these roles are neither cached nor logged. */
    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SELECT)
    @CollectionTable(name = "discord_log_ignored_role", joinColumns = [JoinColumn(name = "discord_log_config_id")])
    @Column(name = "role_id")
    var ignoredRoleIds: MutableSet<Long> = mutableSetOf(),

    /** Store message content in `discord_message_cache` (needed to show it in edit and delete logs). */
    var messageCacheEnabled: Boolean = true,

    /** Retention of the message cache in days, 1..30 (GDPR). */
    var messageCacheRetentionDays: Int = 7,

    /** Resolve "deleted by" from the audit log (best effort, costs one audit log fetch per 2 s). */
    var resolveDeleteActor: Boolean = true,

    var updatedAt: LocalDateTime? = null,

    @Column(length = 100)
    var updatedBy: String? = null,

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DiscordLogConfig) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
