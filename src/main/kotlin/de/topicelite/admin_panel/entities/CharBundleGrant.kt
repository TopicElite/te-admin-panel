package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.BundleDelivery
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
 * Ein aus dem Web-Panel vergebenes Bundle (`te_bundle`) — Erstattung an einen Charakter.
 * Speist die Liste „Vergebene Bundles" auf der Charakter-Detailseite.
 *
 * Eine Zeile entsteht **nur nach erfolgreicher Zustellung** (online per `te_staff`, offline direkt in
 * `users.inventory`). Abgelehnte Versuche stehen nur im Log.
 *
 * [bundleId] ist dieselbe ID wie in den Metadaten des Items und im Loki-Log (`ic_admin_bundle`) —
 * darüber lässt sich die Entnahme im Spiel dieser Vergabe zuordnen.
 *
 * [charName], [itemsJson] und [itemsSummary] sind ein **Schnappschuss**: Label und Name können sich
 * später ändern, der Eintrag soll zeigen, was damals vergeben wurde.
 */
@Entity
@Table(indexes = [Index(columnList = "identifier")])
data class CharBundleGrant(
    var bundleId: String = "",
    /** ESX-Identifier des Charakters (`char{n}:{hash}`). */
    var identifier: String = "",
    var charName: String = "",
    /** `[{name, count, label}]` — Inhalt des Bundles. */
    @Column(length = Length.LONG32)
    var itemsJson: String = "[]",
    /** Anzeigefertig: `2x Wasser, 1x Brot`. */
    @Column(length = Length.LONG32)
    var itemsSummary: String = "",
    @Column(length = Length.LONG32)
    var reason: String = "",
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var delivery: BundleDelivery = BundleDelivery.ONLINE,
    /** Belegter Inventar-Slot; online `null`, falls ox_inventory ihn nicht meldet. */
    var slot: Int? = null,
    /** Wer vergeben hat — **`User`, nicht `WebUser`**, wie bei den anderen Aktions-Historien. */
    @ManyToOne
    var createdBy: User? = null,
    var createdAt: LocalDateTime = utcNow(),
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CharBundleGrant) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "CharBundleGrant(id=$id, bundleId=$bundleId, identifier=$identifier)"
}
