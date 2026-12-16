package de.topicelite.admin_panel.twitch.entities

import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.GenerationType

/**
 * Grundkonfiguration des Twitch-Notify-Features — genau eine Zeile (Muster wie
 * `TicketSystemConfig`). Nur mit `canManageTwitchConfig` änderbar.
 */
@Entity
@Table(name = "config_twitch_notify")
class TwitchNotifyConfig(
    /** Discord-Channel für die Live-Posts. */
    var notifyChannelIdLong: Long = 0L,
    /** Ping-Ziel; 0 = kein Ping. */
    var pingRoleIdLong: Long = 0L,

    @Column(length = 1024)
    var messageTemplate: String = "🔴 **{displayName}** ist live!",

    /**
     * OR-verknüpft, case-insensitive: **ein** Treffer reicht. Bewusst global und nicht pro
     * Streamer — sonst könnte jeder mit Streamer-Pflege-Recht die Regel aushebeln.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    var titleWhitelist: MutableSet<String> = mutableSetOf(),
    var titleWhitelistEnabled: Boolean = true,

    /** Master-Schalter der Fachlogik (unabhängig vom Modul `twitch`, ohne das es keinen Client gibt). */
    var enabled: Boolean = false,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TwitchNotifyConfig) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
