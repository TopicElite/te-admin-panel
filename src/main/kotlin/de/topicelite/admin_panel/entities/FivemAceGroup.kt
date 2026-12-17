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
     * Technical name of the parent group this group inherits from via FiveM principal inheritance.
     * `null` = inherits from the default group (fallback). Inheritance is transitive and delivered as
     * `inheritsFrom` in the startup/live sync by
     * [de.topicelite.admin_panel.services.settings.FivemGroupConfigService].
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
