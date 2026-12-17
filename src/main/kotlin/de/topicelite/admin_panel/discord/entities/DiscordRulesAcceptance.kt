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
 * "Rules accepted at": one row per Discord account, written by the rules dialog of the verification (or its
 * fallback message). Confirming again overwrites [acceptedAt].
 *
 * A table of its own instead of a column on `User`: new Discord members often have no `User` yet, and the
 * verification must not touch a player entity.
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

    /** `true` = through the fallback message ("Form not loading?"), otherwise through the dialog. */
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
