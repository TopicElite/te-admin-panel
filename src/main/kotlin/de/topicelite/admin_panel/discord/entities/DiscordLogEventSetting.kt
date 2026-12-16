package de.topicelite.admin_panel.discord.entities

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.GenerationType

/**
 * Einstellung je Log-Ereignis. [eventKey] ist `DiscordLogEventType.name` als **String** — bewusst
 * keine Enum-Spalte: kein CHECK-Constraint, und Schlüssel entfernter Ereignisse werden einfach
 * ignoriert. Fehlt die Zeile zu einem Ereignis, gelten die Vorgaben aus dem Enum.
 */
@Entity
@Table(name = "discord_log_event_setting")
class DiscordLogEventSetting(
    @Column(length = 64, nullable = false, unique = true)
    var eventKey: String = "",

    var enabled: Boolean = false,

    /** 0 = Standard-Kanal aus [DiscordLogConfig.defaultChannelId]. */
    var channelId: Long = 0L,

    /** Aktionen unseres eigenen Bots mitloggen. */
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
