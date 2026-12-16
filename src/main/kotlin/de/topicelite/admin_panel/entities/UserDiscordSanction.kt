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
 * Discord-Timeout oder -Bann eines Users — aus dem Panel, der Spam-Falle oder direkt in Discord.
 *
 * Aufheben (Timeout aufheben / Entbannen) setzt [revoked]. Ein Timeout, der einfach abläuft, bleibt
 * `revoked = false`; aktiv ist er nur, solange [endTimeStamp] in der Zukunft liegt.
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
    /** Wer sanktioniert hat — bei der Spam-Falle der Bot selbst. */
    @ManyToOne
    var fromUser: User? = null,
    @Column(length = Length.LONG32)
    var reason: String? = "",
    var timeStamp: LocalDateTime = utcNow(),
    /** Ende eines Timeouts; beim Bann `null` (unbefristet). */
    var endTimeStamp: LocalDateTime? = null,
    var revoked: Boolean = false,
    var revokedDateTime: LocalDateTime? = null,
    @Column(length = Length.LONG32)
    var revokedReason: String? = "",
    @ManyToOne
    var revokedBy: User? = null,
    /**
     * Beweise als Nachrichten-Links, einer je Zeile: hochgeladene Dateien im Sanktionschat und bei
     * „Sanktionieren“ die Original-Nachricht samt Kopie. Leer = keine Beweise (`/mod`, Kontextmenüs).
     * SQL-Default, weil die Spalte nachträglich kam.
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

    /** Nur Discord-Nachrichtenlinks — die Seite verlinkt sie direkt. */
    fun evidenceLinks(): List<String> =
        evidence.lines().map { it.trim() }.filter { it.startsWith(DISCORD_MESSAGE_LINK_PREFIX) }

    override fun toString(): String = "UserDiscordSanction(id=$id, type=$type, source=$source)"

    companion object {
        const val DISCORD_MESSAGE_LINK_PREFIX = "https://discord.com/channels/"
    }
}
