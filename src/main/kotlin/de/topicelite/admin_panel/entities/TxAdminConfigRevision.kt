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
 * One revision of a txAdmin config: **the content after** the action, plus the diff to the previous state.
 * Rolling back writes [content] of an older row back (and creates a new row doing so).
 *
 * ⚠️ For `secrets.cfg` and `webhooks.cfg`, [content] holds secrets in plain text. It is shown only to those
 * who may see the file itself (`TxAdminConfigService.requireFile`), never in the general panel log, which
 * only has the path.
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
    /** Unified diff to the previous state; empty for the very first state. */
    @Column(length = Length.LONG32)
    var diff: String = "",
    var linesAdded: Int = 0,
    var linesRemoved: Int = 0,
    @Column(length = Length.LONG32)
    var comment: String = "",
    /** `null` for [TxAdminConfigAction.INITIAL]/[TxAdminConfigAction.EXTERNAL]: the author is unknown. */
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
