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

@Entity
data class ImmigrationLog(
    @ManyToOne
    var performedBy: WebUser = WebUser(),
    @ManyToOne
    var targetUser: User? = null,
    var charIdentifier: String = "",   // "char1:hash"
    @Column(length = Length.LONG32)
    var charName: String = "",         // "Vorname Nachname" aus FiveM-DB
    @Column(length = Length.LONG32)
    var note: String = "",
    var source: String = "panel",      // "panel" | "ingame"
    var timestamp: LocalDateTime = utcNow(),
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
)
