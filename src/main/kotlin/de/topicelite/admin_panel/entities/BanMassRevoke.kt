package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.AntiCheatUnbanStatus
import de.topicelite.admin_panel.enums.BanMassRevokeStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * Eine Massen-Entbannung (`/bans/mass-unban`), z. B. nach einer Fehlbann-Welle des
 * Anti-Cheats. Hält Begründung, Filter und Status; die einzelnen Banns stehen in
 * [BanMassRevokeItem]. Wird **nie** gelöscht — es ist das Protokoll. Siehe
 * `docs/handbook/sanctions.md#mass-unban`.
 */
@Entity
@Table(indexes = [Index(columnList = "createdAt")])
data class BanMassRevoke(
    /** Wer ausgelöst hat — `User`, nicht `WebUser`, wie bei den anderen Aktions-Historien. */
    @ManyToOne
    var createdBy: User? = null,
    var createdAt: LocalDateTime = utcNow(),
    /** Pflichtbegründung (≥ 10 Zeichen). Jeder Ban bekommt `mass-unban.revoke-reason` („Mass unban #<id>: <reason>“) in der Systemsprache. */
    @Column(length = Length.LONG32)
    var reason: String = "",
    /** Gespeicherter Filter — für „Nachzügler“: später eingehende Banns, die genauso passen. */
    var filterFrom: LocalDateTime = utcNow(),
    var filterTo: LocalDateTime = utcNow(),
    /** `BanSource`-Namen, kommagetrennt. */
    var filterSources: String = "",
    /** Erkennungen (erste Zeile des AC-Grunds), je Zeile eine. Leer = alle. */
    @Column(length = Length.LONG32)
    var filterDetections: String = "",
    /** Spieler über einen privaten Thread im Sanktions-Kanal benachrichtigen (nur Prod). */
    var notifyPlayers: Boolean = false,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var status: BanMassRevokeStatus = BanMassRevokeStatus.RUNNING,
    var finishedAt: LocalDateTime? = null,
    /** Sammel-Post und Spieler-Nachrichten sind raus (einmal je Aktion, nicht bei Nachzüglern erneut). */
    var announced: Boolean = false,
    @ManyToOne
    var undoneBy: User? = null,
    var undoneAt: LocalDateTime? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BanMassRevoke) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "BanMassRevoke(id=$id, status=$status)"
}

/**
 * Ein Panel-Ban innerhalb einer [BanMassRevoke]. Ban-Evasion-Kopien bekommen eine eigene Zeile
 * ([evasionCopy] = true, Status `NO_ID`). Das WaveShield-Ergebnis steht zusätzlich am Ban selbst
 * (`UserBan.antiCheatUnbanStatus`), damit die Akte es auch ohne diese Tabelle zeigt.
 */
@Entity
@Table(indexes = [Index(columnList = "action_id")])
data class BanMassRevokeItem(
    @ManyToOne
    var action: BanMassRevoke? = null,
    @ManyToOne
    var ban: UserBan? = null,
    var antiCheatId: String? = null,
    var evasionCopy: Boolean = false,
    /** Panel-Sperre aufgehoben. */
    var panelDone: Boolean = false,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var wsStatus: AntiCheatUnbanStatus = AntiCheatUnbanStatus.PENDING,
    @Column(length = Length.LONG32)
    var wsError: String? = null,
    var attempts: Int = 0,
    /** Als Nachzügler hinzugekommen (nach dem ersten Lauf). */
    var straggler: Boolean = false,
    /** Durch „Rückgängig“ wieder aktiv gesetzt. */
    var undone: Boolean = false,
    /** Spieler hat seine „Bann aufgehoben“-Nachricht bekommen (bzw. es wurde versucht). */
    var notified: Boolean = false,
    /**
     * In der Vorschau **abgewählt** — bleibt aktiv, steht nur im Protokoll. Ohne diese Zeile käme
     * der Ban auf der Detailseite fälschlich als „Nachzügler“ wieder (Dev-Test 1.86.0).
     */
    var skipped: Boolean = false,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BanMassRevokeItem) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "BanMassRevokeItem(id=$id, antiCheatId=$antiCheatId, wsStatus=$wsStatus)"
}
