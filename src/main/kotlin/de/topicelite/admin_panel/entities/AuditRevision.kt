package de.topicelite.admin_panel.entities

import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import org.hibernate.envers.RevisionEntity
import org.hibernate.envers.RevisionNumber
import org.hibernate.envers.RevisionTimestamp
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

@Entity
@RevisionEntity(AuditRevisionListener::class)
class AuditRevision {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @RevisionNumber
    var id: Int = 0

    @RevisionTimestamp
    var timestamp: Long = 0

    /**
     * Time of the revision as a date, set by [AuditRevisionListener]. Same value as [timestamp] but readable
     * without conversion: `SanctionRepository` needs it in portable SQL (`FROM_UNIXTIME` only exists in
     * MySQL/MariaDB).
     */
    var revisionAt: LocalDateTime? = null

    @ManyToOne
    var modifiedBy: User? = null
}
