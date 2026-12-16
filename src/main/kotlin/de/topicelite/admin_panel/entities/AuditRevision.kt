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
     * Zeitpunkt der Revision als Datum, gesetzt von [AuditRevisionListener]. Dieselbe Angabe wie
     * [timestamp], aber ohne Umrechnung lesbar — `SanctionRepository` braucht sie in portablem SQL
     * (`FROM_UNIXTIME` gibt es nur in MySQL/MariaDB).
     */
    var revisionAt: LocalDateTime? = null

    @ManyToOne
    var modifiedBy: User? = null
}
