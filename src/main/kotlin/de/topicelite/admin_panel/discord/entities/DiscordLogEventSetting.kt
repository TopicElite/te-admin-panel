package de.topicelite.admin_panel.discord.entities

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.GenerationType

/**
 * Setting per log event. [eventKey] is `DiscordLogEventType.name` as a **string**, deliberately not an enum column:
 * no CHECK constraint, and keys of removed events are simply ignored. Without a row the enum defaults apply.
 */
@Entity
@Table(name = "discord_log_event_setting")
class DiscordLogEventSetting(
    @Column(length = 64, nullable = false, unique = true)
    var eventKey: String = "",

    var enabled: Boolean = false,

    /** 0 = default channel from [DiscordLogConfig.defaultChannelId]. */
    var channelId: Long = 0L,

    /** Also log actions of our own bot. */
    var includeOwnBot: Boolean = true,

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DiscordLogEventSetting) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
