package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.TxAdminConfigAction
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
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
 * Ein Stand einer txAdmin-Config — **der Inhalt nach** der Aktion, dazu der Diff zum Stand davor.
 * Zurückrollen schreibt [content] einer älteren Zeile zurück (und erzeugt dabei eine neue Zeile).
 *
 * ⚠️ [content] enthält bei `secrets.cfg` und `webhooks.cfg` Geheimwerte im Klartext. Angezeigt wird er
 * nur, wer die Datei selbst sehen darf (`TxAdminConfigService.requireFile`) — nie im allgemeinen
 * Panel-Protokoll, dort steht nur der Pfad.
 */
@Entity
@Table(indexes = [Index(columnList = "file_id,createdAt")])
data class TxAdminConfigRevision(
    @ManyToOne(fetch = FetchType.LAZY)
    var file: TxAdminConfigFile? = null,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var action: TxAdminConfigAction = TxAdminConfigAction.SAVE,
    @Column(length = Length.LONG32)
    var content: String = "",
    @Column(length = 64)
    var sha256: String = "",
    /** Unified Diff zum vorigen Stand; leer beim allerersten Stand. */
    @Column(length = Length.LONG32)
    var diff: String = "",
    var linesAdded: Int = 0,
    var linesRemoved: Int = 0,
    @Column(length = Length.LONG32)
    var comment: String = "",
    /** `null` bei [TxAdminConfigAction.INITIAL]/[TxAdminConfigAction.EXTERNAL] — der Urheber ist unbekannt. */
    @ManyToOne
    var createdBy: User? = null,
    var createdAt: LocalDateTime = utcNow(),
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TxAdminConfigRevision) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "TxAdminConfigRevision(id=$id, action=$action, sha256=$sha256)"
}
