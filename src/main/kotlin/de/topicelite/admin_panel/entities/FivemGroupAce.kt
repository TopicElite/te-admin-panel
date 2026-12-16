package de.topicelite.admin_panel.entities

import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.GenerationType

@Entity
@Table(name = "config_fivem_group_aces")
data class FivemGroupAce(
    @ManyToOne
    val group: FivemAceGroup = FivemAceGroup(),
    val ace: String = "",
    val value: String = "allow",

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FivemGroupAce) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
