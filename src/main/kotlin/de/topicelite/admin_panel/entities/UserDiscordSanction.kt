package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.DiscordSanctionSource
import de.topicelite.admin_panel.enums.DiscordSanctionType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * Discord timeout or ban of a user, from the panel, the spam trap or directly in Discord.
 *
 * Lifting (remove timeout / unban) sets [revoked]. A timeout that simply expires stays `revoked = false`;
 * it is only active while [endTimeStamp] lies in the future.
 */
@Entity
@Table(name = "user_discord_sanction")
data class UserDiscordSanction(
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var type: DiscordSanctionType = DiscordSanctionType.TIMEOUT,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var source: DiscordSanctionSource = DiscordSanctionSource.PANEL,
    @ManyToOne
    var affectedUser: User? = null,
    /** Who sanctioned; for the spam trap the bot itself. */
    @ManyToOne
    var fromUser: User? = null,
    @Column(length = Length.LONG32)
    var reason: String? = "",
    var timeStamp: LocalDateTime = utcNow(),
    /** End of a timeout; `null` for a ban (indefinite). */
    var endTimeStamp: LocalDateTime? = null,
    var revoked: Boolean = false,
    var revokedDateTime: LocalDateTime? = null,
    @Column(length = Length.LONG32)
    var revokedReason: String? = "",
    @ManyToOne
    var revokedBy: User? = null,
    /**
     * Evidence as message links, one per line: uploaded files in the sanction chat and, for "sanction", the
     * original message plus copy. Empty = no evidence (`/mod`, context menus).
     */
    @Column(length = Length.LONG32, nullable = false)
    var evidence: String = "",
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is UserDiscordSanction) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    /** Only Discord message links; the page links them directly. */
    fun evidenceLinks(): List<String> =
        evidence.lines().map { it.trim() }.filter { it.startsWith(DISCORD_MESSAGE_LINK_PREFIX) }

    override fun toString(): String = "UserDiscordSanction(id=$id, type=$type, source=$source)"

    companion object {
        const val DISCORD_MESSAGE_LINK_PREFIX = "https://discord.com/channels/"
    }
}
