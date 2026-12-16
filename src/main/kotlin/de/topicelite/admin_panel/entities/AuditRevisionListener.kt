package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import org.hibernate.envers.RevisionListener

class AuditRevisionListener : RevisionListener {
    override fun newRevision(revisionEntity: Any) {
        val rev = revisionEntity as AuditRevision
        rev.modifiedBy = RevisionInfoContext.getCurrentUser()
        rev.revisionAt = utcNow()
    }
}
