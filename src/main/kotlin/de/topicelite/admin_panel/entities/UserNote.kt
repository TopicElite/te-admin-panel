package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import org.hibernate.envers.Audited
import org.hibernate.envers.RelationTargetAuditMode
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

@Audited
@Entity
data class UserNote(
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    @ManyToOne
    var affectedUser: User = User(),
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    @ManyToOne
    var fromUser: User = User(),
    @Column(length = Length.LONG32)
    var note: String = "",
    var analyzeNote: Boolean = false,
    var timeStamp: LocalDateTime = utcNow(),
    var deleted: Boolean = false,
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    @ManyToOne
    var deletedByUser: User? = null,
    var deletedDateTime: LocalDateTime? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
)
