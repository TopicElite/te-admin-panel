package de.topicelite.admin_panel.discord.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

/**
 * „Regeln akzeptiert am“: eine Zeile je Discord-Konto, geschrieben vom Regel-Fenster der
 * Verifizierung (bzw. dessen Ausweich-Nachricht). Erneutes Bestätigen überschreibt [acceptedAt].
 *
 * Bewusst eigene Tabelle statt Spalte an `User`: Neue Discord-Mitglieder haben oft noch keinen
 * `User`, und die Verifizierung soll keine Spieler-Entity anfassen.
 */
@Entity
@Table(
    name = "discord_rules_acceptance",
    uniqueConstraints = [UniqueConstraint(name = "uk_discord_rules_acceptance_discord_id", columnNames = ["discord_id"])],
)
class DiscordRulesAcceptance(
    @Column(name = "discord_id", nullable = false)
    var discordId: Long = 0L,

    /** UTC (`time/SystemTime`). */
    var acceptedAt: LocalDateTime = utcNow(),

    /** `true` = über die Ausweich-Nachricht („Formular lädt nicht?“), sonst über das Fenster. */
    @Column(nullable = false)
    var viaFallback: Boolean = false,

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DiscordRulesAcceptance) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
