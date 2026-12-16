package de.topicelite.admin_panel.entities

import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.GenerationType

@Entity
@Table(name = "config_fivem_groups")
data class FivemAceGroup(
    val name: String = "",
    val displayName: String = "",
    val isDefault: Boolean = false,
    val sortOrder: Int = 0,

    /**
     * Technischer Name der Elterngruppe, von der diese Gruppe per FiveM-Principal-Vererbung erbt.
     * `null` = erbt von der Standard-Gruppe (Fallback). Vererbung ist transitiv und wird über
     * [de.topicelite.admin_panel.services.settings.FivemGroupConfigService] als `inheritsFrom`
     * in den Startup-/Live-Sync ausgeliefert.
     */
    val parentName: String? = null,

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FivemAceGroup) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
