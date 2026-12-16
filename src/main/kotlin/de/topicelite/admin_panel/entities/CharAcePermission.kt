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
@Table(name = "char_ace_permissions")
data class CharAcePermission(
    @ManyToOne
    val user: User = User(),
    val charId: Int = 0,
    val charIdentifier: String = "",
    val ace: String = "",
    val value: String = "allow",
    val comment: String? = null,
    @ManyToOne
    val createdBy: WebUser? = null,
    val createdAt: LocalDateTime = utcNow(),

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CharAcePermission) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
