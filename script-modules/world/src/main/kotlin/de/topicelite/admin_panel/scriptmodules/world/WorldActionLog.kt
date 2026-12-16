package de.topicelite.admin_panel.scriptmodules.world

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.User
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * Protokoll der Welt-Seite (`/fivem/world`). Bisher nur Änderungen der Bevölkerung
 * (`action = POPULATION`): [detail] = vorher → nachher. Siehe `docs/jobs-world.md`.
 */
@Entity
@Table(indexes = [Index(columnList = "createdAt")])
data class WorldActionLog(
    @Column(length = 64)
    var action: String = "",
    @Column(length = Length.LONG32)
    var detail: String? = null,
    @ManyToOne
    var createdBy: User? = null,
    var createdAt: LocalDateTime = utcNow(),
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is WorldActionLog) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "WorldActionLog(id=$id, action=$action)"
}
