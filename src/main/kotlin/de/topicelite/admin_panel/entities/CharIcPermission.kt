package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import jakarta.persistence.CascadeType
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import jakarta.persistence.OneToOne
import jakarta.persistence.Table
import java.time.LocalDateTime
import jakarta.persistence.GenerationType

@Entity
@Table(name = "char_ic_permissions")
data class CharIcPermission(
    @ManyToOne
    val user: User = User(),
    val charId: Int = 0,
    val charIdentifier: String = "",
    @ManyToOne
    var icPermissionGroup: IcPermissionGroup? = null,
    @OneToOne(cascade = [CascadeType.ALL], orphanRemoval = true)
    var icPermissions: IcPermissions? = null,
    @ManyToOne
    val assignedBy: WebUser? = null,
    val assignedAt: LocalDateTime = utcNow(),

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CharIcPermission) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
