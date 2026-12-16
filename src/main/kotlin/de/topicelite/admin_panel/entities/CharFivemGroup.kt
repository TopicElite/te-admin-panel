package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

@Entity
@Table(name = "char_fivem_groups")
data class CharFivemGroup(
    @ManyToOne
    val user: User = User(),
    val charId: Int = 0,
    val charIdentifier: String = "",
    @ManyToOne
    val fivemGroup: FivemAceGroup = FivemAceGroup(),
    @ManyToOne
    val assignedBy: WebUser? = null,
    val assignedAt: LocalDateTime = utcNow(),

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CharFivemGroup) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
