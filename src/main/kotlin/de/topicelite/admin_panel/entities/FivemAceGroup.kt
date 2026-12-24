package de.topicelite.admin_panel.entities

import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.FetchType
import jakarta.persistence.JoinColumn
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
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

    /** Servers the group applies on ([ServerScoped]); existing groups apply everywhere. */
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "server_scope", length = 16, nullable = false)
    override var serverScope: ServerScope = ServerScope.ALL,

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "config_fivem_group_server", joinColumns = [JoinColumn(name = "fivem_group_id")])
    @Column(name = "game_server_id", nullable = false)
    override var scopeServerIds: MutableSet<Long> = mutableSetOf(),

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null
) : ServerScoped {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FivemAceGroup) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0
}
