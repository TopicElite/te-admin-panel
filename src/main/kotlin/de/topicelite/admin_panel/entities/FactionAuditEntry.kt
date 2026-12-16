package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * Ein Änderungseintrag am Fraktions-Datensatz: wer hat wann welches Feld von welchem auf welchen
 * Wert gesetzt. Speist den Reiter „Verlauf".
 *
 * **Bewusst eine eigene Tabelle statt Hibernate Envers** (das im Projekt nur `UserNote` nutzt):
 * Envers versioniert ganze Zeilen und macht aus „wer hat die Führung geändert" eine Diff-Rechnung
 * über `_aud`-Tabellen. Hier wird genau das gespeichert, was der Verlauf anzeigen soll — eine
 * Zeile je Änderung, direkt lesbar.
 *
 * [label], [oldValue] and [newValue] are stored language-neutral: the label as a token of [field], dates as ISO,
 * enum values as tokens of their `labelKey`; `FactionAuditService.getForFaction` shows them in the reader's
 * language. Rows from before hold German texts (`dd.MM.yyyy`, `displayName`), which it translates too.
 */
@Entity
data class FactionAuditEntry(
    @ManyToOne
    var faction: Faction? = null,
    /** Technischer Feldname (`leadership`, `status`, …) — für Filter und Icon-Auswahl. */
    var field: String = "",
    /** Anzeigename des Feldes zum Zeitpunkt der Änderung („Führung", „Phase"). */
    var label: String = "",
    @Column(length = Length.LONG32)
    var oldValue: String? = null,
    @Column(length = Length.LONG32)
    var newValue: String? = null,
    /**
     * Wer die Änderung ausgelöst hat — **`User`, nicht `WebUser`**, wie bei allen anderen
     * Aktions-Historien des Projekts (`UserWarn.fromUser`, `SecurityWhitelist.whitelistedBy`).
     *
     * `null` = **automatisch passiert** (Bot/System) und wird im Verlauf als „System" angezeigt.
     * Mit `WebUser` liesse sich das nicht ausdrücken: automatische Vorgänge haben kein Panel-Konto.
     */
    @ManyToOne
    var changedBy: User? = null,
    var changedAt: LocalDateTime = utcNow(),
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FactionAuditEntry) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "FactionAuditEntry(id=$id, field=$field, changedAt=$changedAt)"
}
