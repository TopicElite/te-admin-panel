package de.topicelite.admin_panel.twitch.entities

import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.GenerationType

/** Twitch notification config, exactly one row. Editable only with `canManageTwitchConfig`. */
@Entity
@Table(name = "config_twitch_notify")
class TwitchNotifyConfig(
    var notifyChannelIdLong: Long = 0L,
    /** Ping target; 0 = no ping. */
    var pingRoleIdLong: Long = 0L,

    @Column(length = 1024)
    var messageTemplate: String = "🔴 **{displayName}** ist live!",

    /**
     * Any entry matches (case-insensitive). Global rather than per streamer, otherwise anyone allowed
     * to manage streamers could bypass the rule.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    var titleWhitelist: MutableSet<String> = mutableSetOf(),
    var titleWhitelistEnabled: Boolean = true,

    /** Master switch of the feature (separate from the `twitch` module, without which there is no client). */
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
